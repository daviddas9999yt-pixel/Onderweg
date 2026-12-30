package nl.onderweg.launcher

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.net.InetAddress
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val nl: Locale = Locale.forLanguageTag("nl-NL")
private val datum = DateTimeFormatter.ofPattern("d MMM", nl)
private fun dag(t: Long): LocalDate = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()

/** Je tankbeurten: verbruik, kosten en een lijntje met het verloop. */
@Composable
fun TankScreen(beurten: List<Beurt>, teller: () -> Long, onWijzig: (List<Beurt>) -> Unit, onBack: () -> Unit) {
    var nieuw by remember { mutableStateOf(false) }
    var bewerk by remember { mutableStateOf<Beurt?>(null) }
    if (nieuw || bewerk != null) {
        val oud = bewerk
        val sluit = { nieuw = false; bewerk = null }
        BackHandler { sluit() }
        BeurtForm(
            oud = oud,
            eerdere = beurten.filter { oud == null || it.t < oud.t },
            teller = teller,
            onBewaar = { b -> onWijzig(beurten.filter { it.t != b.t } + b); sluit() },
            onWis = { oud?.let { o -> onWijzig(beurten.filter { it.t != o.t }) }; sluit() },
            onBack = sluit,
        )
        return
    }

    val trajecten = remember(beurten) { TankLogica.trajecten(beurten) }
    val per100 = remember(beurten) { TankLogica.per100(beurten) }
    val vandaag = LocalDate.now()
    val maand = beurten.filter { dag(it.t).month == vandaag.month && dag(it.t).year == vandaag.year }.sumOf { it.eur }
    val prijs = beurten.takeLast(5).let { l -> if (l.isEmpty()) null else l.sumOf { it.eur } / l.sumOf { it.liters } }

    Column(Modifier.fillMaxSize().background(C.Bg).padding(d(24)), verticalArrangement = Arrangement.spacedBy(d(14))) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(d(16)))
            Text("Verbruik", color = C.Text, fontSize = t(28), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Knop("Tankbeurt toevoegen", vol = true) { nieuw = true }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d(12))) {
            Value("Gemiddeld", per100?.let { eenOp(it) } ?: "–", Modifier.weight(1f))
            Value("Deze maand", String.format(nl, "€%.2f", maand), Modifier.weight(1f))
            Value("Per km", if (per100 != null && prijs != null) String.format(nl, "€%.2f", per100 / 100 * prijs) else "–", Modifier.weight(1f))
        }
        if (per100 == null) {
            Text(
                if (beurten.none { it.vol }) "Tank helemaal vol en voeg je tankbeurt toe. Vanaf de tweede volle tank zie je hier je echte verbruik."
                else "Na je volgende volle tank zie je hier je echte verbruik.",
                color = C.Muted, fontSize = t(17), lineHeight = t(24),
            )
        }
        val goed = trajecten.filter { it.klopt }.takeLast(12)
        if (goed.size >= 3) Lijntje(goed)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d(6))) {
            items(beurten.size) { i ->
                val b = beurten[beurten.size - 1 - i]
                val tr = trajecten.firstOrNull { it.t == b.t }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(d(10))).background(C.Card)
                        .clickable { bewerk = b }.padding(horizontal = d(14), vertical = d(13)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(dag(b.t).format(datum), color = C.Muted, fontSize = t(16), modifier = Modifier.width(d(80)))
                    Text(String.format(nl, "%.2f l · €%.2f", b.liters, b.eur), color = C.Text, fontSize = t(17), modifier = Modifier.weight(1f))
                    Text(
                        when {
                            !b.vol -> "niet vol"
                            tr == null -> "eerste"
                            !tr.klopt -> "beurt gemist?"
                            else -> (if (tr.gps) "± " else "") + eenOp(tr.per100)
                        },
                        color = if (tr?.klopt == true) C.Orange else C.Muted, fontSize = t(17),
                    )
                }
            }
        }
    }
}

@Composable
private fun Lijntje(l: List<Traject>) {
    val laag = l.minOf { it.eenOp }
    val hoog = l.maxOf { it.eenOp }
    Row(Modifier.fillMaxWidth().height(d(90)), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).height(d(70))) {
            val bereik = (hoog - laag).coerceAtLeast(0.5)
            fun p(i: Int) = Offset(
                6f + (size.width - 12f) * i / (l.size - 1),
                size.height - 6f - ((l[i].eenOp - laag) / bereik).toFloat() * (size.height - 12f),
            )
            for (i in 1 until l.size) drawLine(C.Orange, p(i - 1), p(i), strokeWidth = 3f)
            drawCircle(C.Light, 6f, p(l.size - 1))
        }
        Column(Modifier.padding(start = d(12)).height(d(84)), verticalArrangement = Arrangement.SpaceBetween) {
            Text(String.format(nl, "%.1f", hoog), color = C.Muted, fontSize = t(14))
            Text(String.format(nl, "%.1f", laag), color = C.Muted, fontSize = t(14))
        }
    }
}

