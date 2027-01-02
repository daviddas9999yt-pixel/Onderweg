package nl.onderweg.launcher

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Zender(val id: String, val naam: String, val url: String, val hls: Boolean) {
    /** Publieke zenders: veel minder reclame dan de commerciële. */
    val publiek: Boolean get() = naam.startsWith("NPO ", true) || naam.contains("Concertzender", true)

    fun json(): JSONObject = JSONObject().put("id", id).put("naam", naam).put("url", url).put("hls", hls)
}

/** Nederlandse zenders met hun directe stream, uit de gratis database Radio Browser. */
object RadioZenders {
    private val SERVERS = listOf("de1.api.radio-browser.info", "fi1.api.radio-browser.info", "all.api.radio-browser.info")
    private const val DAG = 24 * 60 * 60 * 1000L

    private fun bestand(ctx: Context) = File(ctx.filesDir, "zenders.json")
    private fun sp(ctx: Context) = ctx.getSharedPreferences("radio", Context.MODE_PRIVATE)

    private fun lees(tekst: String?): List<Zender> = runCatching {
        val a = JSONArray(tekst ?: return emptyList())
        (0 until a.length()).map { a.getJSONObject(it) }
            .map { Zender(it.getString("id"), it.getString("naam"), it.getString("url"), it.optBoolean("hls")) }
    }.getOrDefault(emptyList())

    private fun schrijf(l: List<Zender>) = JSONArray().apply { l.forEach { put(it.json()) } }.toString()

    /** De bewaarde lijst, zodat de radio ook meteen iets toont zonder internet. */
    suspend fun bewaard(ctx: Context): List<Zender> = withContext(Dispatchers.IO) {
        lees(runCatching { bestand(ctx).readText() }.getOrNull())
    }

    /** Zelfde lijst, zonder te wachten (klein bestand). */
    fun lijst(ctx: Context): List<Zender> = lees(runCatching { bestand(ctx).readText() }.getOrNull())

    fun verouderd(ctx: Context) = System.currentTimeMillis() - bestand(ctx).lastModified() > DAG

    /** Haalt de lijst opnieuw op, populairste eerst. null als geen enkele server antwoordt. */
    suspend fun haalOp(ctx: Context): List<Zender>? = withContext(Dispatchers.IO) {
        for (s in SERVERS) {
            val l = runCatching {
                ontleed(vraag("https://$s/json/stations/bycountrycodeexact/NL?hidebroken=true&order=clickcount&reverse=true&limit=500"))
            }.getOrNull()
            if (!l.isNullOrEmpty()) {
                runCatching { bestand(ctx).writeText(schrijf(l)) }
                return@withContext l
            }
        }
        null
    }

    /** Radio Browser vraagt apps om te melden welke zender gekozen is; daar maken ze de volgorde van. */
    suspend fun meldKeuze(z: Zender) = withContext(Dispatchers.IO) {
        runCatching { vraag("https://${SERVERS[0]}/json/url/${z.id}") }
        Unit
    }

    private fun vraag(adres: String): String {
        val c = URL(adres).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 12000
            c.setRequestProperty("User-Agent", "Onderweg-launcher")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun ontleed(tekst: String): List<Zender> {
        val a = JSONArray(tekst)
        val gezien = HashSet<String>()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            val naam = o.optString("name").trim().replace(Regex("\\s+"), " ")
            val url = o.optString("url_resolved").ifBlank { o.optString("url") }.replace("&amp;", "&")
            // Veel zenders staan er dubbel in; de populairste versie blijft over
            // ("NPO Radio 2" = "NPO 2", "Radio 538" = "538 Radio", "Qmusic" = "QMUSIC NEDERLAND")
            val sleutel = naam.lowercase().replace(Regex("\\b(\\d+ ?k(bps|bit)?|aac|mp3|hd|hls|https?|npo|nl|nederland)\\b|radio"), "").filter { it.isLetterOrDigit() }
                .ifEmpty { naam.lowercase().filter { it.isLetterOrDigit() } }
            if (sleutel.isEmpty() || !(url.startsWith("http://") || url.startsWith("https://")) ||
                !gezien.add(sleutel) || !gezien.add(url.substringAfter("://"))) null
            else Zender(o.getString("stationuuid"), naam, url, o.optInt("hls") == 1)
        }
    }

    fun favorieten(ctx: Context) = lees(sp(ctx).getString("favorieten", null))
    fun bewaarFavorieten(ctx: Context, l: List<Zender>) = sp(ctx).edit().putString("favorieten", schrijf(l)).apply()
    fun laatste(ctx: Context): Zender? = lees(sp(ctx).getString("laatste", null)).firstOrNull()
    fun bewaarLaatste(ctx: Context, z: Zender) = sp(ctx).edit().putString("laatste", schrijf(listOf(z))).apply()
}
