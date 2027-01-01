package nl.onderweg.launcher

import java.io.File
import java.util.zip.ZipFile

/** Zoekt in een app-bestand (APK) naar teksten die de naam van een intern bericht kunnen zijn. Puur Kotlin, dus los te testen. */
object BerichtZoeker {
    private val metPunt = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
    private val hoofdletters = Regex("[A-Z][A-Z0-9]*(_[A-Z0-9]+)+")
    private val woorden = listOf("key", "knob", "vol", "btn", "button", "cmd", "mcu", "can", "steer", "swc", "wheel",
        "rotat", "encoder", "media", "music", "action", "event", "broadcast")
    private val nietVan = listOf("android.", "androidx.", "java.", "javax.", "kotlin.", "kotlinx.", "com.google.", "com.android.", "org.", "dalvik.", "sun.")
    private val bestand = listOf(".java", ".kt", ".xml", ".png", ".so", ".txt", ".json", ".db", ".apk", ".com", ".cn", ".jpg", ".bin")

    /** [ruim]: bij de CAN-app zelf alles meenemen, bij andere apps alleen namen met een knop- of berichtwoord. */
    fun isNaam(s: String, ruim: Boolean): Boolean {
        if (s.length !in 6..100) return false
        // Radiobouwers noemen hun berichten soms alsof ze van Android zelf zijn
        val alsAndroid = s.startsWith("android.intent.action.") || (ruim && (s.startsWith("android.") || s.startsWith("com.android.")))
        if ((!alsAndroid && nietVan.any { s.startsWith(it) }) || bestand.any { s.lowercase().endsWith(it) }) return false
        if (!metPunt.matches(s) && !(ruim && hoofdletters.matches(s))) return false
        return ruim || woorden.any { s.lowercase().contains(it) }
    }

    fun inApk(apk: File, ruim: Boolean): Set<String> {
        val uit = LinkedHashSet<String>()
        ZipFile(apk).use { zip ->
            for (e in zip.entries()) {
                if (!e.name.startsWith("classes") || !e.name.endsWith(".dex") || e.size > 40_000_000) continue
                teksten(zip.getInputStream(e).use { it.readBytes() }) { if (isNaam(it, ruim)) uit.add(it) }
            }
        }
        return uit
    }

    /** Loopt de tekstentabel van een dex-bestand af (alleen gewone ASCII-teksten tot 100 tekens). */
    fun teksten(b: ByteArray, neem: (String) -> Unit) {
        fun u4(p: Int) = (b[p].toInt() and 255) or ((b[p + 1].toInt() and 255) shl 8) or ((b[p + 2].toInt() and 255) shl 16) or ((b[p + 3].toInt() and 255) shl 24)
        if (b.size < 0x70 || b[0] != 'd'.code.toByte() || b[1] != 'e'.code.toByte() || b[2] != 'x'.code.toByte()) return
        val aantal = u4(0x38)
        val tabel = u4(0x3C)
        for (i in 0 until aantal) {
            val plek = tabel + i * 4
            if (plek < 0 || plek + 4 > b.size) return
            var p = u4(plek)
            if (p < 0 || p >= b.size) continue
            while (p < b.size && b[p] < 0) p++   // lengte (uleb128) overslaan
            p++
            val begin = p
            while (p < b.size && b[p] > 0 && p - begin <= 100) p++
            if (p < b.size && b[p].toInt() == 0 && p - begin in 6..100) neem(String(b, begin, p - begin, Charsets.US_ASCII))
        }
    }
}
