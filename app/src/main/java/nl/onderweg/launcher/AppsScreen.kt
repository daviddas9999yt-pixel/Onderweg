package nl.onderweg.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Favoriete apps bovenaan in Alle apps. Standaard: de instellingen-apps en de Play Store. */
object Favorites {
    private fun sp(ctx: android.content.Context) = ctx.getSharedPreferences("onderweg", android.content.Context.MODE_PRIVATE)
    fun get(ctx: android.content.Context, apps: List<AppInfo>): List<String> {
        val saved = sp(ctx).getString("favorieten", null)
        if (saved != null) return saved.split(',').filter { it.isNotBlank() }
        val settings = apps.filter { a -> listOf("instellingen", "settings").any { a.label.contains(it, true) } }.map { it.pkg }
        return settings + listOf("com.android.vending").filter { p -> apps.any { it.pkg == p } }
    }
    fun set(ctx: android.content.Context, pkgs: List<String>) = sp(ctx).edit().putString("favorieten", pkgs.joinToString(",")).apply()
}

/**
 * Lijst met alle apps. Met [pickFor] gevuld kies je een app voor een knop;
 * anders open je gewoon een app.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppsScreen(
    pickFor: Slot?,
    onBack: () -> Unit,
    onPick: (AppInfo) -> Unit,
    onReset: () -> Unit,
) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    LaunchedEffect(Unit) { apps = withContext(Dispatchers.Default) { loadApps(ctx) } }
    var favs by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(apps) { if (apps.isNotEmpty()) favs = Favorites.get(ctx, apps) }
    val favApps = if (pickFor != null) emptyList() else favs.mapNotNull { f -> apps.firstOrNull { it.pkg == f } }
    fun toggle(app: AppInfo) {
        favs = if (app.pkg in favs) favs - app.pkg else favs + app.pkg
        Favorites.set(ctx, favs)
        Launch.toast(ctx, if (app.pkg in favs) "${app.label} bij favorieten gezet" else "${app.label} uit favorieten gehaald")
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .padding(d(24))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(d(16)))
            Text(
                if (pickFor == null) "Apps" else "App voor ${pickFor.label}",
                color = C.Text,
                fontSize = t(26),
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (pickFor != null) {
                val shape = RoundedCornerShape(d(12))
                Text(
                    "STANDAARD",
                    color = C.Orange,
                    fontSize = t(13),
                    letterSpacing = t(2),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(shape)
                        .border(1.dp, C.Line, shape)
                        .clickable(onClick = onReset)
                        .padding(horizontal = d(16), vertical = d(12)),
                )
            }
        }
        Spacer(Modifier.height(d(18)))

        @Composable fun AppTile(app: AppInfo) {
                val shape = RoundedCornerShape(d(14))
                Column(
                    Modifier
                        .clip(shape)
                        .background(C.Card)
                        .border(1.dp, C.Line, shape)
                        .combinedClickable(onClick = { onPick(app) }, onLongClick = { if (pickFor == null) toggle(app) })
                        .padding(vertical = d(14), horizontal = d(8)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(app.icon, contentDescription = null, modifier = Modifier.size(d(52)))
                    Spacer(Modifier.height(d(10)))
                    Text(
                        app.label,
                        color = C.Text,
                        fontSize = t(14),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(d(112)),
            verticalArrangement = Arrangement.spacedBy(d(12)),
            horizontalArrangement = Arrangement.spacedBy(d(12)),
        ) {
            if (favApps.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("FAVORIETEN") }
                items(favApps, key = { "fav_" + it.pkg }) { app -> AppTile(app) }
                item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("ALLE APPS · HOUD EEN APP INGEDRUKT VOOR FAVORIET") }
            }
            items(apps, key = { it.pkg }) { app -> AppTile(app) }
        }
    }
}


@Composable
private fun SectionLabel(text: String) {
    Text(text, color = C.Orange, fontSize = t(12), letterSpacing = t(2.4), fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = d(4), bottom = d(2)))
}
