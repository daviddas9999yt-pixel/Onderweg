package nl.onderweg.launcher

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/** Wat er op een foto staat: een pomp, een kilometerstand, of geen van beide. */
data class Gelezen(val bon: Bon? = null, val stand: Int? = null)

class SleutelFout : Exception()

/** Laat Gemini de cijfers lezen. De sleutel gaat in een header mee, nooit in het adres. */
class GeminiLezer(private val sleutel: String, private val basis: String = "https://generativelanguage.googleapis.com/v1beta") {

    fun lees(foto: ByteArray): Gelezen {
        val vraag = JSONObject().put("contents", org.json.JSONArray().put(JSONObject().put("parts", org.json.JSONArray()
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", soort(foto)).put("data", Base64.getEncoder().encodeToString(foto))))
            .put(JSONObject().put("text", VRAAG))))).toString()
        var laatste: IOException? = null
        for (m in MODELLEN) {
            val (status, tekst) = roep("POST", "$basis/models/$m:generateContent", vraag)
            when {
                status == 200 -> return ontleed(tekst)
                sleutelFout(status, tekst) -> throw SleutelFout()
                else -> laatste = IOException("Gemini $status") // te druk of model bestaat niet meer: volgende proberen
            }
        }
        throw laatste ?: IOException("Gemini")
    }

    /** Werkt deze sleutel? */
    fun klopt(): Boolean {
        val (status, tekst) = roep("GET", "$basis/models?pageSize=1", null)
        if (status == 200) return true
        if (sleutelFout(status, tekst)) return false
        throw IOException("Gemini $status")
    }

    private fun sleutelFout(status: Int, tekst: String) =
        status == 401 || status == 403 || (status == 400 && tekst.contains("API_KEY_INVALID"))

    private fun roep(methode: String, adres: String, body: String?): Pair<Int, String> {
        val c = URL(adres).openConnection() as HttpURLConnection
        try {
            c.requestMethod = methode
            c.connectTimeout = 8_000
            c.readTimeout = 40_000
            c.setRequestProperty("x-goog-api-key", sleutel)
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = c.responseCode
            val s = if (status in 200..299) c.inputStream else c.errorStream
            return status to (s?.bufferedReader()?.use { it.readText() } ?: "")
        } finally { c.disconnect() }
    }

    companion object {
        // Op volgorde; de laatste is een vaste naam die Google zelf laat meeschuiven
        private val MODELLEN = listOf("gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-flash-latest")

        private const val VRAAG = "Op deze foto staat het display van een benzinepomp of het dashboard van een auto. " +
            "Lees de cijfers precies af en raad nooit. Antwoord alleen met JSON: " +
            "{\"bedrag\":getal|null,\"liters\":getal|null,\"literprijs\":getal|null,\"kilometerstand\":geheel getal|null}. " +
            "Gebruik een punt als decimaalteken. kilometerstand is de totaalstand (ODO), niet de dagteller (TRIP A/B) en niet de actieradius. " +
            "Is iets niet goed leesbaar of staat het er niet, gebruik dan null."

        private fun soort(f: ByteArray) = when {
            f.size > 2 && f[0] == 0xFF.toByte() && f[1] == 0xD8.toByte() -> "image/jpeg"
            f.size > 2 && f[0] == 0x89.toByte() -> "image/png"
            else -> "image/heic"
        }

        fun ontleed(antwoord: String): Gelezen = try {
            val delen = JSONObject(antwoord).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
            val t = (0 until delen.length()).map { delen.getJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }
            val o = JSONObject(t.substring(t.indexOf('{'), t.lastIndexOf('}') + 1))
            fun g(n: String) = o.optDouble(n, Double.NaN).takeIf { !it.isNaN() }
            val l = g("liters"); val e = g("bedrag")
            if (l != null || e != null) Gelezen(bon = FotoLezer.controle(l, g("literprijs"), e))
            else Gelezen(stand = g("kilometerstand")?.toInt()?.takeIf { it in 1..999_999 })
        } catch (_: Exception) { Gelezen() }
    }
}
