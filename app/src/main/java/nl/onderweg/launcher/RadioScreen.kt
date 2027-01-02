package nl.onderweg.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Radio: Nederlandse zenders, rechtstreeks. Tik = luisteren, ingedrukt houden = favoriet. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RadioScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var zenders by remember { mutableStateOf<List<Zender>>(emptyList()) }
    var favs by remember { mutableStateOf(RadioZenders.favorieten(ctx)) }
    var laden by remember { mutableStateOf(true) }
    var zoek by remember { mutableStateOf("") }

    fun haal() {
        scope.launch { laden = true; RadioZenders.haalOp(ctx)?.let { zenders = it }; laden = false }
    }
    LaunchedEffect(Unit) {
        Radio.verbind(ctx)
        zenders = RadioZenders.bewaard(ctx)
        if (zenders.isEmpty() || RadioZenders.verouderd(ctx)) haal() else laden = false
    }

    fun speel(z: Zender) { Radio.speel(ctx, z); scope.launch { RadioZenders.meldKeuze(z) } }
    fun wissel(z: Zender) {
        val was = favs.any { it.id == z.id }
        favs = if (was) favs.filter { it.id != z.id } else favs + z
        RadioZenders.bewaarFavorieten(ctx, favs)
        Launch.toast(ctx, if (was) "${z.naam} uit favorieten gehaald" else "${z.naam} bij favorieten gezet")
    }

    Column(Modifier.fillMaxSize().background(C.Bg).padding(d(24))) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(d(16)))
            Text("Radio", color = C.Text, fontSize = t(28), fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
            val vorm = RoundedCornerShape(d(12))
            BasicTextField(
                value = zoek, onValueChange = { zoek = it }, singleLine = true,
                textStyle = TextStyle(color = C.Text, fontSize = t(17)),
                cursorBrush = SolidColor(C.Orange),
                modifier = Modifier.width(d(230)),
                decorationBox = { veld ->
                    Box(Modifier.background(C.Card, vorm).border(1.dp, C.Line, vorm).padding(horizontal = d(16), vertical = d(14))) {
                        if (zoek.isEmpty()) Text("Zoek een zender", color = C.Muted, fontSize = t(17))
                        veld()
                    }
                },
            )
        }

        Radio.zender?.let { z ->
            Spacer(Modifier.height(d(16)))
            val vorm = RoundedCornerShape(d(16))
            Row(
                Modifier.fillMaxWidth().clip(vorm).background(C.Card).border(1.dp, if (Radio.aan) C.Orange.copy(alpha = 0.6f) else C.Line, vorm)
                    .clickable { if (Radio.aan) Radio.stop() else speel(z) }
                    .padding(horizontal = d(20), vertical = d(16)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d(4))) {
                    Text(z.naam, color = C.Text, fontSize = t(24), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            Radio.aan && Radio.fout -> "Geen verbinding, probeert opnieuw…"
                            Radio.fout -> "Deze zender is nu niet te ontvangen"
                            Radio.aan && !Radio.hoorbaar -> "Verbinden…"
                            Radio.aan -> Radio.nummer ?: "Live"
                            else -> "Tik om te luisteren"
                        },
                        color = C.Muted, fontSize = t(16), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(d(16)))
                Box(Modifier.size(d(64)).background(C.Orange, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(if (Radio.aan) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                        contentDescription = if (Radio.aan) "Stop" else "Luister", tint = C.Bg, modifier = Modifier.size(d(36)))
                }
            }
        }
        Spacer(Modifier.height(d(16)))

        @Composable fun Tegel(z: Zender) {
            val vorm = RoundedCornerShape(d(14))
            val dit = Radio.zender?.id == z.id && Radio.aan
            Row(
                Modifier.clip(vorm).background(C.Card).border(1.dp, if (dit) C.Orange else C.Line, vorm)
                    .combinedClickable(onClick = { speel(z) }, onLongClick = { wissel(z) })
                    .fillMaxWidth().heightIn(min = d(72)).padding(horizontal = d(14), vertical = d(10)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(z.naam, color = if (dit) C.Orange else C.Text, fontSize = t(18), lineHeight = t(22), maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (favs.any { it.id == z.id }) Icon(Icons.Outlined.Star, contentDescription = "Favoriet", tint = C.Orange, modifier = Modifier.size(d(18)))
            }
        }
        fun LazyGridScope.groep(kop: String, lijst: List<Zender>) {
            if (lijst.isEmpty()) return
            item(key = "kop_$kop", span = { GridItemSpan(maxLineSpan) }) {
                Text(kop, color = C.Orange, fontSize = t(12), letterSpacing = t(2.4), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = d(6)))
            }
            items(lijst, key = { kop + it.id }) { Tegel(it) }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(d(180)),
            verticalArrangement = Arrangement.spacedBy(d(12)),
            horizontalArrangement = Arrangement.spacedBy(d(12)),
        ) {
            val q = zoek.trim()
            if (q.isNotEmpty()) {
                val gevonden = zenders.filter { it.naam.contains(q, true) }
                groep(if (gevonden.isEmpty()) "" else "GEVONDEN", gevonden)
            } else {
                groep("FAVORIETEN", favs)
                groep("PUBLIEK · MINDER RECLAME", zenders.filter { it.publiek })
                groep("ALLE ZENDERS · HOUD INGEDRUKT VOOR FAVORIET", zenders.filter { !it.publiek })
            }
            if (zenders.isEmpty()) item(key = "leeg", span = { GridItemSpan(maxLineSpan) }) {
                Text(if (laden) "Zenders ophalen…" else "De zenderlijst kon niet worden opgehaald. Tik om het opnieuw te proberen.",
                    color = C.Muted, fontSize = t(17), lineHeight = t(23),
                    modifier = Modifier.clickable(enabled = !laden) { haal() }.padding(vertical = d(20)))
            }
        }
    }
}
