package nl.onderweg.launcher

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ───────────────────────── Kleur van het moment ─────────────────────────

object DayTint {
    val Peach = Color(0xFFFF7424)   // ochtend: warm oranje (zon is oranje)
    val Copper = Color(0xFFFFAA2B)  // middag: goudoranje (zon is zonnegeel)
    val Amber = Color(0xFFF23E1A)   // avond: diep oranjerood (zon is oranjerood)
    val Moon = Color(0xFFA9CCF5)    // nacht: zacht maanblauw
}

/** Kleur van de auto, volgens de stand van de zon op jouw plek. */
fun dayTint(now: LocalDateTime, lat: Double, lon: Double): Color {
    val (rise, set) = sunTimes(lat, lon, now.toLocalDate()) ?: (8 * 60 + 45 to 16 * 60 + 30)
    val m = now.hour * 60 + now.minute
    // Precies gelijk met de hemel: zodra de maan er staat (na zonsondergang, tot een kwartier
    // voor zonsopkomst) is de auto maanblauw; overdag kleurt hij geleidelijk mee met de zon.
    fun mix(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))
    // Loopt exact gelijk met de zon in de hemel (zelfde tijden en overgangen), steeds een tikje warmer
    return when {
        m < rise - 15 || m > set -> DayTint.Moon
        m < rise -> DayTint.Peach
        m < rise + 90 -> mix(DayTint.Peach, DayTint.Copper, (m - rise) / 90f)
        m > set - 90 -> mix(DayTint.Copper, DayTint.Amber, (m - (set - 90)) / 90f)
        else -> DayTint.Copper
    }
}

/** Hoe het licht over de auto stroomt. Te kiezen op de instellingenpagina. */
enum class LightStyle(val key: String, val label: String, val about: String, val strength: Float) {
    NEON("neon", "Neon", "De tegenkleur, vol en elektrisch. Past bij elk dagdeel en knalt het meest.", 1.3f),
    TEGEN("tegen", "Tegenkleur", "De tegenkleur, zachter en rustiger.", 1f),
    GLOED("gloed", "Witgloeiend", "Dezelfde kleur als de auto, bijna wit. Alsof de lijnen van binnenuit gloeien.", 1.3f),
    UV("uv", "Ultraviolet", "Altijd elektrisch violet, wat het dagdeel ook is. Jouw vaste kenmerk.", 1f);

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: NEON
    }
}

/** De vier dagdelen, precies gelijk met de zon en de maan in de hemel. */
enum class DayPart(val key: String, val label: String) {
    OCHTEND("ochtend", "Ochtend"), MIDDAG("middag", "Middag"), AVOND("avond", "Avond"), NACHT("nacht", "Nacht");

    val tint: Color
        get() = when (this) {
            OCHTEND -> DayTint.Peach
            MIDDAG -> DayTint.Copper
            AVOND -> DayTint.Amber
            NACHT -> DayTint.Moon
        }
}

fun dayPart(now: LocalDateTime, lat: Double, lon: Double): DayPart {
    val (rise, set) = sunTimes(lat, lon, now.toLocalDate()) ?: (8 * 60 + 45 to 16 * 60 + 30)
    val m = now.hour * 60 + now.minute
    return when {
        m < rise - 15 || m > set -> DayPart.NACHT
        m < rise + 90 -> DayPart.OCHTEND
        m > set - 90 -> DayPart.AVOND
        else -> DayPart.MIDDAG
    }
}

class SettingsPrefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("instellingen", Context.MODE_PRIVATE)

    /** Lichtstijl per dagdeel. Zonder eigen keuze geldt de oude, algemene keuze (of Neon). */
    fun lightStyle(part: DayPart): LightStyle =
        LightStyle.of(sp.getString("licht_" + part.key, null) ?: sp.getString("licht", null))

    fun setLightStyle(part: DayPart, v: LightStyle) = sp.edit().putString("licht_" + part.key, v.key).apply()

    fun allStyles(): Map<DayPart, LightStyle> = DayPart.entries.associateWith { lightStyle(it) }

    // De oude "Klassiek"-vormgeving is uit de instellingen gehaald: altijd Levende horizon
    fun theme(): AppTheme = AppTheme.HORIZON
    fun setTheme(v: AppTheme) = sp.edit().putString("thema", v.key).apply()
}

