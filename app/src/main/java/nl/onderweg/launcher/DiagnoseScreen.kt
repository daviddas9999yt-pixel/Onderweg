package nl.onderweg.launcher

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val KEYWORDS = listOf("can", "car", "mcu", "simple", "xp", "vehicle", "door", "bus", "hiworld", "raise", "junsun", "fyt", "hcn")
internal const val CAN_PKG = "com.hcn.autocan"
private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")

/**
 * Verborgen diagnosepagina (lang drukken op de klok).
 * Bovenaan: live meter die laat zien welke instellingen veranderen.
 * Daaronder: overzicht van auto-apps en auto-instellingen.
 */
@Composable
fun DiagnoseScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf("Bezig met zoeken…") }
    val changes = remember { mutableStateListOf<String>() }
    var exportMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { report = withContext(Dispatchers.Default) { buildReport(ctx) } }

    // Live meter: kijk welke instellingen veranderen
    DisposableEffect(Unit) {
        val snapshot = HashMap<String, String?>()
        snapshot.putAll(readAll(ctx))
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                val now = readAll(ctx)
                val time = LocalTime.now().format(clock)
                for ((k, v) in now) {
                    val old = snapshot[k]
                    if (!snapshot.containsKey(k) || old != v) {
                        changes.add(0, "$time  $k:  ${old ?: "∅"} → $v")
                    }
                }
                snapshot.clear(); snapshot.putAll(now)
                while (changes.size > 200) changes.removeAt(changes.lastIndex)
            }
        }
        val cr = ctx.contentResolver
        cr.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        cr.registerContentObserver(Settings.Global.CONTENT_URI, true, observer)
        cr.registerContentObserver(Settings.Secure.CONTENT_URI, true, observer)
        onDispose { cr.unregisterContentObserver(observer) }
    }

    Column(
        Modifier.fillMaxSize().background(C.Bg).padding(d(24)).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(d(14)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(d(16)))
            Text("Diagnose", color = C.Text, fontSize = t(26), fontWeight = FontWeight.Medium)
        }

        // Live meter
        val shape = RoundedCornerShape(d(14))
        Column(
            Modifier.fillMaxWidth().background(C.Card, shape).border(1.dp, C.Line, shape).padding(d(16)),
            verticalArrangement = Arrangement.spacedBy(d(8)),
        ) {
            Text("LIVE", color = C.Orange, fontSize = t(12), letterSpacing = t(2.6), fontWeight = FontWeight.SemiBold)
            Text(
                "Laat deze pagina open en doe één ding tegelijk: deur open en dicht, lichten aan, airco warmer. " +
                    "Alles wat verandert, verschijnt hier.",
                color = C.Muted, fontSize = t(14), lineHeight = t(20),
            )
            if (changes.isEmpty()) {
                Text("Nog niets veranderd…", color = C.Label, fontSize = t(14), fontFamily = FontFamily.Monospace)
            } else {
                changes.take(40).forEach {
                    Text(it, color = C.Text, fontSize = t(14), lineHeight = t(19), fontFamily = FontFamily.Monospace)
                }
            }
        }

        // Export van de CAN-app
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Bewaar CAN-app in Downloads",
                color = C.Orange, fontSize = t(16), fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .border(1.dp, C.Orange, RoundedCornerShape(d(10)))
                    .clickable { scope.launch { exportMsg = withContext(Dispatchers.IO) { exportApk(ctx, CAN_PKG) } } }
                    .padding(horizontal = d(16), vertical = d(10)),
            )
            Spacer(Modifier.width(d(14)))
            exportMsg?.let { Text(it, color = C.Label, fontSize = t(14)) }
        }

        Text(report, color = C.Label, fontSize = t(13), lineHeight = t(18), fontFamily = FontFamily.Monospace)
    }
}

private fun matches(s: String) = KEYWORDS.any { s.lowercase().contains(it) }

