package nl.onderweg.launcher

import kotlin.math.abs

/**
 * Rekenwerk rond tanken. Bewust zonder Android-code, zodat het los te testen is.
 * [teller] = meters die de radio via GPS in totaal heeft geteld op het moment van tanken.
 */
data class Beurt(
    val t: Long,
    val liters: Double,
    val eur: Double,
    val stand: Int?,
    val vol: Boolean,
    val teller: Long,
) {
    val prijs: Double get() = if (liters > 0) eur / liters else 0.0
}

/** Van volle tank tot volle tank. [gps] = afstand via GPS in plaats van de kilometerstand. */
data class Traject(val t: Long, val km: Double, val liters: Double, val gps: Boolean) {
    val per100: Double get() = if (km > 0) liters / km * 100 else 0.0
    val eenOp: Double get() = if (liters > 0) km / liters else 0.0
    /** Buiten deze grenzen is er vrijwel zeker een tankbeurt of een stuk GPS gemist. */
    val klopt: Boolean get() = km >= 50 && per100 in 3.5..20.0
}

object TankLogica {

    fun trajecten(beurten: List<Beurt>): List<Traject> {
        val uit = mutableListOf<Traject>()
        var start: Beurt? = null
        var liters = 0.0
        for (b in beurten.sortedBy { it.t }) {
            liters += b.liters
            if (!b.vol) continue
            start?.let { s ->
                val metStand = s.stand != null && b.stand != null
                val km = if (metStand) (b.stand!! - s.stand!!).toDouble() else (b.teller - s.teller) / 1000.0
                uit += Traject(b.t, km, liters, !metStand)
            }
            start = b
            liters = 0.0
        }
        return uit
    }

    /** Gemiddelde over de laatste vijf bruikbare trajecten, in liter per 100 km. */
    fun per100(beurten: List<Beurt>): Double? {
        val l = trajecten(beurten).filter { it.klopt }.takeLast(5)
        return if (l.isEmpty()) null else l.sumOf { it.liters } / l.sumOf { it.km } * 100
    }

    /** Waar de kilometerstand nu ongeveer op moet staan. */
    fun verwachteStand(beurten: List<Beurt>, tellerNu: Long): Int? {
        val b = beurten.filter { it.stand != null }.maxByOrNull { it.t } ?: return null
        return b.stand!! + ((tellerNu - b.teller).coerceAtLeast(0) / 1000).toInt()
    }
}

/** Wat er op een bon of pomp gelezen is. Niet gevonden = null. */
data class Bon(val liters: Double?, val eur: Double?)

object FotoLezer {
    private class Getal(val v: Double, val dec: Int)

    // 45,12 of 1.929, maar geen stuk van een datum als 30.12.2026
    private val komma = Regex("""(?<!\d)(?<!\d[.,])(\d{1,3})\s?[.,]\s?(\d{2,3})(?!\d)(?![.,]\d)""")
    private val metLiter = Regex("""(?<![\d.,])(\d{1,3}[.,]\d{2,3})\s*(?:l|ltr|liter|liters)\b""", RegexOption.IGNORE_CASE)
    private val naLiter = Regex("""\b(?:liters?|ltr|volume|aantal)\b[^\d\n]{0,12}(\d{1,3}[.,]\d{2,3})(?!\d)""", RegexOption.IGNORE_CASE)
    private val naTotaal = Regex("""\b(?:totaal|te betalen|bedrag)\b[^\d\n]{0,12}(\d{1,3}[.,]\d{2})(?!\d)""", RegexOption.IGNORE_CASE)

    private val naBetalen = Regex("""\b(?:te betalen|betaald)\b[^\d\n]{0,12}(\d{1,3}[.,]\d{2})(?!\d)""", RegexOption.IGNORE_CASE)

    /** De herkenning leest een nul soms als letter O. */
    private fun schoon(s: String) = s.replace(Regex("""(?<=[\d.,])[oO](?=[\d.,\s]|$)"""), "0")
    private fun num(s: String) = s.replace(',', '.').toDoubleOrNull()

