package nl.onderweg.launcher

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Het symbool van één dag. */
data class DaySymbol(
    val date: LocalDate,
    val tradition: String,
    val name: String,
    val original: String,
    val subtitle: String,
    val paths: List<String>,
    val meaning: String,
    val question: String,
)

/**
 * Leest de symbolen uit assets/symbolen.json (eigen symbool per dag).
 * Voor dagen die daar (nog) niet in staan valt hij terug op het Azteekse dagteken
 * uit assets/dagtekens.json, dat hij zelf uitrekent.
 */
class SymbolRepo(ctx: Context) {
    private val byDate = HashMap<LocalDate, DaySymbol>()
    private var aztec: JSONObject? = null

    init {
        try {
            val root = JSONObject(ctx.assets.open("symbolen.json").bufferedReader().use { it.readText() })
            val days = root.getJSONArray("dagen")
            for (i in 0 until days.length()) {
                val o = days.getJSONObject(i)
                val p = o.getJSONArray("symbool")
                val date = LocalDate.parse(o.getString("datum"))
                byDate[date] = DaySymbol(
                    date = date,
                    tradition = o.getString("traditie"),
                    name = o.getString("naam"),
                    original = o.getString("origineel"),
                    subtitle = o.getString("origineel"),
                    paths = List(p.length()) { p.getString(it) },
                    meaning = o.getString("betekenis"),
                    question = o.getString("vraag"),
                )
            }
        } catch (_: Exception) { }
        try {
            aztec = JSONObject(ctx.assets.open("dagtekens.json").bufferedReader().use { it.readText() })
        } catch (_: Exception) { }
    }

    fun forDate(date: LocalDate): DaySymbol? = byDate[date] ?: aztecFor(date)

    private fun aztecFor(date: LocalDate): DaySymbol? {
        val a = aztec ?: return null
        val n = ChronoUnit.DAYS.between(LocalDate.of(2012, 12, 21), date)
        val s = Math.floorMod(19 + n, 20L).toInt()
        val num = Math.floorMod(3 + n, 13L).toInt() + 1
        val tekens = a.getJSONArray("tekens")
        val t = tekens.getJSONObject(s)
        val vragen = t.getJSONArray("vragen")
        val q = vragen.getString(Math.floorMod(Math.floorDiv(n, 20L) + 11, vragen.length().toLong()).toInt())
        return DaySymbol(
            date = date,
            tradition = "Azteekse dagkalender",
            name = t.getString("naam"),
            original = "$num · ${t.getString("nahuatl")}",
            subtitle = t.getString("kern"),
            paths = listOf("M12 4 A8 8 0 1 0 12.01 4", "M12 8 V16 M8 12 H16"),
            meaning = t.getString("betekenis") + " " + t.getString("achtergrond"),
            question = q,
        )
    }
}

/** Tekent een symbool (paden in een vak van 24×24) als dunne oranje lijnen, optioneel met gloed. */
@Composable
fun Glyph(paths: List<String>, modifier: Modifier, strokeWidth: Float = 1.3f, glow: Boolean = false) {
    val parsed = remember(paths) { paths.map { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier) {
        val s = minOf(size.width, size.height) / 24f
        val dx = (size.width - 24f * s) / 2f
        val dy = (size.height - 24f * s) / 2f
        translate(dx, dy) {
            scale(s, s, pivot = Offset.Zero) {
                if (glow) parsed.forEach {
                    drawPath(it, C.Orange.copy(alpha = 0.18f), style = Stroke(width = strokeWidth * 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                parsed.forEach {
                    drawPath(it, C.Orange, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}

