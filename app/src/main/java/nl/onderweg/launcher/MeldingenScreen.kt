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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Locale

private val nlLocale = Locale.forLanguageTag("nl-NL")

fun kmText(km: Double): String = if (km < 1) "${(Math.round(km * 1000 / 50.0) * 50).coerceAtLeast(50)} m" else String.format(nlLocale, "%.1f km", km).replace(",0 km", " km")

private fun compass(b: Double?): String? {
    b ?: return null
    val names = listOf("noord", "noordoost", "oost", "zuidoost", "zuid", "zuidwest", "west", "noordwest")
    return names[(((b + 22.5) % 360) / 45).toInt().coerceIn(0, 7)]
}

/** Meldingen onderweg: ongevallen, pech en obstakels in de buurt, dichtstbij eerst. */
@Composable
fun MeldingenScreen(items: List<NearIncident>, updated: String?, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(C.Bg).verticalScroll(rememberScrollState()).padding(d(24)),
        verticalArrangement = Arrangement.spacedBy(d(14)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(d(16)))
            Column(verticalArrangement = Arrangement.spacedBy(d(4))) {
                Text("MELDINGEN" + (updated?.let { " · BIJGEWERKT $it" } ?: ""), color = C.Muted, fontSize = t(12), letterSpacing = t(2.4), fontWeight = FontWeight.Medium)
                val ahead = items.count { it.ahead }
                Text(
                    when {
                        items.isEmpty() -> "Geen meldingen binnen 30 km"
                        ahead > 0 -> "${items.size} meldingen binnen 30 km, $ahead vóór je"
                        else -> "${items.size} meldingen binnen 30 km"
                    },
                    color = C.Text, fontSize = t(26), fontWeight = FontWeight.Light,
                )
            }
        }

        items.forEach { n ->
            val i = n.incident
            val shape = RoundedCornerShape(d(14))
            val accent = if (i.kind.serious) C.Warn else C.Orange
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(C.Card, shape)
                    .border(1.dp, if (n.ahead) accent.copy(alpha = 0.6f) else C.Line, shape)
                    .padding(horizontal = d(16), vertical = d(14)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Wegschildje (als het wegnummer bekend is)
                Box(
                    Modifier
                        .widthIn(min = d(54))
                        .height(d(34))
                        .background(if (i.road != null) Color(0xFFC8262B) else C.Line, RoundedCornerShape(d(7)))
                        .border(1.5.dp, if (i.road != null) Color(0xFFF3EEE4) else C.Line, RoundedCornerShape(d(7)))
                        .padding(horizontal = d(8)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(i.road ?: "–", color = Color.White, fontSize = t(16), fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(d(16)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d(4))) {
                    Text(i.kind.label, color = C.Text, fontSize = t(18), fontWeight = FontWeight.Medium)
                    val where = when {
                        n.ahead -> "Vóór je, op jouw rijbaan"
                        n.sameDirection -> "Achter je, zelfde richting"
                        else -> compass(i.bearing)?.let { "Verkeer richting $it" } ?: "In de buurt"
                    }
                    Text(where, color = if (n.ahead) accent else C.Muted, fontSize = t(14))
                }
                Box(Modifier.size(width = d(4), height = d(34)).background(accent, RoundedCornerShape(d(2))))
                Spacer(Modifier.width(d(14)))
                Text(kmText(n.km), color = C.Text, fontSize = t(22), fontWeight = FontWeight.Light, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = d(74)))
            }
        }

        Text(
            "Bron: veiligheidsmeldingen van de NDW. Echte filelengtes staan hier niet in; die zie je in Waze.",
            color = C.Muted, fontSize = t(12), lineHeight = t(17),
        )
        Spacer(Modifier.height(d(8)))
    }
}
