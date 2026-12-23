package nl.onderweg.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime

data class TileData(
    val slot: Slot,
    val label: String,
    val icon: ImageVector,
    val appIcon: ImageBitmap? = null,
    val imageRes: Int? = null,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PanelScreen(
    now: LocalDateTime,
    time: String,
    date: String,
    temp: Int?,
    lat: Double,
    lon: Double,
    symbol: DaySymbol?,
    speed: Int,
    avgSpeed: Int?,
    tripKm: String,
    tripUnit: String,
    rain: String?,
    meteor: String?,
    moon: Double,
    carTint: androidx.compose.ui.graphics.Color,
    sign: PortalShows?,
    lightStyle: LightStyle,
    incident: NearIncident?,
    onIncident: () -> Unit,
    onCloud: () -> Unit,
    tiles: List<TileData>,
    onTile: (Slot) -> Unit,
    onLongTile: (Slot) -> Unit,
    onCar: () -> Unit,
    onSymbol: () -> Unit,
    showSplit: Boolean,
    onSplit: () -> Unit,
    onMic: () -> Unit,
    onDiagnose: () -> Unit,
) {
    val noRipple = remember { MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .padding(d(24))
    ) {
        // Klok + datum | grote zon of maan | symbool van de dag boven het weer
        Row(Modifier.fillMaxWidth().padding(horizontal = d(4)), verticalAlignment = Alignment.Bottom) {
            Column(
                Modifier.combinedClickable(interactionSource = noRipple, indication = null, onClick = onDiagnose, onLongClick = onDiagnose)
            ) {
                Text(time, color = C.Text, fontSize = t(96), lineHeight = t(92), fontWeight = FontWeight.Light, letterSpacing = t(-3))
                Spacer(Modifier.height(d(6)))
                Text(date.uppercase(), color = C.Muted, fontSize = t(14), letterSpacing = t(3), fontWeight = FontWeight.Medium, maxLines = 1)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                BigSky(now, lat, lon, moon, if (showSplit) d(420) else d(200), note = meteor)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(d(10)), modifier = Modifier.padding(bottom = d(4))) {
                // Symbool van de dag: groot, boven de temperatuur (tik = inspiratiepagina)
                if (symbol != null) {
                    Column(
                        Modifier.clickable(interactionSource = noRipple, indication = null, onClick = onSymbol),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(d(4)),
                    ) {
                        Glyph(symbol.paths, Modifier.size(d(78)), strokeWidth = 1.0f)
                        Text(
                            symbol.name.uppercase(), color = C.Orange, fontSize = t(11), letterSpacing = t(1.6), lineHeight = t(14),
                            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.widthIn(max = d(170)),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.Cloud, contentDescription = "Buienradar openen", tint = C.Orange,
                        modifier = Modifier.size(d(24)).clickable(interactionSource = noRipple, indication = null, onClick = onCloud),
                    )
                    Spacer(Modifier.width(d(8)))
                    Text(temp?.let { "$it°" } ?: "–°", color = C.Text, fontSize = t(26), fontWeight = FontWeight.Light)
                }
                if (rain != null) {
                    Text(rain, color = C.Orange, fontSize = t(13), letterSpacing = t(0.5), maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(d(16)))
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))

        // De auto in de kleur van het moment (tik = autostatus), met daaronder eventueel vallende sterren
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(interactionSource = noRipple, indication = null, onClick = onCar),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            LivingCar(
                tint = carTint,
                speedKmh = speed,
                style = lightStyle,
                modifier = Modifier
                    .padding(start = d(18), bottom = d(10))
                    .widthIn(max = d(400))
                    .fillMaxWidth(),
            )
        }

        // Snelheid + ritgegevens + microfoon
        Row(Modifier.padding(horizontal = d(4)), verticalAlignment = Alignment.CenterVertically) {
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$speed", color = C.Orange, fontSize = t(104), lineHeight = t(96), fontWeight = FontWeight.Light, letterSpacing = t(-4))
                    Spacer(Modifier.width(d(10)))
                    Text("KM/U", color = C.Muted, fontSize = t(14), letterSpacing = t(3), fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = d(16)))
                }
                Spacer(Modifier.height(d(8)))
                Box(Modifier.width(d(56)).height(d(2)).background(C.Orange))
            }
            if (sign != null) {
                Spacer(Modifier.width(d(16)))
                MatrixSign(sign, d(62))
            }
            Spacer(Modifier.width(d(28)))
            Box(Modifier.width(1.dp).height(d(100)).background(C.Line))
            Spacer(Modifier.width(d(28)))
            Column(verticalArrangement = Arrangement.spacedBy(d(14))) {
                Stat("Gem. snelheid", avgSpeed?.toString() ?: "–", "km/u")
                Stat("Rit", tripKm, tripUnit)
            }
            // De lege ruimte tussen de ritgegevens en de knoppen: hier komt een melding vóór je
            Box(Modifier.weight(1f).padding(horizontal = d(16)), contentAlignment = Alignment.Center) {
                InfoLine(incident = incident, onIncident = onIncident)
            }
            if (showSplit) {
                Box(
                    Modifier
                        .size(d(78))
                        .clip(CircleShape)
                        .background(C.Card)
                        .border(1.5.dp, C.Orange, CircleShape)
                        .clickable(onClick = onSplit),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Navigation, contentDescription = "Waze ernaast zetten", tint = C.Orange, modifier = Modifier.size(d(34)))
                }
                Spacer(Modifier.width(d(14)))
            }
            Box(
                Modifier
                    .size(d(78))
                    .clip(CircleShape)
                    .background(C.Card)
                    .border(1.5.dp, C.Orange, CircleShape)
                    .clickable(onClick = onMic),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Mic, contentDescription = "Google Assistent starten", tint = C.Orange, modifier = Modifier.size(d(34)))
            }
        }
        Spacer(Modifier.height(d(18)))

        // Knoppen
        Row(Modifier.fillMaxWidth().height(d(146)), horizontalArrangement = Arrangement.spacedBy(d(12))) {
            tiles.forEach { tile ->
                Tile(
                    tile = tile,
                    onClick = { onTile(tile.slot) },
                    onLongClick = { onLongTile(tile.slot) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, unit: String) {
    Column(verticalArrangement = Arrangement.spacedBy(d(4))) {
        Text(label.uppercase(), color = C.Muted, fontSize = t(12), letterSpacing = t(2.6), fontWeight = FontWeight.Medium, maxLines = 1)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = C.Text, fontSize = t(26), fontWeight = FontWeight.Normal)
            Spacer(Modifier.width(d(6)))
            Text(unit, color = C.Muted, fontSize = t(15), modifier = Modifier.padding(bottom = d(3)), maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Tile(tile: TileData, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(d(14))
    Column(
        modifier
            .clip(shape)
            .background(C.Card)
            .border(1.dp, C.Line, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(d(10)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            tile.appIcon != null -> Image(tile.appIcon, contentDescription = null, modifier = Modifier.size(d(44)))
            tile.imageRes != null -> Image(painterResource(tile.imageRes), contentDescription = null, modifier = Modifier.size(d(54)))
            else -> Icon(tile.icon, contentDescription = null, tint = C.Orange, modifier = Modifier.size(d(42)))
        }
        Spacer(Modifier.height(d(10)))
        Text(
            tile.label.uppercase(),
            color = C.Label,
            fontSize = t(15),
            letterSpacing = t(1.6),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Eén regel onder de auto: een melding vóór je (ongeval, pech, obstakel). */
@Composable
private fun InfoLine(incident: NearIncident?, onIncident: () -> Unit) {
    if (incident == null) return
    val i = incident.incident
    val accent = if (i.kind.serious) C.Warn else C.Orange
    val shape = RoundedCornerShape(d(12))
    Row(
        Modifier
            .background(accent.copy(alpha = 0.08f), shape)
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .clickable(onClick = onIncident)
            .padding(horizontal = d(16), vertical = d(9)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            (i.kind.label + (i.road?.let { " $it" } ?: "") + " · over " + kmText(incident.km)).uppercase(),
            color = accent, fontSize = t(15), letterSpacing = t(1.2), lineHeight = t(20), fontWeight = FontWeight.SemiBold, maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
