package nl.onderweg.launcher

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime

/** Vangt een crash op en bewaart de foutmelding, zodat de app die de volgende keer kan laten zien. */
object CrashLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "crash.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(app, previous))
    }

    private class Handler(val ctx: Context, val previous: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                file(ctx).writeText("Versie ${Updater.currentVersion(ctx)} · ${LocalDateTime.now()} · thread ${t.name}\n\n$sw")
            } catch (_: Exception) {
            }
            previous?.uncaughtException(t, e)
        }
    }

    fun read(ctx: Context): String? = file(ctx).takeIf { it.exists() }?.readText()?.take(6000)
    fun clear(ctx: Context) { file(ctx).delete() }
}

/** Na een crash: de foutmelding, om te fotograferen. Gewone tekstmaten, want de schaal is dan nog niet ingesteld. */
@Composable
fun CrashScreen(text: String, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(C.Bg).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Onderweg is de vorige keer gecrasht", color = C.Text, fontSize = 24.sp, fontWeight = FontWeight.Light)
        Text("Maak een foto van deze tekst en stuur hem naar Claude. Daarna: tik op Verder.", color = C.Muted, fontSize = 15.sp)
        Text(
            "Verder",
            color = C.Orange, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.border(1.dp, C.Orange, RoundedCornerShape(10.dp)).clickable(onClick = onClose).padding(horizontal = 18.dp, vertical = 10.dp),
        )
        Text(text, color = C.Label, fontSize = 12.sp, lineHeight = 16.sp, fontFamily = FontFamily.Monospace)
    }
}