/** Het uiterlijk van het startscherm. Te wisselen in Instellingen. */
enum class AppTheme(val key: String, val label: String, val about: String) {
    HORIZON("horizon", "Levende horizon", "Heuvels, lucht, zon en maan die meebewegen, met af en toe een verrassing."),
    KLASSIEK("klassiek", "Klassiek", "Het vorige scherm, met de grote zonneboog en het licht dat je per dagdeel kiest.");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: HORIZON
    }
}

/** Soort weer voor de levende horizon, uit de WMO-weercode van Open-Meteo. */
fun weatherKind(code: Int?, rain: String?): String = when (code) {
    45, 48 -> "mist"
    in 71..77, 85, 86 -> "sneeuw"
    in 51..67, in 80..82, in 95..99 -> "regen"
    else -> if (rain?.startsWith("Regen,") == true) "regen" else "helder"
}

private fun hsvColor(h: Float, s: Float, v: Float) = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))

/** De kleur van het stromende licht bij een stijl en de kleur van de auto. */
fun lightColor(style: LightStyle, tint: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(tint.toArgb(), hsv)
    return when (style) {
        LightStyle.NEON -> hsvColor((hsv[0] + 180f) % 360f, 1f, 1f)
        LightStyle.TEGEN -> complement(tint)
        LightStyle.GLOED -> hsvColor((hsv[0] + 25f) % 360f, 0.35f, 1f)
        LightStyle.UV -> hsvColor(285f, 0.75f, 1f)
    }
}

/** De complementaire kleur: de tegenhanger op de kleurcirkel, iets voller en lichter gemaakt. */
fun complement(c: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    hsv[0] = (hsv[0] + 180f) % 360f
    hsv[1] = hsv[1].coerceAtLeast(0.75f).coerceAtMost(0.9f)
    hsv[2] = 1f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * De auto in de kleur van het moment, met een licht in de complementaire kleur dat over de lijnen stroomt.
 * Stilstaand ademt hij rustig. Rijdend stroomt het licht van voor naar achter:
 * in de stad heel traag, op de snelweg vloeiend sneller.
 */
@Composable
fun LivingCar(tint: Color, speedKmh: Int, style: LightStyle = LightStyle.NEON, modifier: Modifier = Modifier) {
    val color by animateColorAsState(tint, animationSpec = tween(4000), label = "tint")
    val glow = lightColor(style, color)
    val k = style.strength
    val speed by rememberUpdatedState(speedKmh)
    var phase by remember { mutableFloatStateOf(0f) }   // positie van het licht (0..1)
    var breath by remember { mutableFloatStateOf(0f) }  // ademhaling (0..1)
    var flow by remember { mutableFloatStateOf(0f) }    // hoe zichtbaar het licht is (0..1), loopt zacht op en af

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                if (last != 0L) {
                    val dt = ((t - last) / 1e9f).coerceAtMost(0.1f)
                    breath = (breath + dt / 7f) % 1f
                    val moving = speed >= 3
                    flow = (flow + (if (moving) dt / 2.5f else -dt / 2.5f)).coerceIn(0f, 1f)
                    if (flow > 0f) {
                        // Rondjes per seconde: kwadratisch, dus in de stad heel traag
                        // 30 km/u ≈ één keer per 7 s, 50 km/u ≈ 4 s, 100 km/u ≈ 1,6 s, 130 km/u ≈ 1 s
                        val v = (speed.coerceIn(0, 140) / 130f)
                        val cps = 0.10f + v * v * 0.9f
                        phase = (phase + dt * cps) % 1f
                    }
                }
                last = t
            }
        }
    }

    val breathAlpha = 0.86f + 0.14f * ((sin(breath * 2 * PI) + 1) / 2).toFloat()
    val baseAlpha = breathAlpha + (1f - breathAlpha) * flow

    Image(
        painter = painterResource(R.drawable.car_side),
        contentDescription = "Autostatus openen",
        contentScale = ContentScale.Fit,
        colorFilter = ColorFilter.tint(color),
        alpha = baseAlpha,
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (flow > 0f) {
                    val w = size.width
                    val band = w * 0.38f
                    val x = -band + (w + 2 * band) * phase   // voor (links) naar achter (rechts)
                    // Zachte gloed in de complementaire kleur, zonder harde rand of witte kern
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.25f to glow.copy(alpha = (0.12f * k).coerceAtMost(1f) * flow),
                            0.50f to glow.copy(alpha = (0.40f * k).coerceAtMost(1f) * flow),
                            0.72f to glow.copy(alpha = (0.70f * k).coerceAtMost(1f) * flow),
                            0.88f to glow.copy(alpha = (0.40f * k).coerceAtMost(1f) * flow),
                            1f to Color.Transparent,
                            startX = x - band * 1.6f, endX = x + band * 0.4f,
                        ),
                        blendMode = BlendMode.SrcAtop,
                    )
                }
            },
    )
}

