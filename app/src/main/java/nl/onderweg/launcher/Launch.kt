package nl.onderweg.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

/** De vier knoppen in het paneel. Elke knop kun je met lang indrukken aan een andere app koppelen. */
enum class Slot(val key: String, val label: String) {
    YOUTUBE("youtube", "YouTube"),
    VERBRUIK("verbruik", "Verbruik"),
    AUTO("auto", "Auto"),
    APPS("apps", "Alle apps"),
}

object Pkg {
    const val WAZE = "com.waze"
    const val FIREFOX = "org.mozilla.firefox"
    const val FUELIO = "com.kajda.fuelio"
    const val GEMINI = "com.google.android.apps.bard"
}

object Launch {

    /** Opent een app. Met [adjacent] komt hij naast het paneel in gesplitst scherm (als de radio dat toestaat). */
    /** Zoekt een app op zijn naam (bijv. "Radio NL"), ongeacht spaties, punten of hoofdletters. */
    fun findByLabel(ctx: Context, vararg names: String): String? {
        val norm = { t: String -> t.lowercase().filter { it.isLetterOrDigit() } }
        val want = names.map(norm)
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(main, 0)
        return apps.firstOrNull { norm(it.loadLabel(pm).toString()) in want }?.activityInfo?.packageName
            ?: apps.firstOrNull { r -> val l = norm(r.loadLabel(pm).toString()); want.any { l.startsWith(it) } }?.activityInfo?.packageName
    }

    fun app(ctx: Context, pkg: String, adjacent: Boolean = false): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (adjacent) i.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        return try {
            ctx.startActivity(i); true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * YouTube-knop: opent gewoon Firefox, met het tabblad waar je gebleven was.
     * Alleen als Firefox er niet is, opent hij YouTube in een andere browser.
     */
    fun youtube(ctx: Context): Boolean {
        // Eerst het tweetal Waze + Firefox uit Split Screen, zodat Waze links blijft staan
        val sp = findSplitApp(ctx)
        if (sp != null && startSplitShortcut(ctx, sp, "Firefox")) return true
        if (app(ctx, Pkg.FIREFOX)) return true
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://m.youtube.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(i); true
        } catch (_: Exception) {
            false
        }
    }

    /** YouTube (Firefox) naast Onderweg, zonder Waze: Onderweg staat voor, dus "ernaast openen" zet Firefox naast het paneel. */
    fun youtubeNaastOnderweg(ctx: Context): Boolean {
        // Eerst een tweetal uit Split Screen met Onderweg en Firefox (zonder Waze), als je dat gemaakt hebt
        findSplitApp(ctx)?.let { if (startPair(ctx, it, "Onderweg", "Firefox")) return true }
        if (app(ctx, Pkg.FIREFOX, adjacent = true)) return true
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://m.youtube.com"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        return try { ctx.startActivity(i); true } catch (_: Exception) { false }
    }

