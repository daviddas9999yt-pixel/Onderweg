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
    onKnopTest: () -> Unit,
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


        // Proef met de draaiknop in de auto
        Text("DRAAIKNOP", color = C.Orange, fontSize = t(12), letterSpacing = t(2.6), fontWeight = FontWeight.SemiBold)
        Row(
            Modifier
                .fillMaxWidth()
                .background(C.Card, RoundedCornerShape(d(14)))
                .border(1.dp, C.Line, RoundedCornerShape(d(14)))
                .clickable(onClick = onKnopTest)
                .padding(horizontal = d(18), vertical = d(14)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d(3))) {
                Text("Draaiknop testen", color = C.Text, fontSize = t(19), fontWeight = FontWeight.Medium)
                Text("Kijk of de radio het doorgeeft als je aan de knop in de auto draait.", color = C.Muted, fontSize = t(14), lineHeight = t(19))
            }
            Text("TEST", color = C.Orange, fontSize = t(14), letterSpacing = t(1.5), fontWeight = FontWeight.SemiBold)
        }

        // Wolken aan of uit
        Text("LUCHT", color = C.Orange, fontSize = t(12), letterSpacing = t(2.6), fontWeight = FontWeight.SemiBold)
        run {
            val wctx = androidx.compose.ui.platform.LocalContext.current
            val sp = wctx.getSharedPreferences("onderweg", android.content.Context.MODE_PRIVATE)
            var wolken by remember { mutableStateOf(sp.getBoolean("wolken", true)) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(C.Card, RoundedCornerShape(d(14)))
                    .border(1.dp, C.Line, RoundedCornerShape(d(14)))
                    .clickable { wolken = !wolken; sp.edit().putBoolean("wolken", wolken).apply() }
                    .padding(horizontal = d(18), vertical = d(14)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d(3))) {
                    Text("Wolken", color = C.Text, fontSize = t(19), fontWeight = FontWeight.Medium)
                    Text(if (wolken) "Wolken drijven mee met het echte weer. Tik om ze uit te zetten." else "Geen wolken, alleen een open lucht. Tik om ze weer aan te zetten.",
                        color = C.Muted, fontSize = t(14), lineHeight = t(19))
                }
                Text(if (wolken) "AAN" else "UIT", color = if (wolken) C.Orange else C.Muted, fontSize = t(14), letterSpacing = t(1.5), fontWeight = FontWeight.SemiBold)
            }
        }

        // Automatisch starten: na het opstarten van de radio Onderweg zelf weer naar voren halen
        Text("AUTOMATISCH STARTEN", color = C.Orange, fontSize = t(12), letterSpacing = t(2.6), fontWeight = FontWeight.SemiBold)
        run {
            val bctx = androidx.compose.ui.platform.LocalContext.current
            var mag by remember { mutableStateOf(BootReceiver.allowed(bctx)) }
            // na terugkomen uit de Android-instellingen even opnieuw kijken
            androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1500); mag = BootReceiver.allowed(bctx) } }
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(C.Card, RoundedCornerShape(d(14)))
                    .border(1.dp, C.Line, RoundedCornerShape(d(14)))
                    .clickable {
                        try {
                            bctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:" + bctx.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Exception) {
                            Launch.toast(bctx, "Zet in Instellingen bij Apps, Onderweg, \"Weergeven vóór andere apps\" aan")
                        }
                    }
                    .padding(horizontal = d(18), vertical = d(14)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d(3))) {
                    Text(if (mag) "Aan" else "Nog niet toegestaan", color = C.Text, fontSize = t(19), fontWeight = FontWeight.Medium)
                    Text("Na het opstarten van de radio haalt Onderweg zichzelf naar voren. Daarvoor moet Onderweg \"Weergeven vóór andere apps\" mogen.",
                        color = C.Muted, fontSize = t(14), lineHeight = t(19))
                }
                Text(if (mag) "OK" else "TOESTAAN", color = C.Orange, fontSize = t(14), letterSpacing = t(1.5), fontWeight = FontWeight.SemiBold)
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
