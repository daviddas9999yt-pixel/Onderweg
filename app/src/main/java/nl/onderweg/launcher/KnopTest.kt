package nl.onderweg.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Proef: welk signaal komt er bij Android binnen als je aan de draaiknop in de auto draait?
 * Luistert alleen zolang de testpagina open is.
 */
object KnopTest {
    data class Regel(val tijd: String, val tekst: String, val knop: Boolean, val aantal: Int = 1, val bericht: String? = null)

    val regels = mutableStateListOf<Regel>()
    @Volatile var actief = false
        private set

    private val klok = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun start() { regels.clear(); nieuweRonde(); actief = true; SplitService.instance?.knoppenVolgen(true) }
    fun stop() { actief = false; SplitService.instance?.knoppenVolgen(false) }

    /** Zelfde signaal achter elkaar telt door op één regel. */
    fun meld(tekst: String, knop: Boolean) {
        if (!actief) return
        val nu = LocalTime.now().format(klok)
        val i = regels.indexOfFirst { it.tekst == tekst }
        if (i == 0) regels[0] = regels[0].copy(tijd = nu, aantal = regels[0].aantal + 1)
        else regels.add(0, Regel(nu, tekst, knop))
        while (regels.size > 60) regels.removeAt(regels.lastIndex)
    }

    fun toets(e: KeyEvent, via: String) {
        if (!actief || e.action != KeyEvent.ACTION_DOWN) return
        meld("TOETS ${KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_")} (${e.keyCode}, scan ${e.scanCode}) via $via", true)
    }

    fun beweging(e: MotionEvent) {
        if (!actief || e.action != MotionEvent.ACTION_SCROLL) return
        val draai = e.getAxisValue(MotionEvent.AXIS_SCROLL)
        val v = if (draai != 0f) draai else e.getAxisValue(MotionEvent.AXIS_VSCROLL)
        val bron = if (e.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) "draaiknop" else "scroll"
        meld("DRAAI $bron ${if (v > 0) "+" else if (v < 0) "-" else "0"}", true)
    }

    // ---- Interne berichten van de radio ----
    val fase = mutableStateOf("")
    val klaar = mutableStateOf(false)
    val gevonden = mutableStateOf("")
    private val inRust = HashSet<String>()
    private val varianten = HashMap<String, MutableSet<String>>()

    fun nieuweRonde() { inRust.clear(); varianten.clear(); klaar.value = false; gevonden.value = ""; fase.value = "Berichten van de radio zoeken…" }

    /** Een bericht dat ook in rust komt, of steeds iets anders zegt (zoals de snelheid), blijft op één grijze regel. */
    fun bericht(i: Intent) {
        if (!actief) return
        val naam = i.action ?: return
        val inhoud = try {
            @Suppress("DEPRECATION")
            i.extras?.let { b -> b.keySet().sorted().joinToString(", ") { k -> "$k=${toon(b.get(k))}" } } ?: ""
        } catch (_: Exception) { "(onleesbaar)" }.take(160)
        if (!klaar.value) inRust.add(naam)
        val soorten = varianten.getOrPut(naam) { HashSet() }
        if (soorten.size < 20) soorten.add(inhoud)
        val ruis = naam in inRust || soorten.size > 12
        val kop = "BERICHT $naam"
        val tekst = if (inhoud.isEmpty()) kop else "$kop  $inhoud"
        val nu = LocalTime.now().format(klok)
        if (ruis) {
            // wat er al van stond samenvoegen tot één regel, op zijn plek
            val eerste = regels.indexOfFirst { it.bericht == naam }
            val som = regels.filter { it.bericht == naam }.sumOf { it.aantal } + 1
            val regel = Regel(nu, tekst, false, som, naam)
            if (eerste < 0) regels.add(regel)
            else {
                regels[eerste] = regel
                for (n in regels.lastIndex downTo eerste + 1) if (regels[n].bericht == naam) regels.removeAt(n)
            }
        } else {
            val oud = regels.indexOfFirst { it.tekst == tekst }
            val som = if (oud >= 0) regels.removeAt(oud).aantal + 1 else 1
            regels.add(0, Regel(nu, tekst, true, som, naam))
        }
        while (regels.size > 60) regels.removeAt(regels.lastIndex)
    }

    private fun toon(v: Any?): String = when (v) {
        is ByteArray -> v.take(24).joinToString(" ") { "%02X".format(it) }
        is IntArray -> v.take(24).joinToString(" ")
        else -> v.toString()
    }

    /** Apps van de radio zelf, de CAN-app eerst. */
    fun zoekNamen(ctx: Context): Set<String> {
        val namen = LinkedHashSet<String>()
        val verslag = StringBuilder()
        val niet = listOf("com.android.", "com.google.", "com.mediatek.", "android", "com.waze", "org.mozilla.", ctx.packageName)
        val merk = listOf("hcn", "mcu", "canbus", "junsun", "syu", "fyt", "microntek")
        val auto = listOf("hcn", "can", "mcu", "junsun", "syu", "fyt", "microntek", "car", "radio")
        val apps = ctx.packageManager.getInstalledApplications(0)
            .filter { a -> a.packageName == CAN_PKG || merk.any { a.packageName.contains(it) } || (niet.none { a.packageName.startsWith(it) } &&
                ((a.flags and ApplicationInfo.FLAG_SYSTEM) != 0 || auto.any { a.packageName.contains(it) })) }
            .sortedBy { a -> if (a.packageName == CAN_PKG) 0 else if (auto.any { a.packageName.contains(it) }) 1 else 2 }
        val stop = System.currentTimeMillis() + 25_000
        for (a in apps) {
            if (System.currentTimeMillis() > stop || namen.size >= 3000) { verslag.append("(gestopt, genoeg gezocht)\n"); break }
            val uit = try { BerichtZoeker.inApk(File(a.sourceDir), a.packageName.contains("can")) } catch (_: Throwable) { null }
            if (uit == null || uit.isNotEmpty()) verslag.append("${a.packageName}: ${uit?.size ?: "niet leesbaar"}\n")
            uit?.let { namen.addAll(it) }
        }
        if (apps.none { it.packageName == CAN_PKG }) verslag.append("CAN-app niet gevonden\n")
        gevonden.value = "${namen.size} namen gevonden\n$verslag"
        return namen.take(3000).toSet()
    }

    /** Toetsen die op de testpagina niets mogen bedienen (anders springt de keuze rond of ga je per ongeluk terug). */
    fun slikIn(code: Int) = actief && code in setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_TAB,
        KeyEvent.KEYCODE_NAVIGATE_NEXT, KeyEvent.KEYCODE_NAVIGATE_PREVIOUS,
    )
}

