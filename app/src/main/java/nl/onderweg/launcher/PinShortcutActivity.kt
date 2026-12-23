package nl.onderweg.launcher

import android.app.Activity
import android.content.pm.LauncherApps
import android.os.Bundle

/**
 * Als een app (zoals Split Screen) vraagt om een snelkoppeling op het startscherm te zetten,
 * komt dat verzoek hier binnen. We accepteren het meteen; daarna kan de thuisknop hem starten.
 */
class PinShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val la = getSystemService(LauncherApps::class.java)
            val req = la?.getPinItemRequest(intent)
            if (req != null && req.isValid) {
                req.accept()
                val label = req.shortcutInfo?.shortLabel ?: "Snelkoppeling"
                Launch.toast(this, "$label toegevoegd aan Onderweg")
            }
        } catch (_: Exception) {
        }
        finish()
    }
}
