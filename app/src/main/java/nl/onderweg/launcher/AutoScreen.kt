package nl.onderweg.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Autostatus. Deuren en lichten komen later via de CAN-bus;
 * tot die tijd staan ze uit en tonen de waarden een streepje.
 */
@Composable
fun AutoScreen(
    outsideTemp: Int?,
    doorOpen: Boolean = false,
    lightsOn: Boolean = false,
    per100: Double? = null,
    onVerbruik: () -> Unit = {},
    onBack: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .padding(d(24))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(d(16)))
            Text("Auto", color = C.Text, fontSize = t(28), fontWeight = FontWeight.Medium)
        }

        Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(.8f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxHeight(0.9f).width(d(200))) {
                    drawCarTopView(doorOpen, lightsOn)
                }
            }
            RittenPanel(Modifier.weight(1.4f).fillMaxHeight())
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d(12))) {
            Value("Buiten", outsideTemp?.let { "$it°" } ?: "–", Modifier.weight(1f))
            Value("Motor", "–", Modifier.weight(1f))
            Value("Accu", "–", Modifier.weight(1f))
            Value("Verbruik", per100?.let { eenOp(it) } ?: "–", Modifier.weight(1.4f).clip(RoundedCornerShape(d(14))).clickable(onClick = onVerbruik))
        }
    }
}

@Composable
fun BackButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(d(14))
    Box(
        Modifier
            .size(d(52))
            .clip(shape)
            .background(C.Card)
            .border(1.dp, C.Line, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.ChevronLeft, contentDescription = "Terug", tint = C.Orange, modifier = Modifier.size(d(30)))
    }
}

@Composable
internal fun Value(label: String, value: String, modifier: Modifier) {
    val shape = RoundedCornerShape(d(14))
    Column(
        modifier
            .clip(shape)
            .background(C.Card)
            .border(1.dp, C.Line, shape)
            .padding(d(14)),
        verticalArrangement = Arrangement.spacedBy(d(4)),
    ) {
        Text(label.uppercase(), color = C.Muted, fontSize = t(13), letterSpacing = t(2.3), fontWeight = FontWeight.Medium)
        Text(value, color = C.Orange, fontSize = t(29))
    }
}

/** Dezelfde dunne oranje lijnauto van bovenaf als in het ontwerp (ontwerpmaten 150×274). */
private fun DrawScope.drawCarTopView(doorOpen: Boolean, lightsOn: Boolean) {
    val s = minOf(size.width / 150f, size.height / 274f)
    val ox = (size.width - 150f * s) / 2f
    val oy = (size.height - 274f * s) / 2f + 24f * s
    fun p(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)

    fun path(block: Path.() -> Unit) = Path().apply(block)
    fun Path.m(x: Float, y: Float) = moveTo(ox + x * s, oy + y * s)
    fun Path.l(x: Float, y: Float) = lineTo(ox + x * s, oy + y * s)
    fun Path.c(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) =
        cubicTo(ox + x1 * s, oy + y1 * s, ox + x2 * s, oy + y2 * s, ox + x * s, oy + y * s)

    val body = path {
        m(45f, 14f); c(60f, 8f, 90f, 8f, 105f, 14f); c(118f, 20f, 124f, 34f, 124f, 52f)
        l(124f, 206f); c(124f, 226f, 116f, 238f, 100f, 240f); c(85f, 242f, 65f, 242f, 50f, 240f)
        c(34f, 238f, 26f, 226f, 26f, 206f); l(26f, 52f); c(26f, 34f, 32f, 20f, 45f, 14f); close()
    }
    val windshield = path { m(36f, 74f); c(55f, 62f, 95f, 62f, 114f, 74f); l(108f, 98f); c(88f, 92f, 62f, 92f, 42f, 98f); close() }
    val rear = path { m(42f, 184f); c(62f, 190f, 88f, 190f, 108f, 184f); l(112f, 204f); c(94f, 212f, 56f, 212f, 38f, 204f); close() }
    val mirrorL = path { m(18f, 80f); l(26f, 84f); l(26f, 92f); l(16f, 90f); close() }
    val mirrorR = path { m(132f, 80f); l(124f, 84f); l(124f, 92f); l(134f, 90f); close() }

    val o = C.Orange
    // zachte gloed
    drawPath(body, o.copy(alpha = 0.12f), style = Stroke(width = 10f * s, join = StrokeJoin.Round))
    drawPath(body, o, style = Stroke(width = 2.2f * s, join = StrokeJoin.Round))
    drawPath(windshield, o.copy(alpha = 0.6f), style = Stroke(width = 1.2f * s))
    drawPath(rear, o.copy(alpha = 0.6f), style = Stroke(width = 1.2f * s))
    drawRoundRect(o.copy(alpha = 0.45f), topLeft = p(44f, 104f), size = Size(62f * s, 70f * s), cornerRadius = CornerRadius(10f * s), style = Stroke(1.2f * s))
    for ((x, y) in listOf(22f to 36f, 118f to 36f, 22f to 176f, 118f to 176f)) {
        drawRoundRect(o.copy(alpha = 0.5f), topLeft = p(x, y), size = Size(10f * s, 34f * s), cornerRadius = CornerRadius(4f * s), style = Stroke(1.2f * s))
    }
    drawPath(mirrorL, o.copy(alpha = 0.6f), style = Stroke(width = 1.2f * s))
    drawPath(mirrorR, o.copy(alpha = 0.6f), style = Stroke(width = 1.2f * s))

    if (lightsOn) {
        val l1 = path { m(34f, 22f); c(40f, 18f, 48f, 16f, 54f, 16f) }
        val l2 = path { m(116f, 22f); c(110f, 18f, 102f, 16f, 96f, 16f) }
        drawPath(l1, C.Light, style = Stroke(width = 3f * s, cap = StrokeCap.Round))
        drawPath(l2, C.Light, style = Stroke(width = 3f * s, cap = StrokeCap.Round))
    }
    if (doorOpen) {
        val door = path { m(124f, 134f); l(148f, 170f); l(144f, 174f); l(124f, 150f); close() }
        drawPath(door, C.Warn, style = Fill)
        drawPath(door, C.Warn, style = Stroke(width = 1.5f * s, join = StrokeJoin.Round))
    }
}