    /**
     * Zoekt drie getallen waarvoor geldt: liters × literprijs = bedrag.
     * Dat werkt ook als label en getal op de foto ver uit elkaar staan.
     */
    fun bon(tekst: String): Bon {
        val s = schoon(tekst)
        val g = komma.findAll(s).mapNotNull { m ->
            num(m.groupValues[1] + "." + m.groupValues[2])?.let { Getal(it, m.groupValues[2].length) }
        }.toList()
        var best: Bon? = null
        var bestFout = Double.MAX_VALUE
        for (p in g) if (p.dec == 3 && p.v in 1.2..3.2)
            for (l in g) if (l !== p && l.v in 2.0..120.0)
                for (e in g) if (e !== p && e !== l && e.dec == 2 && e.v in 3.0..350.0) {
                    val fout = abs(l.v * p.v - e.v)
                    if (fout <= 0.02 + l.v * 0.0006 && fout < bestFout) { bestFout = fout; best = Bon(l.v, e.v) }
                }
        best?.let { b ->
            // Korting: het bedrag dat je echt betaalt staat dan apart op de bon
            val netto = naBetalen.findAll(s).mapNotNull { num(it.groupValues[1]) }.firstOrNull { it < b.eur!! && it > b.eur * 0.75 }
            return if (netto != null) b.copy(eur = netto) else b
        }

        val liters = (metLiter.find(s) ?: naLiter.find(s))?.let { num(it.groupValues[1]) }?.takeIf { it in 2.0..120.0 }
        val eur = naTotaal.find(s)?.let { num(it.groupValues[1]) }?.takeIf { it in 3.0..350.0 }
        if (liters != null && eur != null) return Bon(liters, eur)
        return pomp(s) ?: Bon(liters, eur)
    }

    /** Klopt liters × literprijs niet met het bedrag, dan is er een cijfer verkeerd gelezen: liever niets invullen. */
    fun controle(l: Double?, p: Double?, e: Double?): Bon {
        val fout = l != null && p != null && e != null && abs(l * p - e) > 0.03 + l * 0.0006
        return if (fout) Bon(null, null) else Bon(l?.takeIf { it in 0.5..120.0 }, e?.takeIf { it in 0.5..350.0 })
    }

    /** Zonder Gemini: zelf uitzoeken of het een pomp of een kilometerstand is. */
    fun gok(tekst: String, vorige: Int?, verwacht: Int?): Gelezen {
        if (vorige != null) stand(tekst, vorige, verwacht)?.let { return Gelezen(stand = it) }
        val b = bon(tekst)
        if (b.liters != null && b.eur != null) return Gelezen(bon = b)
        stand(tekst, vorige, verwacht)?.let { return Gelezen(stand = it) }
        return if (b.liters != null || b.eur != null) Gelezen(bon = b) else Gelezen()
    }

    private val cijfers = Regex("""(?<![\d.,:])(\d{1,3}[.,]\d{2,3}|\d{3,5})(?![\d:]|[.,]\d)""")

    /**
     * Pompdisplay: geen labels, en de komma valt op foto's vaak weg (8704 / 4512 / 1929).
     * Eerst met de literprijs als controle. Zonder leesbare literprijs: twee getallen, waarvan het bedrag altijd het grootste is.
     */
    private fun pomp(s: String): Bon? {
        class G(val twee: Double?, val prijs: Double?)
        val g = cijfers.findAll(s).map { m ->
            val r = m.value
            val i = r.indexOfFirst { it == ',' || it == '.' }
            val n = r.filter(Char::isDigit).toInt()
            when {
                i < 0 -> G(n / 100.0, if (r.length == 4) n / 1000.0 else null)
                r.length - i == 3 -> G(num(r), null)
                else -> G(null, num(r))
            }
        }.toList()
        var best: Bon? = null
        var bestFout = Double.MAX_VALUE
        for (p in g) { val pv = p.prijs?.takeIf { it in 1.2..3.2 } ?: continue
            for (l in g) { val lv = l.twee?.takeIf { l !== p && it in 2.0..120.0 } ?: continue
                for (e in g) { val ev = e.twee?.takeIf { e !== p && e !== l && it in 3.0..350.0 } ?: continue
                    val fout = abs(lv * pv - ev)
                    if (fout <= 0.02 + lv * 0.0006 && fout < bestFout) { bestFout = fout; best = Bon(lv, ev) }
                }
            }
        }
        best?.let { return it }
        val twee = g.mapNotNull { it.twee }.filter { it in 2.0..350.0 }.sorted()
        return if (twee.size == 2 && twee[1] / twee[0] in 1.4..2.8) Bon(twee[0], twee[1]) else null
    }

    private val heel = Regex("""(?<![\d.,:])(\d{1,3}[ .]\d{3}|\d{4,6})(?![\d:]|[.,]\d)""")

    /** Kilometerstand: het getal dat het dichtst bij de verwachting ligt, anders het grootste. */
    fun stand(tekst: String, vorige: Int?, verwacht: Int?): Int? {
        val g = heel.findAll(schoon(tekst)).mapNotNull { it.value.filter(Char::isDigit).toIntOrNull() }.toList()
        if (vorige != null) {
            return g.filter { it in vorige..(vorige + 20_000) }.minByOrNull { abs(it - (verwacht ?: vorige)) }
        }
        return g.filter { it >= 10_000 }.maxOrNull()
    }
}