internal fun readAll(ctx: Context): Map<String, String?> {
    val out = HashMap<String, String?>()
    for ((prefix, uri) in listOf("" to Settings.System.CONTENT_URI, "global/" to Settings.Global.CONTENT_URI, "secure/" to Settings.Secure.CONTENT_URI)) {
        try {
            ctx.contentResolver.query(uri, arrayOf("name", "value"), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    out[prefix + name] = c.getString(1)
                }
            }
        } catch (_: Exception) { }
    }
    return out
}

/** Kopieert de APK van een app naar Downloads/Onderweg, zodat hij bekeken kan worden. */
private fun exportApk(ctx: Context, pkg: String): String {
    return try {
        val info = ctx.packageManager.getApplicationInfo(pkg, 0)
        val files = listOf(info.sourceDir) + (info.splitSourceDirs?.toList() ?: emptyList())
        var count = 0
        files.forEachIndexed { i, path ->
            val src = File(path)
            val name = if (i == 0) "$pkg.apk" else "$pkg-${src.name}"
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Onderweg")
                }
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return "Opslaan mislukt"
                ctx.contentResolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Onderweg").apply { mkdirs() }
                src.copyTo(File(dir, name), overwrite = true)
            }
            count++
        }
        "Opgeslagen in Downloads/Onderweg ($count bestand${if (count == 1) "" else "en"})"
    } catch (e: PackageManager.NameNotFoundException) {
        "CAN-app niet gevonden"
    } catch (e: Exception) {
        "Mislukt: ${e.javaClass.simpleName}"
    }
}

@Suppress("DEPRECATION")
private fun buildReport(ctx: Context): String {
    val sb = StringBuilder()
    val pm = ctx.packageManager

    sb.append("== Laatste knopdrukken ==\n")
    sb.append(Diag.read(ctx).ifBlank { "(nog niets)\n" })
    sb.append("Eigen gesplitst scherm: ").append(if (SplitService.enabled(ctx)) "AAN" else "uit").append("\n\n")
    sb.append("== Snelkoppelingen van Split Screen ==\n")
    val split = Launch.findSplitApp(ctx)
    if (split == null) sb.append("Split Screen niet gevonden\n")
    else {
        sb.append("app: ").append(split).append("\n")
        Launch.listShortcuts(ctx, split).forEach { sb.append("   ").append(it).append("\n") }
    }

    sb.append("\n== CAN-app ==\n")
    try {
        val p = pm.getPackageInfo(CAN_PKG, PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_ACTIVITIES or PackageManager.GET_PERMISSIONS)
        sb.append("versie: ").append(p.versionName).append("\n")
        sb.append("bestand: ").append(p.applicationInfo?.sourceDir).append("\n")
        p.activities?.forEach { sb.append("   scherm: ").append(it.name).append(if (it.exported) " (open)" else "").append("\n") }
        p.services?.forEach { sb.append("   dienst: ").append(it.name).append(if (it.exported) " (open)" else "").append(it.permission?.let { pm -> " [$pm]" } ?: "").append("\n") }
        p.receivers?.forEach { sb.append("   ontvanger: ").append(it.name).append(if (it.exported) " (open)" else "").append("\n") }
        p.providers?.forEach { sb.append("   provider: ").append(it.authority).append(if (it.exported) " (open)" else "").append("\n") }
        p.permissions?.forEach { sb.append("   eigen recht: ").append(it.name).append("\n") }
    } catch (e: Exception) {
        sb.append("niet gevonden\n")
    }

    sb.append("\n== Alle instellingen met auto-woorden ==\n")
    readAll(ctx).toSortedMap().forEach { (k, v) ->
        if (matches(k) || listOf("ill", "light", "temp", "lamp", "door", "air").any { k.lowercase().contains(it) }) {
            sb.append(k).append(" = ").append(v).append("\n")
        }
    }
    return sb.toString()
}
