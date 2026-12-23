package nl.onderweg.launcher

import android.content.Context
import android.util.Xml
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos

/**
 * Matrixborden boven de snelweg, uit de open data van de NDW.
 * De plekken van de borden zitten in de app (msi_portals.json); wat ze tonen halen we live op.
 */
data class Portal(val lat: Double, val lon: Double, val bearing: Double, val road: String, val signs: List<String>)

/** Wat één bord toont. [speed] is gezet bij een snelheidsbord. */
data class SignShows(val kind: String, val speed: Int?, val redRing: Boolean)

class MatrixRepo(private val ctx: Context) {

    private val portals: List<Portal> by lazy {
        try {
            val arr = JSONArray(ctx.assets.open("msi_portals.json").bufferedReader().use { it.readText() })
            List(arr.length()) { i ->
                val a = arr.getJSONArray(i)
                val ids = a.getJSONArray(4)
                Portal(a.getDouble(0), a.getDouble(1), a.getDouble(2), a.getString(3), List(ids.length()) { ids.getString(it) })
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Wat alle borden in Nederland nu tonen (alleen borden die iets tonen), met het moment van ophalen. */
    @Volatile var shows: Map<String, SignShows> = emptyMap(); private set
    @Volatile var fetchedAt = 0L; private set

    /**
     * Het eerstvolgende portaal vóór je, binnen [rangeKm], in jouw rijrichting.
     * [heading] is je rijrichting in graden (0 = noord).
     */
    fun ahead(lat: Double, lon: Double, heading: Double, rangeKm: Double = 2.0): Pair<Portal, Double>? {
        var best: Portal? = null
        var bestKm = Double.MAX_VALUE
        val dLat = rangeKm / 111.0
        val dLon = rangeKm / (111.0 * cos(Math.toRadians(lat)))
        for (p in portals) {
            if (abs(p.lat - lat) > dLat || abs(p.lon - lon) > dLon) continue
            if (angleDiff(p.bearing, heading) > 35) continue       // zelfde rijrichting
            val km = distKm(lat, lon, p.lat, p.lon)
            if (km > rangeKm || km >= bestKm) continue
            if (km > 0.05 && angleDiff(bearingTo(lat, lon, p.lat, p.lon), heading) > 40) continue // vóór je
            best = p; bestKm = km
        }
        return best?.let { it to bestKm }
    }

    /** Het wegnummer (A1, A50 …) van het dichtstbijzijnde portaal in dezelfde rijrichting, binnen [maxKm]. */
    fun roadNear(lat: Double, lon: Double, bearing: Double?, maxKm: Double = 0.8): String? {
        var best: Portal? = null
        var bestKm = maxKm
        val dLat = maxKm / 111.0
        val dLon = maxKm / (111.0 * cos(Math.toRadians(lat)))
        for (p in portals) {
            if (abs(p.lat - lat) > dLat || abs(p.lon - lon) > dLon) continue
            if (bearing != null && angleDiff(p.bearing, bearing) > 45) continue
            val km = distKm(lat, lon, p.lat, p.lon)
            if (km < bestKm) { best = p; bestKm = km }
        }
        return best?.road?.takeIf { it.isNotBlank() }
    }

    /** Wat een portaal toont: de snelheid (als die er staat) en of er rijstroken dicht zijn. */
    fun portalShows(p: Portal): PortalShows? {
        val s = p.signs.mapNotNull { shows[it] }
        if (s.isEmpty()) return null
        val speed = s.mapNotNull { it.speed }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val closed = s.count { it.kind == "lane_closed" }
        val red = s.any { it.speed != null && it.redRing }
        if (speed == null && closed == 0) return null
        return PortalShows(speed, red, closed)
    }

    /** Haalt de stand van alle matrixborden op (zo'n 1 MB). */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        try {
            val c = URL("https://opendata.ndw.nu/Matrixsignaalinformatie.xml.gz").openConnection() as HttpURLConnection
            c.connectTimeout = 10000
            c.readTimeout = 20000
            c.setRequestProperty("User-Agent", "Onderweg/2.4 (eigen auto-launcher)")
            val out = HashMap<String, SignShows>(4096)
            GZIPInputStream(c.inputStream).use { input ->
                val xp = Xml.newPullParser()
                xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                xp.setInput(input, "UTF-8")
                var inSignId = false
                var inDisplay = false
                var id: String? = null
                var ev = xp.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    when (ev) {
                        XmlPullParser.START_TAG -> {
                            val n = xp.name.substringAfter(':')
                            when {
                                n == "event" -> { id = null; inDisplay = false }
                                n == "sign_id" -> inSignId = true
                                n == "uuid" && inSignId -> id = xp.nextText().trim()
                                n == "display" -> inDisplay = true
                                inDisplay && id != null -> {
                                    if (n != "blank") {
                                        val red = xp.getAttributeValue(null, "red_ring") == "true"
                                        val speed = if (n == "speedlimit") xp.nextText().trim().toIntOrNull() else null
                                        out[id!!] = SignShows(n, speed, red)
                                    }
                                    inDisplay = false
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            val n = xp.name.substringAfter(':')
                            if (n == "sign_id") inSignId = false
                            if (n == "display") inDisplay = false
                        }
                    }
                    ev = xp.next()
                }
            }
            shows = out
            fetchedAt = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            false
        }
    }
}

data class PortalShows(val speed: Int?, val redRing: Boolean, val lanesClosed: Int)

internal fun angleDiff(a: Double, b: Double): Double {
    val d = abs(((a - b) % 360 + 540) % 360 - 180)
    return d
}

internal fun bearingTo(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val p1 = Math.toRadians(lat1)
    val p2 = Math.toRadians(lat2)
    val dl = Math.toRadians(lon2 - lon1)
    val y = kotlin.math.sin(dl) * cos(p2)
    val x = cos(p1) * kotlin.math.sin(p2) - kotlin.math.sin(p1) * cos(p2) * cos(dl)
    return (Math.toDegrees(atan2(y, x)) + 360) % 360
}

/** Het bord zoals boven de weg: donker vlak, rode rand, witte cijfers. Een kruis als er rijstroken dicht zijn. */
@Composable
fun MatrixSign(shows: PortalShows, size: androidx.compose.ui.unit.Dp) {
    val ring = Color(0xFFFF5F4A)
    Box(
        Modifier
            .size(size)
            .background(Color(0xFF05080E), CircleShape)
            .border(if (shows.speed != null && shows.redRing) 3.dp else 1.dp, if (shows.speed != null && shows.redRing) ring else C.Line, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (shows.speed != null) {
            Text("${shows.speed}", color = Color.White, fontSize = t(24), fontWeight = FontWeight.SemiBold)
        } else {
            Text("✕", color = ring, fontSize = t(26), fontWeight = FontWeight.Bold)
        }
    }
}