    /** Microfoonknop: opent Gemini. Staat Gemini er niet op, dan de gewone spraakassistent. */
    /** Radio NL naast Waze: via het tweetal "Waze + Radio NL" uit Split Screen, anders naast Onderweg, anders heel scherm. */
    fun radio(ctx: Context): Boolean {
        val pkg = findByLabel(ctx, "Radio Nederland", "Radio NL", "RADIONL") ?: return false
        val sp = findSplitApp(ctx)
        if (sp != null && (startSplitShortcut(ctx, sp, "Radio NL") || startSplitShortcut(ctx, sp, "Radio Nederland"))) return true
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg)
        val svc = SplitService.instance
        if (svc != null && i != null) { svc.splitWith(i, ctx); return true }
        return app(ctx, pkg, adjacent = true)
    }

    fun assistant(ctx: Context, inSplit: Boolean = false): Boolean {
        // In gesplitst scherm: het tweetal "Waze + Gemini" uit Split Screen, zodat Waze links blijft
        if (inSplit) {
            val gem = ctx.packageManager.getLaunchIntentForPackage(Pkg.GEMINI)
            val svc = SplitService.instance
            if (svc != null && gem != null) {
                Diag.note(ctx, "Microfoon: Gemini naast Waze (eigen gesplitst scherm)")
                svc.splitWith(gem, ctx)
                return true
            }
            val sp = findSplitApp(ctx)
            if (sp != null && startSplitShortcut(ctx, sp, "Gemini")) return true
        }
        if (app(ctx, Pkg.GEMINI)) return true
        for (action in listOf(Intent.ACTION_VOICE_COMMAND, Intent.ACTION_ASSIST)) {
            try {
                ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: Exception) { }
        }
        return false
    }

    /** Zoekt de app "Split Screen" op de radio (op naam, zodat je niets hoeft in te stellen). */
    fun findSplitApp(ctx: Context): String? {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .firstOrNull { it.loadLabel(pm).toString().trim().equals("Split Screen", ignoreCase = true) }
            ?.activityInfo?.packageName
    }

    /**
     * Start de snelkoppeling "Waze + Onderweg" uit de Split Screen-app.
     * Dat mag omdat Onderweg het startscherm is (launcher-rechten voor snelkoppelingen).
     */
    fun startSplitShortcut(ctx: Context, splitPkg: String, word: String = "Onderweg"): Boolean {
        val la = ctx.getSystemService(android.content.pm.LauncherApps::class.java) ?: return false
        return try {
            if (!la.hasShortcutHostPermission()) { Diag.note(ctx, "Snelkoppeling: Onderweg is niet het startscherm"); return false }
            val q = android.content.pm.LauncherApps.ShortcutQuery()
                .setPackage(splitPkg)
                .setQueryFlags(
                    android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            val list = la.getShortcuts(q, android.os.Process.myUserHandle()) ?: return false
            fun lbl(s: android.content.pm.ShortcutInfo) = (s.shortLabel?.toString() ?: "") + " " + (s.longLabel?.toString() ?: "")
            // Voorkeur: een tweetal met Waze erin (Waze links), anders elk tweetal met het woord
            // Alleen snelkoppelingen die nog werken (uitgeschakelde, grijze, overslaan); nieuwste eerst
            val usable = list.filter { it.isEnabled }.sortedByDescending { it.lastChangedTimestamp }
            val pick = usable.firstOrNull { lbl(it).contains(word, true) && lbl(it).contains("Waze", true) }
                ?: usable.firstOrNull { lbl(it).contains(word, true) }
                ?: run { Diag.note(ctx, "Snelkoppeling: geen werkende met \"$word\""); return false }
            la.startShortcut(pick, null, null)
            Diag.note(ctx, "Snelkoppeling gestart: ${pick.shortLabel}")
            true
        } catch (e: Exception) {
            Diag.note(ctx, "Snelkoppeling mislukt: ${e.javaClass.simpleName} ${e.message?.take(120) ?: ""}")
            false
        }
    }

    /** Start een tweetal uit Split Screen waarvan de naam beide woorden bevat en geen Waze. */
    fun startPair(ctx: Context, splitPkg: String, a: String, b: String): Boolean {
        val la = ctx.getSystemService(android.content.pm.LauncherApps::class.java) ?: return false
        return try {
            if (!la.hasShortcutHostPermission()) return false
            val q = android.content.pm.LauncherApps.ShortcutQuery().setPackage(splitPkg).setQueryFlags(
                android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            fun lbl(s: android.content.pm.ShortcutInfo) = (s.shortLabel?.toString() ?: "") + " " + (s.longLabel?.toString() ?: "")
            val pick = la.getShortcuts(q, android.os.Process.myUserHandle())?.filter { it.isEnabled }
                ?.firstOrNull { val l = lbl(it); l.contains(a, true) && l.contains(b, true) && !l.contains("Waze", true) } ?: return false
            la.startShortcut(pick, null, null); Diag.note(ctx, "Tweetal gestart: ${pick.shortLabel}"); true
        } catch (e: Exception) { false }
    }

    /** Alle snelkoppelingen van een app, voor de diagnosepagina. */
    fun listShortcuts(ctx: Context, pkg: String): List<String> {
        val la = ctx.getSystemService(android.content.pm.LauncherApps::class.java) ?: return emptyList()
        return try {
            if (!la.hasShortcutHostPermission()) return listOf("(geen rechten: Onderweg is niet het startscherm)")
            val q = android.content.pm.LauncherApps.ShortcutQuery().setPackage(pkg).setQueryFlags(
                android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
            la.getShortcuts(q, android.os.Process.myUserHandle())?.map {
                "${it.shortLabel} · ${if (it.isEnabled) "werkt" else "UITGESCHAKELD"}${if (it.isPinned) " · vastgezet" else ""} (${it.id})"
            } ?: emptyList()
        } catch (e: Exception) {
            listOf("(fout: ${e.javaClass.simpleName})")
        }
    }

    /** Waze-knop: Waze + Onderweg naast elkaar, via de snelkoppeling van Split Screen; anders Waze ernaast. */
    /** Tik op het wolkje: de Buienradar-app, of anders buienradar.nl in Firefox. */
    fun rainRadar(ctx: Context): Boolean {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val hit = pm.queryIntentActivities(launcher, 0).firstOrNull {
            it.loadLabel(pm).toString().contains("Buienradar", true) || it.activityInfo.packageName.contains("buienradar", true)
        }
        if (hit != null && app(ctx, hit.activityInfo.packageName)) return true
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.buienradar.nl/")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            if (pm.getLaunchIntentForPackage(Pkg.FIREFOX) != null) web.setPackage(Pkg.FIREFOX)
            ctx.startActivity(web); true
        } catch (_: Exception) {
            try { ctx.startActivity(web.setPackage(null)); true } catch (_: Exception) { false }
        }
    }

    fun split(ctx: Context): Boolean {
        // 1. Onderweg's eigen gesplitst scherm (als het aan staat in Toegankelijkheid)
        SplitService.instance?.let { svc ->
            Diag.note(ctx, "Waze-knop: eigen gesplitst scherm")
            val me = Intent(ctx, PanelActivity::class.java)
            svc.splitWith(me, ctx)
            return true
        }
        // 2. De snelkoppeling uit de Split Screen-app
        val pkg = findSplitApp(ctx)
        if (pkg != null && startSplitShortcut(ctx, pkg)) return true
        // Geen werkende snelkoppeling: open de Split Screen-app zelf, dan kies je het tweetal daar
        if (pkg != null && app(ctx, pkg)) {
            toast(ctx, "Kies Waze + Onderweg in Split Screen")
            return true
        }
        return app(ctx, Pkg.WAZE, adjacent = true)
    }

    fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
}

data class AppInfo(val label: String, val pkg: String, val icon: ImageBitmap)

fun loadApps(ctx: Context): List<AppInfo> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .map {
            AppInfo(
                label = it.loadLabel(pm).toString(),
                pkg = it.activityInfo.packageName,
                icon = it.loadIcon(pm).toBitmap(96, 96).asImageBitmap(),
            )
        }
        .filter { it.pkg != ctx.packageName }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}

fun appIcon(ctx: Context, pkg: String): ImageBitmap? = try {
    ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
} catch (_: Exception) {
    null
}

/** Bewaart welke app aan welke knop hangt. */
class SlotPrefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("slots", Context.MODE_PRIVATE)

    fun get(s: Slot): Pair<String, String>? {
        val pkg = sp.getString(s.key, null) ?: return null
        return pkg to (sp.getString(s.key + "_label", null) ?: pkg)
    }

    fun set(s: Slot, pkg: String, label: String) =
        sp.edit().putString(s.key, pkg).putString(s.key + "_label", label).apply()

    fun clear(s: Slot) = sp.edit().remove(s.key).remove(s.key + "_label").apply()
}

/** Temperatuur via Open-Meteo (gratis, geen account nodig). */
suspend fun fetchTemperature(lat: Double, lon: Double): Int? = withContext(Dispatchers.IO) {
    try {
        val url = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m")
        val c = url.openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.inputStream.bufferedReader().use { r ->
            JSONObject(r.readText()).getJSONObject("current").getDouble("temperature_2m").roundToInt()
        }
    } catch (_: Exception) {
        null
    }
}
