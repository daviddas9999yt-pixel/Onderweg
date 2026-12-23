package nl.onderweg.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFmt = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.forLanguageTag("nl-NL"))

/** De inspiratiepagina: het symbool van de dag groot, met betekenis en vraag. */
@Composable
fun InspirationScreen(today: DaySymbol, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .verticalScroll(rememberScrollState())
            .padding(d(24)),
        verticalArrangement = Arrangement.spacedBy(d(18)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(d(16)))
            Text(
                "${today.date.format(dayFmt)} · ${today.tradition}".uppercase(),
                color = C.Muted, fontSize = t(12), letterSpacing = t(2.4), fontWeight = FontWeight.Medium,
            )
        }

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(d(8))) {
            Box(
                Modifier.size(d(190)).background(C.Orange.copy(alpha = 0.06f), RoundedCornerShape(50)),
                contentAlignment = Alignment.Center,
            ) {
                Glyph(today.paths, Modifier.size(d(130)), strokeWidth = 0.7f, glow = true)
            }
            Text(today.original.uppercase(), color = C.Orange, fontSize = t(14), letterSpacing = t(3.5), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(today.name, color = C.Text, fontSize = t(52), lineHeight = t(56), fontWeight = FontWeight.ExtraLight, textAlign = TextAlign.Center)
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))

        Column(verticalArrangement = Arrangement.spacedBy(d(10))) {
            Text("BETEKENIS", color = C.Orange, fontSize = t(12), letterSpacing = t(2.6), fontWeight = FontWeight.SemiBold)
            Text(today.meaning, color = C.Label, fontSize = t(19), lineHeight = t(29))
        }

        val shape = RoundedCornerShape(d(16))
        Column(
            Modifier.fillMaxWidth().background(C.Card, shape).border(1.dp, C.Line, shape).padding(d(20)),
            verticalArrangement = Arrangement.spacedBy(d(10)),
        ) {
            Text("VRAAG VOOR VANDAAG", color = C.Orange, fontSize = t(12), letterSpacing = t(2.6), fontWeight = FontWeight.SemiBold)
            Text(today.question, color = C.Text, fontSize = t(25), lineHeight = t(34), fontWeight = FontWeight.Light)
        }
    }
}
