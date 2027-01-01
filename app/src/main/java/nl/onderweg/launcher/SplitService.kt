package nl.onderweg.launcher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Onderweg's eigen gesplitst scherm, zonder de Split Screen-app.
 * Werkwijze: Waze openen, het scherm splitsen (Waze komt links), dan de tweede app ernaast openen.
 * Leest niets van het scherm; gebruikt alleen de knop "scherm splitsen" van Android.
 */
class SplitService : AccessibilityService() {

    override fun onServiceConnected() { instance = this; if (KnopTest.actief) knoppenVolgen(true) }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** Alleen tijdens de draaiknop-test: toetsen meelezen, ook als een andere app vooraan staat. */
    fun knoppenVolgen(aan: Boolean) {
        try {
            val info = serviceInfo ?: return
            val vlag = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            info.flags = if (aan) info.flags or vlag else info.flags and vlag.inv()
            serviceInfo = info
        } catch (_: Exception) {}
    }

    override fun onKeyEvent(event: android.view.KeyEvent): Boolean {
        KnopTest.toets(event, "systeem")
        return false // altijd gewoon doorgeven
    }

    /** Waze links, [second] rechts. */
    fun splitWith(second: Intent, ctx: Context) {
        val h = Handler(Looper.getMainLooper())
        val waze = packageManager.getLaunchIntentForPackage(Pkg.WAZE)
        if (waze == null) { Diag.note(ctx, "Gesplitst: Waze niet gevonden"); return }
        try {
            startActivity(waze.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { Diag.note(ctx, "Gesplitst: Waze starten mislukt: ${e.javaClass.simpleName}"); return }
        // Splitsen: een paar keer proberen, want Waze moet eerst echt vooraan staan
        fun trySplit(attempt: Int) {
            val ok = performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            Diag.note(ctx, "Gesplitst: poging $attempt ${if (ok) "gelukt" else "geweigerd"}")
            when {
                ok -> h.postDelayed({
                    try {
                        startActivity(Intent(second).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT))
                        Diag.note(ctx, "Gesplitst: ${second.`package` ?: second.component?.packageName} ernaast gestart")
                    } catch (e: Exception) {
                        Diag.note(ctx, "Gesplitst: tweede app starten mislukt: ${e.javaClass.simpleName}")
                    }
                }, 1000)
                attempt < 3 -> h.postDelayed({ trySplit(attempt + 1) }, 900)
                else -> {
                    // De radio staat splitsen via Android niet toe: dan via de Split Screen-app
                    Diag.note(ctx, "Gesplitst: radio weigert, nu via Split Screen-app")
                    val word = if (second.`package` == Pkg.GEMINI) "Gemini" else "Onderweg"
                    val sp = Launch.findSplitApp(ctx)
                    if (sp == null || !Launch.startSplitShortcut(ctx, sp, word)) Launch.toast(ctx, "Splitsen lukt niet op deze radio")
                }
            }
        }
        h.postDelayed({ trySplit(1) }, 1500)
    }

    companion object {
        @Volatile var instance: SplitService? = null

        /** Staat de dienst aan in Toegankelijkheid? */
        fun enabled(ctx: Context): Boolean {
            val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return list.contains(ctx.packageName + "/", ignoreCase = true) && list.contains("SplitService", ignoreCase = true)
        }

        fun openSettings(ctx: Context) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {}
        }
    }
}

/** Korte logregels voor de diagnosepagina: wat gebeurde er bij de laatste knopdruk. */
object Diag {
    fun note(ctx: Context, line: String) {
        val sp = ctx.getSharedPreferences("diag", Context.MODE_PRIVATE)
        val t = java.time.LocalTime.now().withNano(0)
        val old = sp.getString("log", "") ?: ""
        sp.edit().putString("log", ("$t  $line\n$old").take(3000)).apply()
    }
    fun read(ctx: Context): String = ctx.getSharedPreferences("diag", Context.MODE_PRIVATE).getString("log", "") ?: ""
}