/** Ritten: totaal van deze week en deze maand, en de laatste ritten met kosten. */
@Composable
private fun RittenPanel(modifier: Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ritten = androidx.compose.runtime.remember { Ritten.all(ctx) }
    val nl = java.util.Locale("nl", "NL")
    val zone = java.time.ZoneId.systemDefault()
    val today = java.time.LocalDate.now()
    val weekStart = today.minusDays((today.dayOfWeek.value - 1).toLong())
    fun day(r: Ritten.Rit) = java.time.Instant.ofEpochMilli(r.start).atZone(zone).toLocalDate()
    val week = ritten.filter { !day(it).isBefore(weekStart) }
    val maand = ritten.filter { day(it).month == today.month && day(it).year == today.year }
    fun sum(l: List<Ritten.Rit>): String {
        val km = l.sumOf { it.km }; val eur = l.mapNotNull { it.eur }.sum()
        return String.format(nl, "%.0f km", km) + (if (eur > 0) String.format(nl, " · €%.2f", eur) else "")
    }
    Column(modifier.padding(start = d(12)), verticalArrangement = Arrangement.spacedBy(d(10))) {
        Text("RITTEN", color = C.Orange, fontSize = t(13), letterSpacing = t(2.6), fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(d(12))) {
            Value("Deze week", sum(week), Modifier.weight(1f))
            Value("Deze maand", sum(maand), Modifier.weight(1f))
        }
        if (ritten.isEmpty()) {
            Text("Nog geen ritten opgeslagen. Na elke rit (een half uur stilstaan) komt hij hier te staan.", color = C.Muted, fontSize = t(16), lineHeight = t(22))
        } else {
            val fmt = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", nl)
            androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(d(6))) {
                items(ritten.size.coerceAtMost(60)) { i ->
                    val r = ritten[i]
                    Row(Modifier.fillMaxWidth().background(C.Card, androidx.compose.foundation.shape.RoundedCornerShape(d(10))).padding(horizontal = d(14), vertical = d(10)),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(java.time.Instant.ofEpochMilli(r.start).atZone(zone).format(fmt), color = C.Muted, fontSize = t(16), modifier = Modifier.weight(1f))
                        Text(String.format(nl, "%.1f km · %d min", r.km, r.min) + (r.eur?.let { String.format(nl, " · €%.2f", it) } ?: ""),
                            color = C.Text, fontSize = t(17))
                    }
                }
            }
        }
    }
}