private enum class Veld(val naam: String, val max: Int) { LITERS("Liters", 6), BEDRAG("Bedrag", 6), STAND("Kilometerstand", 6) }

@Composable
private fun BeurtForm(
    oud: Beurt?, eerdere: List<Beurt>, teller: () -> Long,
    onBewaar: (Beurt) -> Unit, onWis: () -> Unit, onBack: () -> Unit,
) {
    fun kaal(v: Double?) = v?.let { String.format(nl, "%.2f", it) } ?: ""
    val ctx = LocalContext.current.applicationContext
    var liters by remember { mutableStateOf(kaal(oud?.liters)) }
    var bedrag by remember { mutableStateOf(kaal(oud?.eur)) }
    var stand by remember { mutableStateOf(oud?.stand?.toString() ?: "") }
    var vol by remember { mutableStateOf(oud?.vol ?: true) }
    var veld by remember { mutableStateOf<Veld?>(null) }
    var vers by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var wisVraag by remember { mutableStateOf(false) }

    val vorige = eerdere.mapNotNull { it.stand }.maxOrNull()
    val verwacht = remember { TankLogica.verwachteStand(eerdere, oud?.teller ?: teller()) }

    // Ontvangst staat alleen open zolang dit scherm er is; bij een ander netwerk een nieuwe code
    val hoofd = remember { Handler(Looper.getMainLooper()) }
    var ip by remember { mutableStateOf<InetAddress?>(null) }
    var adres by remember { mutableStateOf<String?>(null) }
    if (oud == null) {
        LaunchedEffect(Unit) { while (true) { ip = FotoOntvanger.eigenAdres(); delay(3000) } }
        DisposableEffect(ip) {
            val o = ip?.let { a ->
                try {
                    FotoOntvanger(
                        a,
                        heeftSleutel = { Sleutel.lees(ctx) != null },
                        opSleutel = { s ->
                            try {
                                if (GeminiLezer(s).klopt()) { Sleutel.bewaar(ctx, s); "Bewaard. Je kunt nu foto's sturen." }
                                else "Deze sleutel werkt niet"
                            } catch (_: java.io.IOException) { "Geen internet op de radio, probeer het straks opnieuw" }
                        },
                    ) { foto ->
                        val (g, extra) = FotoTekst.cijfers(ctx, foto, vorige, verwacht)
                        val b = g.bon
                        val k = g.stand
                        val (kort, lang) = when {
                            k != null && vorige != null && k < vorige -> "Kilometerstand niet goed gelezen" to "Ik las $k km, maar dat is lager dan de vorige stand. Vul hem in op de radio."
                            k != null -> "Kilometerstand gelezen. Klopt hij?" to "Kilometerstand: $k. Controleer het op de radio."
                            b?.liters != null && b.eur != null -> "Pomp gelezen. Klopt het?" to "Pomp: ${kaal(b.liters)} liter, €${kaal(b.eur)}. Controleer het op de radio."
                            b?.liters != null || b?.eur != null -> "Pomp deels gelezen, vul aan" to "Pomp deels gelezen. Vul de rest aan op de radio."
                            else -> "Foto niet leesbaar" to "Niet leesbaar. Probeer een foto recht ervoor en dichterbij."
                        }
                        hoofd.post {
                            if (k != null && (vorige == null || k >= vorige)) stand = "$k"
                            b?.liters?.let { liters = kaal(it) }
                            b?.eur?.let { bedrag = kaal(it) }
                            status = kort
                        }
                        lang + extra
                    }.also { it.start() }
                } catch (_: Exception) { null }
            }
            adres = o?.adres
            onDispose { o?.stop() }
        }
    }

    val l = liters.replace(',', '.').toDoubleOrNull()
    val e = bedrag.replace(',', '.').toDoubleOrNull()
    val k = stand.toIntOrNull()
    val prijs = if (l != null && e != null && l > 0) e / l else null
    val fout = when {
        k != null && vorige != null && k < vorige -> "Kilometerstand is lager dan de vorige ($vorige)"
        l != null && l > 120 -> "Zoveel liter past er niet in"
        else -> null
    }
    val twijfel = if (prijs != null && prijs !in 1.2..3.2) "Klopt dit? De literprijs is ongewoon" else null
    val klaar = l != null && l > 0 && e != null && e > 0 && fout == null

    fun tik(c: String) {
        val v = veld ?: return
        val was = when (v) { Veld.LITERS -> liters; Veld.BEDRAG -> bedrag; Veld.STAND -> stand }
        val nu = when {
            c == "⌫" -> was.dropLast(1)
            c == "," -> if (v == Veld.STAND || (!vers && was.contains(','))) was else if (vers || was.isEmpty()) "0," else "$was,"
            vers -> c
            v != Veld.STAND && was.substringAfter(',', "").length >= 2 -> was
            was.length >= v.max -> was
            else -> was + c
        }
        vers = false
        when (v) { Veld.LITERS -> liters = nu; Veld.BEDRAG -> bedrag = nu; Veld.STAND -> stand = nu }
    }

    Column(Modifier.fillMaxSize().background(C.Bg).padding(d(24)), verticalArrangement = Arrangement.spacedBy(d(16))) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(d(16)))
            Text(if (oud == null) "Tankbeurt" else "Tankbeurt ${dag(oud.t).format(datum)}", color = C.Text, fontSize = t(28),
                fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (oud != null) Knop(if (wisVraag) "Echt wissen?" else "Wissen") { if (wisVraag) onWis() else wisVraag = true }
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d(20))) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                val a = adres
                when {
                    veld != null -> Toetsen(::tik) { veld = null }
                    oud != null -> Text("Tik op een veld om het aan te passen.", color = C.Muted, fontSize = t(17), lineHeight = t(24))
                    a != null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(d(12))) {
                        val qr = remember(a) { qrCode(a).asImageBitmap() }
                        Image(qr, contentDescription = "QR-code voor je telefoon", modifier = Modifier.size(d(250)).clip(RoundedCornerShape(d(14))))
                        Text("Scan met je telefoon en kies je foto's van de pomp en de kilometerstand. Zelf invullen kan ook: tik op een veld.",
                            color = C.Muted, fontSize = t(16), lineHeight = t(22))
                    }
                    else -> Text("De radio zit nog niet op de hotspot van je telefoon. Zodra dat zo is, komt hier een QR-code. Zelf invullen kan ook: tik op een veld.",
                        color = C.Muted, fontSize = t(17), lineHeight = t(24))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d(10))) {
                val kies = { v: Veld -> veld = v; vers = true }
                Invoer(Veld.LITERS, liters, "–", veld, kies)
                Invoer(Veld.BEDRAG, if (bedrag.isEmpty()) "" else "€$bedrag", "–", veld, kies)
                Invoer(Veld.STAND, stand, verwacht?.let { "± $it" } ?: "mag leeg", veld, kies)
                Knop(if (vol) "✓  Helemaal vol" else "Niet helemaal vol", Modifier.fillMaxWidth()) { vol = !vol }
                Text(
                    fout ?: twijfel ?: status ?: prijs?.let { String.format(nl, "€%.3f per liter", it) } ?: "",
                    color = if (fout != null) C.Warn else C.Light, fontSize = t(16), lineHeight = t(21),
                )
            }
        }
        Knop("Opslaan", Modifier.fillMaxWidth(), vol = true, aan = klaar) {
            if (klaar) onBewaar(Beurt(oud?.t ?: System.currentTimeMillis(), l!!, e!!, k, vol, oud?.teller ?: teller()))
        }
    }
}

