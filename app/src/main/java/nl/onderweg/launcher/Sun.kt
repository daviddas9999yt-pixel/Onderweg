package nl.onderweg.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Zonsopkomst en -ondergang in minuten na middernacht (lokale tijd), volgens de NOAA-benadering. */
fun sunTimes(lat: Double, lon: Double, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Pair<Int, Int>? {
    val n = date.dayOfYear
    val g = 2 * Math.PI / 365.0 * (n - 1)
    val eqTime = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
    val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) +
        0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
    val latR = Math.toRadians(lat)
    val x = cos(Math.toRadians(90.833)) / (cos(latR) * cos(decl)) - tan(latR) * tan(decl)
    if (x < -1 || x > 1) return null // poolnacht of middernachtzon
    val ha = Math.toDegrees(acos(x))
    val offset = zone.rules.getOffset(date.atStartOfDay()).totalSeconds / 60
    val rise = 720 - 4 * (lon + ha) - eqTime + offset
    val set = 720 - 4 * (lon - ha) - eqTime + offset
    return rise.toInt() to set.toInt()
}

private fun hm(m: Int) = "%02d:%02d".format(((m / 60) % 24 + 24) % 24, ((m % 60) + 60) % 60)

/** Dunne gestippelde boog met een oranje zonnetje op de plek waar de zon nu staat. */
@Composable
fun SunArc(now: LocalDateTime, lat: Double, lon: Double) {
    val times = sunTimes(lat, lon, now.toLocalDate()) ?: (8 * 60 + 45 to 16 * 60 + 30)
    val (rise, set) = times
    val nowM = now.hour * 60 + now.minute
    val day = nowM in rise..set
    val f = ((nowM - rise).toFloat() / (set - rise)).coerceIn(0f, 1f)

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(d(4))) {
        Canvas(Modifier.width(d(150)).height(d(54))) {
            val sx = size.width / 150f
            val sy = size.height / 54f
            val arc = Path().apply {
                moveTo(6 * sx, 48 * sy)
                quadraticTo(75 * sx, -28 * sy, 144 * sx, 48 * sy)
            }
            drawPath(arc, Color(0xFF2B3B57),
                style = Stroke(width = 1.4f * sx, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * sx, 4f * sx))))
            drawLine(C.Line, Offset(0f, 48 * sy), Offset(size.width, 48 * sy), strokeWidth = 1f)
            val u = 1 - f
            val x = (u * u * 6 + 2 * u * f * 75 + f * f * 144) * sx
            val y = (u * u * 48 + 2 * u * f * (-28) + f * f * 48) * sy
            if (day) drawCircle(C.Orange.copy(alpha = 0.18f), radius = 11 * sx, center = Offset(x, y))
            drawCircle(if (day) C.Orange else Color(0xFF2B3B57), radius = 5 * sx, center = Offset(x, y))
        }
        Row(Modifier.width(d(150)), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(hm(rise), color = C.Muted, fontSize = t(12), letterSpacing = t(1))
            Text(hm(set), color = C.Muted, fontSize = t(12), letterSpacing = t(1))
        }
    }
}

private fun lerpColor(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color, t: Float) =
    androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))

/**
 * De grote hemel bovenin het midden.
 * Overdag een zon die langs de boog loopt: 's ochtends oranje, 's middags warm zonnegeel,
 * vlak voor zonsondergang oranjerood. 's Avonds en 's nachts een grote maan met sterren.
 */