// ───────────────────────── Maan ─────────────────────────

/** Fase van de maan: 0 = nieuwe maan, 0.5 = volle maan. */
fun moonPhase(now: LocalDateTime = LocalDateTime.now()): Double {
    val epoch = LocalDateTime.of(2000, 1, 6, 18, 14).toEpochSecond(ZoneOffset.UTC)
    val t = now.atZone(java.time.ZoneId.systemDefault()).toEpochSecond()
    val days = (t - epoch) / 86400.0
    val p = (days / 29.530588853) % 1.0
    return if (p < 0) p + 1 else p
}

fun moonName(p: Double): String = when {
    p < 0.03 || p > 0.97 -> "Nieuwe maan"
    p < 0.22 -> "Wassende sikkel"
    p < 0.28 -> "Eerste kwartier"
    p < 0.47 -> "Wassende maan"
    p < 0.53 -> "Volle maan"
    p < 0.72 -> "Afnemende maan"
    p < 0.78 -> "Laatste kwartier"
    else -> "Afnemende sikkel"
}

/** Klein maantje dat laat zien hoe vol hij is. */
@Composable
fun MoonGlyph(phase: Double, size: Dp, lit: Color = Color(0xFFD5DEEA)) {
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2f * 0.92f
        val c = Offset(this.size.width / 2, this.size.height / 2)
        drawCircle(Color(0xFF1D2B42), radius = r, center = c)
        val k = cos(2 * PI * phase).toFloat()            // 1 = nieuw, -1 = vol
        val a = abs(k) * r
        val outer = Rect(c.x - r, c.y - r, c.x + r, c.y + r)
        val inner = Rect(c.x - a, c.y - r, c.x + a, c.y + r)
        val waxing = phase < 0.5
        val path = Path().apply {
            moveTo(c.x, c.y - r)
            // verlichte helft van de rand
            arcTo(outer, -90f, if (waxing) 180f else -180f, false)
            // terminator terug naar boven
            val bulgeToLit = k > 0 // sikkel: terminator buigt naar de verlichte kant
            val sweep = when {
                waxing && bulgeToLit -> -180f
                waxing -> 180f
                bulgeToLit -> 180f
                else -> -180f
            }
            if (a > 0.5f) arcTo(inner, 90f, sweep, false) else lineTo(c.x, c.y - r)
            close()
        }
        drawPath(path, lit)
    }
}

// ───────────────────────── Vallende sterren ─────────────────────────

private data class Shower(val name: String, val month: Int, val day: Int, val before: Int, val after: Int, val look: String)

private val showers = listOf(
    Shower("Quadrantiden", 1, 3, 2, 1, "naar het noordoosten"),
    Shower("Lyriden", 4, 22, 2, 1, "naar het oosten"),
    Shower("Eta-Aquariden", 5, 6, 2, 2, "laag in het zuidoosten, vlak voor zonsopkomst"),
    Shower("Perseïden", 8, 12, 3, 2, "naar het noordoosten"),
    Shower("Draconiden", 10, 8, 1, 1, "naar het noorden"),
    Shower("Orioniden", 10, 21, 2, 2, "naar het oosten"),
    Shower("Leoniden", 11, 17, 1, 1, "naar het oosten"),
    Shower("Geminiden", 12, 14, 2, 1, "naar het oosten"),
    Shower("Ursiden", 12, 22, 1, 1, "naar het noorden"),
)