@Composable
private fun Invoer(v: Veld, waarde: String, leeg: String, gekozen: Veld?, onKies: (Veld) -> Unit) {
    val shape = RoundedCornerShape(d(14))
    Column(
        Modifier.fillMaxWidth().clip(shape).background(C.Card)
            .border(if (gekozen == v) 2.dp else 1.dp, if (gekozen == v) C.Orange else C.Line, shape)
            .clickable { onKies(v) }.padding(horizontal = d(14), vertical = d(10)),
    ) {
        Text(v.naam, color = C.Muted, fontSize = t(15))
        Text(waarde.ifEmpty { leeg }, color = if (waarde.isEmpty()) C.Muted else C.Text, fontSize = t(26))
    }
}

/** Eigen cijfertoetsen: groot genoeg voor in de auto, en het scherm verspringt niet door een toetsenbord. */
@Composable
private fun Toetsen(onTik: (String) -> Unit, onKlaar: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(d(8))) {
        for (rij in listOf("123", "456", "789", ",0⌫")) {
            Row(horizontalArrangement = Arrangement.spacedBy(d(8))) {
                for (c in rij) Box(
                    Modifier.weight(1f).height(d(68)).clip(RoundedCornerShape(d(12))).background(C.Card).clickable { onTik(c.toString()) },
                    contentAlignment = Alignment.Center,
                ) { Text(c.toString(), color = C.Text, fontSize = t(28)) }
            }
        }
        Knop("Klaar", Modifier.fillMaxWidth()) { onKlaar() }
    }
}

@Composable
private fun Knop(tekst: String, modifier: Modifier = Modifier, vol: Boolean = false, aan: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(d(14))
    Box(
        modifier.height(d(56)).clip(shape).background(if (vol && aan) C.Orange else C.Card)
            .border(1.dp, if (aan) C.Orange else C.Line, shape)
            .clickable(enabled = aan, onClick = onClick).padding(horizontal = d(18)),
        contentAlignment = Alignment.Center,
    ) {
        Text(tekst, color = if (!aan) C.Muted else if (vol) C.Bg else C.Orange, fontSize = t(18), fontWeight = FontWeight.Medium)
    }
}