@Composable
fun BigSky(now: LocalDateTime, lat: Double, lon: Double, moon: Double, width: androidx.compose.ui.unit.Dp, note: String? = null) {
    val (rise, set) = sunTimes(lat, lon, now.toLocalDate()) ?: (8 * 60 + 45 to 16 * 60 + 30)
    val m = now.hour * 60 + now.minute
    val day = m in rise..set              // zon zichtbaar
    val arcShown = m in (rise - 15)..set  // boog verschijnt een kwartier voor zonsopkomst, verdwijnt bij ondergang
    val morning = androidx.compose.ui.graphics.Color(0xFFFF8A2A)
    val noon = androidx.compose.ui.graphics.Color(0xFFFFD23F)  // vrolijk, warm zonnegeel
    val evening = androidx.compose.ui.graphics.Color(0xFFFF4A1E)
    // Kleur van de zon: oranje → zonnegeel in de eerste 90 minuten, zonnegeel → oranjerood in de laatste 90 minuten
    val sunColor = when {
        m < rise + 90 -> lerpColor(morning, noon, (m - rise) / 90f)
        m > set - 90 -> lerpColor(noon, evening, (m - (set - 90)) / 90f)
        else -> noon
    }
    val f = ((m - rise).toFloat() / (set - rise).coerceAtLeast(1)).coerceIn(0f, 1f)

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(d(2))) {
        Canvas(Modifier.width(width).height(width * 0.29f)) {
            val w = size.width
            val h = size.height
            val base = h * 0.91f
            val ax = w * 0.045f
            val bx = w - ax
            val cx = w / 2
            val peak = -h * 0.41f
            if (arcShown) {
            val arc = Path().apply { moveTo(ax, base); quadraticBezierTo(cx, peak, bx, base) }
            drawPath(arc, androidx.compose.ui.graphics.Color(0xFF2B3B57), style = Stroke(width = 1.5f * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * density, 6f * density)), cap = StrokeCap.Round))
            drawLine(androidx.compose.ui.graphics.Color(0xFF1D2B42), Offset(0f, base), Offset(w, base), strokeWidth = 1f * density)
            }
            if (day) {
                val x = (1 - f) * (1 - f) * ax + 2 * (1 - f) * f * cx + f * f * bx
                val y = (1 - f) * (1 - f) * base + 2 * (1 - f) * f * peak + f * f * base
                val r = h * 0.17f
                drawCircle(sunColor.copy(alpha = 0.10f), radius = r * 2.4f, center = Offset(x, y))
                drawCircle(sunColor.copy(alpha = 0.18f), radius = r * 1.7f, center = Offset(x, y))
                drawCircle(sunColor, radius = r, center = Offset(x, y))
            } else if (!arcShown) {
                val star = androidx.compose.ui.graphics.Color(0xFFB9C6DA)
                listOf(0.19f to 0.30f, 0.33f to 0.14f, 0.69f to 0.17f, 0.81f to 0.40f, 0.59f to 0.73f).forEachIndexed { i, (sx, sy) ->
                    drawCircle(star, radius = (1f + (i % 3) * 0.3f) * density, center = Offset(w * sx, h * sy))
                }
                val r = h * 0.30f
                val c = Offset(cx, h * 0.48f)
                drawCircle(androidx.compose.ui.graphics.Color(0xFFD5DEEA).copy(alpha = 0.06f), radius = r * 1.45f, center = c)
                drawCircle(androidx.compose.ui.graphics.Color(0xFF18243A), radius = r, center = c)
                val k = kotlin.math.cos(2 * Math.PI * moon).toFloat()
                val a = kotlin.math.abs(k) * r
                val waxing = moon < 0.5
                val outer = Rect(c.x - r, c.y - r, c.x + r, c.y + r)
                val inner = Rect(c.x - a, c.y - r, c.x + a, c.y + r)
                val path = Path().apply {
                    moveTo(c.x, c.y - r)
                    arcTo(outer, -90f, if (waxing) 180f else -180f, false)
                    val sweep = when {
                        waxing && k > 0 -> -180f
                        waxing -> 180f
                        k > 0 -> 180f
                        else -> -180f
                    }
                    if (a > 0.5f) arcTo(inner, 90f, sweep, false) else lineTo(c.x, c.y - r)
                    close()
                }
                drawPath(path, androidx.compose.ui.graphics.Color(0xFFD5DEEA))
            }
        }
        if (!arcShown && note != null) {
            // 's Nachts onder de maan: vallende sterren, als die er zijn
            Text(
                note, color = C.Label, fontSize = t(13), lineHeight = t(17), maxLines = 2,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.width(width * 0.91f),
            )
        } else {
            Row(Modifier.width(width * 0.91f).height(d(18)), horizontalArrangement = Arrangement.SpaceBetween) {
                if (arcShown) {
                    Text(hm(rise), color = C.Muted, fontSize = t(13), letterSpacing = t(0.5))
                    Text(hm(set), color = C.Muted, fontSize = t(13), letterSpacing = t(0.5))
                }
            }
        }
    }
}