/** "Vannacht vallende sterren …" rond de top van een zwerm, alleen 's avonds en 's nachts. */
fun meteorTonight(now: LocalDateTime): String? {
    if (now.hour in 6..16) return null
    val night = if (now.hour < 6) now.toLocalDate().minusDays(1) else now.toLocalDate()
    for (s in showers) {
        val peak = LocalDate.of(night.year, s.month, s.day)
        val diff = java.time.temporal.ChronoUnit.DAYS.between(peak, night)
        if (diff in -s.before..s.after) {
            val wanneer = if (diff == 0L) "Vannacht top van de" else "Vannacht"
            return "$wanneer ${s.name} · vallende sterren, kijk ${s.look}"
        }
    }
    return null
}

// ───────────────────────── Internet ─────────────────────────

private fun get(url: String): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 8000
    c.readTimeout = 8000
    c.setRequestProperty("User-Agent", "Onderweg/2.4 (eigen auto-launcher)")
    c.setRequestProperty("Accept", "application/json")
    return c.inputStream.bufferedReader().use { it.readText() }
}

data class Weather(val temp: Int?, val rain: String?, val code: Int? = null, val wind: Double? = null, val clouds: Int? = null, val windDir: Int? = null)

/** Temperatuur nu, en regen in het komende uur (per kwartier, Open-Meteo). */
suspend fun fetchWeather(lat: Double, lon: Double): Weather? = withContext(Dispatchers.IO) {
    try {
        val j = JSONObject(get(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,precipitation,weather_code,wind_speed_10m,wind_direction_10m,cloud_cover&minutely_15=precipitation&forecast_minutely_15=6&timezone=auto"
        ))
        val cur = j.getJSONObject("current")
        val temp = cur.getDouble("temperature_2m").roundToInt()
        val nowRain = cur.optDouble("precipitation", 0.0)
        val m = j.getJSONObject("minutely_15")
        val times = m.getJSONArray("time")
        val pr = m.getJSONArray("precipitation")
        val now = LocalDateTime.now()
        val slots = mutableListOf<Pair<Int, Double>>() // minuten vanaf nu, mm
        for (i in 0 until times.length()) {
            val t = LocalDateTime.parse(times.getString(i))
            val mins = java.time.Duration.between(now, t).toMinutes().toInt()
            if (mins in -14..60) slots += mins.coerceAtLeast(0) to pr.optDouble(i, 0.0)
        }
        val wet = 0.1
        val rain = when {
            nowRain >= wet || (slots.firstOrNull()?.second ?: 0.0) >= wet -> {
                val dry = slots.firstOrNull { it.second < wet && it.first > 0 }
                if (dry != null) "Regen, droog over ${roundQ(dry.first)} min" else "Regen, het komende uur"
            }
            else -> slots.firstOrNull { it.second >= wet }?.let { "Regen over ${roundQ(it.first)} min" }
        }
        // In Nederland en net daarbuiten: de echte regenradar van Buienradar gaat voor
        var code: Int? = if (cur.has("weather_code")) cur.optInt("weather_code") else null
        var rainText = rain
        buienradar(lat, lon)?.let { br ->
            rainText = br.text
            val isRainCode = code != null && (code in 51..67 || code in 80..82 || code in 95..99)
            val isSnowCode = code != null && (code in 71..77 || code == 85 || code == 86)
            // De radar ziet alleen dát er iets valt; Open-Meteo en de temperatuur zeggen of het sneeuw is
            if (br.now && !isRainCode && !isSnowCode) code = if (temp <= 1) 71 else 61
            if (!br.now && (isRainCode || isSnowCode)) code = 3
            val snowy = code != null && (code in 71..77 || code == 85 || code == 86)
            if (snowy) rainText = rainText?.replace("Regen", "Sneeuw")
        }
        Weather(temp, rainText, code,
            if (cur.has("wind_speed_10m")) cur.optDouble("wind_speed_10m") else null,
            if (cur.has("cloud_cover")) cur.optInt("cloud_cover") else null,
            if (cur.has("wind_direction_10m")) cur.optInt("wind_direction_10m") else null)
    } catch (_: Exception) {
        null
    }
}

private class Radar(val now: Boolean, val text: String?)