@Composable
fun KnopTestScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val dienst = remember { SplitService.enabled(ctx) }

    DisposableEffect(Unit) {
        KnopTest.start()
        // Sommige radio's geven knoppen door als een veranderde instelling
        var oud = readAll(ctx)
        val kijker = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                val nu = readAll(ctx)
                for ((k, v) in nu) if (oud[k] != v) KnopTest.meld("instelling $k: ${oud[k] ?: "leeg"} → $v", false)
                oud = nu
            }
        }
        for (u in listOf(Settings.System.CONTENT_URI, Settings.Global.CONTENT_URI, Settings.Secure.CONTENT_URI))
            ctx.contentResolver.registerContentObserver(u, true, kijker)
        val volume = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                KnopTest.meld("volume: ${i.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1)} → " +
                    "${i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)} (kanaal ${i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)})", false)
            }
        }
        ContextCompat.registerReceiver(ctx, volume, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_EXPORTED)
        onDispose {
            KnopTest.stop()
            ctx.contentResolver.unregisterContentObserver(kijker)
            ctx.unregisterReceiver(volume)
        }
    }

    // Berichten: namen zoeken, meeluisteren, eerst even rust meten
    DisposableEffect(Unit) {
        val oor = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { if (!isInitialStickyBroadcast) KnopTest.bericht(i) }
        }
        val werk = CoroutineScope(Dispatchers.Main + SupervisorJob())
        var luistert = false
        werk.launch {
            val namen = withContext(Dispatchers.IO) { KnopTest.zoekNamen(ctx) }
            for (deel in namen.chunked(400)) {
                val f = IntentFilter().apply { deel.forEach { addAction(it) } }
                try { ContextCompat.registerReceiver(ctx, oor, f, ContextCompat.RECEIVER_EXPORTED); luistert = true } catch (_: Exception) {}
            }
            for (s in 6 downTo 1) { KnopTest.fase.value = "Nog niets aanraken… $s"; delay(1000) }
            KnopTest.klaar.value = true
            KnopTest.fase.value = "Nu mag je draaien"
        }
        onDispose { werk.cancel(); if (luistert) ctx.unregisterReceiver(oor) }
    }

    val vorm = RoundedCornerShape(d(14))
    val regels = KnopTest.regels
    val knopGezien = regels.any { it.knop }
    Column(
        Modifier.fillMaxSize().background(C.Bg).verticalScroll(rememberScrollState()).padding(d(24)),
        verticalArrangement = Arrangement.spacedBy(d(14)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(d(16)))
            Text("Draaiknop testen", color = C.Text, fontSize = t(26), fontWeight = FontWeight.Medium)
        }
        Text(
            "Doe dit als de auto stilstaat. Wacht tot er \"Nu mag je draaien\" staat. Draai dan naar rechts, draai naar links, druk op de knop en duw hem naar rechts. Wacht steeds even.",
            color = C.Muted, fontSize = t(17), lineHeight = t(24),
        )
        Text(KnopTest.fase.value, color = if (KnopTest.klaar.value) C.Orange else C.Muted, fontSize = t(20), fontWeight = FontWeight.Medium)
        if (!dienst) Text(
            "Tip: zet \"Onderweg gesplitst scherm\" aan, dan ziet de test meer. Tik hier.",
            color = C.Orange, fontSize = t(16), lineHeight = t(22),
            modifier = Modifier.fillMaxWidth().background(C.Card, vorm).border(1.dp, C.Line, vorm)
                .clickable { SplitService.openSettings(ctx) }.padding(d(16)),
        )
        Text(
            when {
                knopGezien -> "Er komt een signaal binnen"
                regels.isNotEmpty() -> "Er verandert iets, maar geen knopsignaal"
                else -> "Nog geen signaal"
            },
            color = if (knopGezien) C.Orange else C.Text, fontSize = t(24), fontWeight = FontWeight.Medium,
        )
        regels.forEach {
            Text(
                "${it.tijd}  ${it.tekst}${if (it.aantal > 1) "  ×${it.aantal}" else ""}",
                color = if (it.knop) C.Text else C.Muted, fontSize = t(17), lineHeight = t(23), fontFamily = FontFamily.Monospace,
            )
        }
        Text(KnopTest.gevonden.value, color = C.Label, fontSize = t(13), lineHeight = t(18), fontFamily = FontFamily.Monospace)
    }
}
