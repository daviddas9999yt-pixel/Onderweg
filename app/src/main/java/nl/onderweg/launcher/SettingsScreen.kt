package nl.onderweg.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Instellingen (lang drukken op de klok).
 * Bovenaan een voorbeeld dat meebeweegt; daaronder de keuze voor het licht en een dagdeel om te proberen.
 */
@Composable
fun SettingsScreen(
    theme: AppTheme,
    onTheme: (AppTheme) -> Unit,
    styles: Map<DayPart, LightStyle>,
    nowPart: DayPart,
    onPick: (DayPart, LightStyle) -> Unit,
    onDiagnose: () -> Unit,
    version: String,
    onCheckUpdate: () -> Unit,
    onBack: () -> Unit,
) {
    // Het dagdeel dat je nu instelt (begint bij het dagdeel van dit moment)
    var part by remember { mutableStateOf(nowPart) }
    val current = styles[part] ?: LightStyle.NEON
    val tryTint = part.tint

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
            Text("Instellingen", color = C.Text, fontSize = t(28), fontWeight = FontWeight.Light)
        }

        // Updates bovenaan, zodat je snel kunt zoeken
        Text("UPDATES", color = C.Orange, fontSize = t(12), letterSpacing = t(2.6), fontWeight = FontWeight.SemiBold)
        Row(
            Modifier
                .fillMaxWidth()
                .background(C.Card, RoundedCornerShape(d(14)))
                .border(1.dp, C.Line, RoundedCornerShape(d(14)))
                .clickable(onClick = onCheckUpdate)
                .padding(horizontal = d(18), vertical = d(14)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d(3))) {
                Text("Versie $version", color = C.Text, fontSize = t(19), fontWeight = FontWeight.Medium)
                Text("Tik om op GitHub te kijken of er een nieuwere versie is.", color = C.Muted, fontSize = t(14), lineHeight = t(19))
            }
            Text("ZOEK", color = C.Orange, fontSize = t(14), letterSpacing = t(1.5), fontWeight = FontWeight.SemiBold)
        }


        // Thema van het startscherm
        Text("THEMA", color = C.Orange, fontSize = t(12), letterSpacing = t(2.6), fontWeight = FontWeight.SemiBold)
        AppTheme.entries.forEach { th ->
            val on = th == theme
            val shape = RoundedCornerShape(d(14))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(C.Card, shape)
                    .border(if (on) 1.5.dp else 1.dp, if (on) C.Orange else C.Line, shape)
                    .clickable(role = Role.RadioButton) { onTheme(th) }
                    .padding(horizontal = d(18), vertical = d(14)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d(3))) {
                    Text(th.label, color = C.Text, fontSize = t(19), fontWeight = FontWeight.Medium)
                    Text(th.about, color = C.Muted, fontSize = t(14), lineHeight = t(19))
                }
                Spacer(Modifier.width(d(12)))
                Box(
                    Modifier.size(d(22)).border(1.5.dp, if (on) C.Orange else C.Line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (on) Box(Modifier.size(d(12)).background(C.Orange, CircleShape))
                }
            }
        }
        Spacer(Modifier.height(d(4)))

        // Voorbeeld: rijdend op 60 km/u, in het gekozen dagdeel met de lichtstijl van dat dagdeel
        Box(Modifier.fillMaxWidth().height(d(150)), contentAlignment = Alignment.Center) {
            LivingCar(
                tint = tryTint,
                speedKmh = 60,
                style = current,
                modifier = Modifier.widthIn(max = d(420)).fillMaxWidth(),
            )
        }
        Text(
            "Kies per dagdeel een eigen licht. Tik eerst op een dagdeel, dan op een stijl. Dit geldt voor het klassieke thema.",
            color = C.Muted, fontSize = t(14), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d(8), Alignment.CenterHorizontally)) {
            DayPart.entries.forEach { p ->
                val on = p == part
                val shape = RoundedCornerShape(d(10))
                Column(
                    Modifier
                        .background(C.Card, shape)
                        .border(if (on) 1.5.dp else 1.dp, if (on) C.Orange else C.Line, shape)
                        .clickable(role = Role.RadioButton) { part = p }
                        .padding(horizontal = d(14), vertical = d(8)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(d(3)),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(d(10)).background(p.tint, CircleShape))
                        Spacer(Modifier.width(d(6)))
                        Text(p.label + if (p == nowPart) " · nu" else "", color = if (on) C.Text else C.Label, fontSize = t(14))
                    }
                    Text((styles[p] ?: LightStyle.NEON).label, color = C.Muted, fontSize = t(12))
                }
            }
        }

        Text("LICHT OVER DE AUTO · " + part.label.uppercase(), color = C.Orange, fontSize = t(12), letterSpacing = t(2.6), fontWeight = FontWeight.SemiBold)
        LightStyle.entries.forEach { style ->
            val on = style == current
            val shape = RoundedCornerShape(d(14))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(C.Card, shape)
                    .border(if (on) 1.5.dp else 1.dp, if (on) C.Orange else C.Line, shape)
                    .clickable(role = Role.RadioButton) { onPick(part, style) }
                    .padding(horizontal = d(18), vertical = d(14)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(d(18)).background(lightColor(style, tryTint), CircleShape))
                Spacer(Modifier.width(d(16)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d(3))) {
                    Text(style.label, color = C.Text, fontSize = t(19), fontWeight = FontWeight.Medium)
                    Text(style.about, color = C.Muted, fontSize = t(14), lineHeight = t(19))
                }
                Spacer(Modifier.width(d(12)))
                Box(
                    Modifier.size(d(22)).border(1.5.dp, if (on) C.Orange else C.Line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (on) Box(Modifier.size(d(12)).background(C.Orange, CircleShape))
                }
            }
        }

        Text("GESPLITST SCHERM", color = C.Orange, fontSize = t(12), letterSpacing = t(2.6), fontWeight = FontWeight.SemiBold)
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val on = remember { SplitService.enabled(ctx) }
        val shape = RoundedCornerShape(d(14))
        Row(
            Modifier
                .fillMaxWidth()
                .background(C.Card, shape)
                .border(1.dp, C.Line, shape)
                .clickable { SplitService.openSettings(ctx) }
                .padding(horizontal = d(18), vertical = d(14)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d(3))) {
                Text("Zelf splitsen, zonder Split Screen-app", color = C.Text, fontSize = t(19), fontWeight = FontWeight.Medium)
                Text(
                    if (on) "Staat aan. De Waze-knop en de microfoon splitsen het scherm zelf."
                    else "Staat uit. Tik hier, kies \"Onderweg gesplitst scherm\" en zet het aan.",
                    color = C.Muted, fontSize = t(14), lineHeight = t(19),
                )
            }
            Spacer(Modifier.width(d(12)))
            Text(if (on) "AAN" else "UIT", color = if (on) C.Orange else C.Muted, fontSize = t(14), letterSpacing = t(1.5), fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.height(d(8)))
        Text(
            "Diagnose (CAN-bus)",
            color = C.Muted,
            fontSize = t(14),
            modifier = Modifier.clickable(onClick = onDiagnose).padding(vertical = d(8)),
        )
    }
}
