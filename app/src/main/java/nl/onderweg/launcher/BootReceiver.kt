package nl.onderweg.launcher

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings

/**
 * Bij het opstarten van de radio duwt Junsun eerst zijn eigen scherm naar voren.
 * Deze ontvanger hoort dat de radio aangaat en haalt Onderweg daarna zelf terug (na 6 en 15 seconden).
 * Werkt alleen als Onderweg "Weergeven vóór andere apps" mag (anders blokkeert Android het starten op de achtergrond).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TERUG -> bringToFront(ctx)
            else -> schedule(ctx)
        }
    }

    companion object {
        const val ACTION_TERUG = "nl.onderweg.launcher.TERUG_NAAR_VOREN"

        fun allowed(ctx: Context) = Settings.canDrawOverlays(ctx)

        private fun schedule(ctx: Context) {
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return
            for ((i, delay) in listOf(6_000L, 15_000L).withIndex()) {
                val pi = PendingIntent.getBroadcast(
                    ctx, 700 + i,
                    Intent(ctx, BootReceiver::class.java).setAction(ACTION_TERUG),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + delay, pi)
            }
        }

        private fun bringToFront(ctx: Context) {
            try {
                ctx.startActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .setPackage(ctx.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
                )
            } catch (_: Exception) {
            }
        }
    }
}
