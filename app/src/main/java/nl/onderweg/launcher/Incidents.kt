package nl.onderweg.launcher

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * Meldingen onderweg: ongevallen, pechgevallen, stilstaande voertuigen en obstakels.
 * Bron: de veiligheidsmeldingen (SRTI) van de NDW, een klein bestand van zo'n 10 KB.
 */
data class Incident(
    val kind: Kind,
    val lat: Double,
    val lon: Double,
    val bearing: Double?,
    val road: String?,
) {
    enum class Kind(val label: String, val serious: Boolean) {
        ONGEVAL("Ongeval", true),
        PECH("Pechgeval", false),
        WERKVOERTUIG("Werkvoertuig of pijlwagen", false),
        STILSTAAND("Stilstaand voertuig", false),
        OBSTAKEL("Obstakel op de weg", true),
    }
}

/** Een melding gezien vanaf jouw plek. */
data class NearIncident(val incident: Incident, val km: Double, val ahead: Boolean, val sameDirection: Boolean)

class IncidentRepo(private val matrix: MatrixRepo) {
    @Volatile var all: List<Incident> = emptyList(); private set
    @Volatile var fetchedAt = 0L; private set

    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        try {
            val c = URL("https://opendata.ndw.nu/veiligheidsgerelateerde_informatie_srti.xml.gz").openConnection() as HttpURLConnection
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.setRequestProperty("User-Agent", "Onderweg/2.9 (eigen auto-launcher)")
            val out = mutableListOf<Incident>()
            GZIPInputStream(c.inputStream).use { input ->
                val xp = Xml.newPullParser()
                xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                xp.setInput(input, "UTF-8")
                var type: String? = null
                var lat: Double? = null
                var lon: Double? = null
                var bearing: Double? = null
                val details = mutableListOf<String>()
                var ev = xp.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        val n = xp.name.substringAfter(':')
                        when (n) {
                            "situationRecord" -> {
                                type = xp.getAttributeValue(null, "xsi:type")?.substringAfter(':')
                                lat = null; lon = null; bearing = null; details.clear()
                            }
                            "latitude" -> lat = xp.nextText().trim().toDoubleOrNull()
                            "longitude" -> lon = xp.nextText().trim().toDoubleOrNull()
                            "bearing" -> bearing = xp.nextText().trim().toDoubleOrNull()
                            "vehicleObstructionType", "vehicleType" -> details += xp.nextText().trim()
                        }
                    } else if (ev == XmlPullParser.END_TAG && xp.name.substringAfter(':') == "situationRecord") {
                        val la = lat
                        val lo = lon
                        val kind = when (type) {
                            "Accident" -> Incident.Kind.ONGEVAL
                            "GeneralObstruction" -> Incident.Kind.OBSTAKEL
                            "VehicleObstruction" -> when {
                                "brokenDownVehicle" in details -> Incident.Kind.PECH
                                "constructionOrMaintenanceVehicle" in details -> Incident.Kind.WERKVOERTUIG
                                else -> Incident.Kind.STILSTAAND
                            }
                            else -> null
                        }
                        if (kind != null && la != null && lo != null) {
                            out += Incident(kind, la, lo, bearing, matrix.roadNear(la, lo, bearing))
                        }
                        type = null
                    }
                    ev = xp.next()
                }
            }
            all = out
            fetchedAt = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Meldingen binnen [rangeKm], dichtstbij eerst. [heading] is je rijrichting, als die bekend is. */
    fun near(lat: Double, lon: Double, heading: Double?, rangeKm: Double = 30.0): List<NearIncident> =
        all.mapNotNull { i ->
            val km = distKm(lat, lon, i.lat, i.lon)
            if (km > rangeKm) return@mapNotNull null
            val same = heading != null && i.bearing != null && angleDiff(i.bearing, heading) <= 35
            val ahead = same && (km < 0.05 || angleDiff(bearingTo(lat, lon, i.lat, i.lon), heading!!) <= 40)
            NearIncident(i, km, ahead, same)
        }.sortedBy { it.km }

    /** De eerste melding vóór je, in jouw rijrichting, binnen [rangeKm]. */
    fun aheadOf(lat: Double, lon: Double, heading: Double, rangeKm: Double = 10.0): NearIncident? =
        near(lat, lon, heading, rangeKm).firstOrNull { it.ahead }
}