/** Regen voor de komende twee uur uit de radar van Buienradar (per 5 minuten). Null buiten het gebied of bij een fout. */
private fun buienradar(lat: Double, lon: Double): Radar? {
    if (lat !in 50.5..54.0 || lon !in 2.5..7.6) return null
    return try {
        val txt = get("https://gpsgadget.buienradar.nl/data/raintext?lat=${"%.2f".format(java.util.Locale.US, lat)}&lon=${"%.2f".format(java.util.Locale.US, lon)}")
        val now = java.time.LocalTime.now()
        val slots = txt.lines().mapNotNull { l ->
            val p = l.trim().split('|'); if (p.size < 2) return@mapNotNull null
            val v = p[0].trim().replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
            val t = runCatching { java.time.LocalTime.parse(p[1].trim()) }.getOrNull() ?: return@mapNotNull null
            var mins = java.time.Duration.between(now, t).toMinutes().toInt()
            if (mins < -720) mins += 1440
            if (mins > 720) mins -= 1440
            val mm = if (v <= 0) 0.0 else Math.pow(10.0, (v - 109) / 32)
            if (mins in -4..120) mins.coerceAtLeast(0) to mm else null
        }
        if (slots.isEmpty()) return null
        val wet = 0.1
        val raining = slots.first().second >= wet
        val text = if (raining) {
            val dry = slots.firstOrNull { it.second < wet && it.first > 0 }
            if (dry != null) "Regen, droog over ${roundQ(dry.first)} min" else "Regen, de komende twee uur"
        } else slots.firstOrNull { it.second >= wet }?.let { "Regen over ${roundQ(it.first)} min" }
        Radar(raining, text)
    } catch (_: Exception) { null }
}

private fun roundQ(m: Int) = ((m + 7) / 15 * 15).coerceAtLeast(5)

data class Weetje(val title: String, val text: String, val km: Double)

/**
 * Een weetje over een plek vlak bij je, uit de Nederlandse Wikipedia.
 * [skip]: titels die je onlangs al zag.
 */
suspend fun fetchWeetje(lat: Double, lon: Double, skip: Set<String>): Weetje? = withContext(Dispatchers.IO) {
    try {
        val url = "https://nl.wikipedia.org/w/api.php?action=query&format=json&formatversion=2" +
            "&generator=geosearch&ggscoord=" + URLEncoder.encode("$lat|$lon", "UTF-8") +
            "&ggsradius=10000&ggslimit=20&prop=extracts%7Ccoordinates&exintro=1&explaintext=1&exsentences=2&exlimit=20"
        val pages = JSONObject(get(url)).optJSONObject("query")?.optJSONArray("pages") ?: return@withContext null
        val list = mutableListOf<Weetje>()
        for (i in 0 until pages.length()) {
            val p = pages.getJSONObject(i)
            val title = p.optString("title")
            val text = p.optString("extract").trim()
            if (title.isBlank() || text.length < 40 || title in skip) continue
            if (title.startsWith("Lijst van")) continue
            val co = p.optJSONArray("coordinates")?.optJSONObject(0) ?: continue
            val km = distKm(lat, lon, co.getDouble("lat"), co.getDouble("lon"))
            list += Weetje(title, text.replace(Regex("\\s*\\([^)]*\\)"), ""), km)
        }
        list.minByOrNull { it.km }
    } catch (_: Exception) {
        null
    }
}

fun distKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * asin(sqrt(a))
}

/** Gemiddelde adviesprijs Euro 95 van vandaag (CBS), in euro per liter. */
suspend fun fetchFuelPrice(): Double? = withContext(Dispatchers.IO) {
    try {
        val j = JSONObject(get("https://opendata.cbs.nl/ODataApi/odata/80416ned/TypedDataSet?\$orderby=Perioden%20desc&\$top=5"))
        val rows = j.getJSONArray("value")
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val key = row.keys().asSequence().firstOrNull { it.startsWith("BenzineEuro95") } ?: continue
            val v = row.optDouble(key, Double.NaN)
            if (!v.isNaN() && v > 0.5) return@withContext v
        }
        null
    } catch (_: Exception) {
        null
    }
}

/** Schatting (1 op 15) tot er twee volle tankbeurten zijn; daarna telt je echte verbruik. */
const val LITERS_PER_100KM = 100.0 / 15.0
