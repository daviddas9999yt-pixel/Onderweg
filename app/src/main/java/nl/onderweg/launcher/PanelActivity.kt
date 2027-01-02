package nl.onderweg.launcher

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

class PanelActivity : ComponentActivity() {

    companion object {
        const val EXTRA_START_WAZE = "start_waze"
    }

    private lateinit var trip: TripTracker
    private val fullScreen = androidx.compose.runtime.mutableStateOf(true)
    private val shown = androidx.compose.runtime.mutableStateOf(true)
    /** Telt hoe vaak de home-knop is ingedrukt terwijl Onderweg al open was. */
    private val homePress = androidx.compose.runtime.mutableIntStateOf(0)

    override fun onStart() { super.onStart(); shown.value = true }
    override fun onStop() { shown.value = false; super.onStop() }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        fullScreen.value = !isInMultiWindowMode
    }

    override fun onResume() {
        super.onResume()
        fullScreen.value = !isInMultiWindowMode
    }

    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        trip.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        trip = TripTracker(this)
        if (trip.hasPermission()) trip.start()
        else askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))

        fullScreen.value = !isInMultiWindowMode
        val crash = androidx.compose.runtime.mutableStateOf(CrashLog.read(this))
        setContent {
            val c = crash.value
            if (c != null) {
                CrashScreen(c, onClose = { CrashLog.clear(this); crash.value = null })
            } else {
                OnderwegApp(trip, fullScreen.value, shown.value, homePress.intValue)
            }
        }
        maybeStartWaze(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Home-knop terwijl je al in Onderweg zit (bijv. in Alle apps): terug naar het startscherm
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) homePress.intValue++
        maybeStartWaze(intent)
    }

    /** Zet Waze naast het paneel in gesplitst scherm (alleen als dat nog niet zo is). */
    private fun maybeStartWaze(i: Intent?) {
        if (i?.getBooleanExtra(EXTRA_START_WAZE, false) != true) return
        i.removeExtra(EXTRA_START_WAZE)
        window.decorView.postDelayed({
            if (!isInMultiWindowMode) {
                if (!Launch.app(this, Pkg.WAZE, adjacent = true)) Launch.toast(this, "Waze niet gevonden")
            }
        }, 700)
    }

    // Draaiknop-test: alles wat bij dit scherm binnenkomt laten zien
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        KnopTest.toets(event, "scherm")
        return if (KnopTest.slikIn(event.keyCode)) true else super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean {
        KnopTest.beweging(ev)
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun onDestroy() {
        trip.stop()
        super.onDestroy()
    }
}

private sealed interface Screen {
    data object Panel : Screen
    data object Auto : Screen
    data object Tanken : Screen
    data class Apps(val pickFor: Slot?) : Screen
    data object Inspiratie : Screen
    data object Diagnose : Screen
    data object KnopTest : Screen
    data object Instellingen : Screen
    data object Meldingen : Screen
    data object Radio : Screen
}

private val nl: Locale = Locale.forLanguageTag("nl-NL")
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", nl)
private val dateFmt = DateTimeFormatter.ofPattern("EEEE d MMMM", nl)

@Composable
private fun OnderwegApp(trip: TripTracker, fullScreen: Boolean, shown: Boolean, homePress: Int = 0) {
    val ctx = LocalContext.current
    val prefs = remember { SlotPrefs(ctx) }
    val symbols = remember { SymbolRepo(ctx) }
    val settings = remember { SettingsPrefs(ctx) }
    var lightStyles by remember { mutableStateOf(settings.allStyles()) }
    var theme by remember { mutableStateOf(settings.theme()) }
    var screen by remember { mutableStateOf<Screen>(Screen.Panel) }
    LaunchedEffect(homePress) { if (homePress > 0) screen = Screen.Panel }
    var prefsVersion by remember { mutableIntStateOf(0) }

    // Klok
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1000 - System.currentTimeMillis() % 1000)
        }
    }

    // Weer en regen komend uur (elke 10 minuten, zodra er een locatie is)
    var temp by remember { mutableStateOf<Int?>(null) }
    var rain by remember { mutableStateOf<String?>(null) }
    var wcode by remember { mutableStateOf<Int?>(null) }
    var wind by remember { mutableStateOf<Double?>(null) }
    var clouds by remember { mutableStateOf<Int?>(null) }
    var wdir by remember { mutableStateOf<Int?>(null) }
    val hasPos = trip.position != null
    LaunchedEffect(hasPos) {
        while (hasPos) {
            trip.position?.let { p ->
                fetchWeather(p.latitude, p.longitude)?.let { temp = it.temp ?: temp; rain = it.rain; wcode = it.code; wind = it.wind; clouds = it.clouds; wdir = it.windDir }
            }
            delay(10 * 60 * 1000L)
        }
    }

    // Matrixborden: het eerstvolgende bord boven jouw rijbaan (alleen op de snelweg, vanaf 40 km/u)
    val matrix = remember { MatrixRepo(ctx) }
    var sign by remember { mutableStateOf<PortalShows?>(null) }
    LaunchedEffect(hasPos) {
        var lastSeenAt = 0L
        while (hasPos) {
            val p = trip.position
            val nowMs = System.currentTimeMillis()
            if (p != null && p.hasBearing() && trip.speedKmh >= 40) {
                val ahead = withContext(Dispatchers.Default) { matrix.ahead(p.latitude, p.longitude, p.bearing.toDouble()) }
                if (ahead != null) {
                    // Zuinig: alleen ophalen als je binnen 1 km van een bord bent,
                    // en hooguit eens per 4 minuten (zo'n 1 MB per keer)
                    if (ahead.second < 1.0 && nowMs - matrix.fetchedAt > 4 * 60 * 1000L) matrix.refresh()
                    val shows = matrix.portalShows(ahead.first)
                    if (shows != null) { sign = shows; lastSeenAt = nowMs }
                }
            }
            // Na anderhalve minuut zonder bord verdwijnt het weer
            if (sign != null && nowMs - lastSeenAt > 90 * 1000L) sign = null
            delay(5000L)
        }
    }

    // Meldingen onderweg (ongevallen, pech, obstakels): klein bestand, elke 3 minuten tijdens het rijden
    val incidents = remember { IncidentRepo(matrix) }
    var incidentAhead by remember { mutableStateOf<NearIncident?>(null) }
    var fastAt by remember { mutableStateOf(0L) }
    var incidentsVersion by remember { mutableStateOf(0L) }
    LaunchedEffect(hasPos) {
        while (hasPos) {
            val p = trip.position
            if (p != null) {
                if (System.currentTimeMillis() - incidents.fetchedAt > 3 * 60 * 1000L && incidents.refresh()) {
                    incidentsVersion = incidents.fetchedAt
                }
                // Alleen op snelweg/provinciale weg: je reed de laatste 5 minuten minstens één keer 70+.
                // Zo blijft het in de stad rustig, maar verdwijnt de melding niet als je afremt voor de file.
                val now = System.currentTimeMillis()
                if (trip.speedKmh >= 70) fastAt = now
                val buitenweg = now - fastAt < 5 * 60 * 1000L
                incidentAhead = when {
                    !buitenweg -> null
                    p.hasBearing() && trip.speedKmh >= 20 -> incidents.aheadOf(p.latitude, p.longitude, p.bearing.toDouble())
                    else -> incidentAhead // langzaam of stil: laatste melding laten staan
                }
            }
            delay(5000L)
        }
    }

    // Benzineprijs van vandaag (CBS), een paar keer per dag
    var fuelPrice by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            fetchFuelPrice()?.let { fuelPrice = it; ctx.getSharedPreferences("onderweg", android.content.Context.MODE_PRIVATE).edit().putFloat("brandstofprijs", it.toFloat()).apply() }
            delay(if (fuelPrice == null) 10 * 60 * 1000L else 6 * 60 * 60 * 1000L)
        }
    }

    BackHandler(enabled = screen != Screen.Panel) { screen = Screen.Panel }

    // Ritgegevens
    val minutes = trip.movingMs / 60000
    val km = trip.tripMeters / 1000.0
    val avg = if (trip.movingMs >= 60_000 && km > 0.1) (km / (trip.movingMs / 3_600_000.0)).roundToInt() else null
    val today = now.toLocalDate()
    val symbol = remember(today) { symbols.forDate(today) }
    val lat = trip.position?.latitude ?: 52.09
    val lon = trip.position?.longitude ?: 5.12
    val tint = dayTint(now, lat, lon)
    var beurten by remember { mutableStateOf(Tanken.alle(ctx)) }
    val per100 = remember(beurten) { TankLogica.per100(beurten) }
    val literprijs = Tanken.prijs(beurten) ?: fuelPrice
    val cost = literprijs?.let { km * (per100 ?: LITERS_PER_100KM) / 100.0 * it }
    val tripUnit = "km · $minutes min" + (cost?.let { " · " + String.format(nl, "€%.2f", it) } ?: "")
    val meteor = meteorTonight(now)
    val moon = moonPhase(now)

    // Knoppen (met eventueel een zelfgekozen app)
    val tiles = remember(prefsVersion) {
        Slot.entries.map { slot ->
            val custom = prefs.get(slot)
            val icon = when (slot) {
                Slot.YOUTUBE -> Icons.Outlined.SmartDisplay
                Slot.VERBRUIK -> Icons.Outlined.LocalGasStation
                Slot.AUTO -> Icons.Outlined.DirectionsCar
                Slot.APPS -> Icons.Outlined.Apps
            }
            if (custom == null) TileData(slot, slot.label, icon, imageRes = if (slot == Slot.AUTO) R.drawable.auto_icon else null)
            else TileData(slot, custom.second, icon, appIcon(ctx, custom.first))
        }
    }

    fun openTile(slot: Slot) {
        val custom = prefs.get(slot)
        if (custom != null) {
            if (!Launch.app(ctx, custom.first)) Launch.toast(ctx, "${custom.second} niet gevonden")
            return
        }
        when (slot) {
            Slot.YOUTUBE -> if (!Launch.youtube(ctx)) Launch.toast(ctx, "Geen browser gevonden")
            Slot.VERBRUIK -> screen = Screen.Tanken
            Slot.AUTO -> screen = Screen.Auto
            Slot.APPS -> screen = Screen.Apps(null)
        }
    }

    // ── Bijwerken via GitHub: bij het opstarten en daarna elke 6 uur even kijken ──
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var update by remember { mutableStateOf<Updater.Release?>(null) }
    var later by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        delay(20_000)
        while (true) {
            val r = Updater.latest()
            if (r != null && r.version != later && Updater.isNewer(r.version, Updater.currentVersion(ctx))) update = r
            delay(6 * 60 * 60 * 1000L)
        }
    }
    fun checkNow() {
        scope.launch {
            val r = Updater.latest()
            val mine = Updater.currentVersion(ctx)
            when {
                r == null -> Launch.toast(ctx, "Geen update gevonden op GitHub (of geen internet)")
                Updater.isNewer(r.version, mine) -> { later = null; update = r }
                else -> Launch.toast(ctx, "Je hebt de nieuwste versie ($mine)")
            }
        }
    }
    update?.let { r ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (busy == null) { later = r.version; update = null } },
            containerColor = C.Card,
            title = { androidx.compose.material3.Text("Nieuwe versie ${r.version.removePrefix("v")}", color = C.Text) },
            text = {
                androidx.compose.material3.Text(
                    busy?.let { "Bezig met downloaden… $it%" }
                        ?: (r.notes.takeIf { it.isNotBlank() }?.take(400)?.let { "$it\n\n" } ?: "") + "Wil je Onderweg nu bijwerken?",
                    color = C.Muted,
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(enabled = busy == null, onClick = {
                    if (!Updater.canInstall(ctx)) {
                        Launch.toast(ctx, "Zet \"Toestaan\" aan voor Onderweg, ga terug en tik opnieuw op Installeren")
                        Updater.openInstallPermission(ctx)
                    } else scope.launch {
                        busy = 0
                        val ok = Updater.downloadAndInstall(ctx, r) { p -> busy = p }
                        busy = null
                        if (ok) update = null else Launch.toast(ctx, "Downloaden mislukt, probeer het later nog eens")
                    }
                }) { androidx.compose.material3.Text("Installeren", color = C.Orange) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(enabled = busy == null, onClick = { later = r.version; update = null }) { androidx.compose.material3.Text("Later", color = C.Muted) }
            },
        )
    }

    // ── Thema "Levende horizon": de gegevens voor de pagina ──
    val horizon = theme == AppTheme.HORIZON
    val horizonJson = if (!horizon) "" else run {
        val (rise, set) = sunTimes(lat, lon, today) ?: (8 * 60 + 45 to 16 * 60 + 30)
        val o = org.json.JSONObject()
        o.put("rise", rise / 60.0); o.put("set", set / 60.0)
        // Daglicht: hoe lang het vandaag licht is, en hoeveel langer dan gisteren
        o.put("daglen", set - rise)
        sunTimes(lat, lon, today.minusDays(1))?.let { (yr, ys) -> o.put("dagdiff", (set - rise) - (ys - yr)) }
        o.put("v", trip.speedKmh)
        o.put("avg", avg ?: org.json.JSONObject.NULL)
        o.put("km", String.format(nl, "%.1f", km)); o.put("unit", tripUnit)
        o.put("temp", temp ?: org.json.JSONObject.NULL)
        val kind = weatherKind(wcode, rain)
        o.put("wx", kind)
        o.put("wind", wind ?: 10.0) // km/u: wolken drijven mee, en vanaf 5 Bft staat de wind in de tekst
        clouds?.let { o.put("clouds", it) }
        o.put("wolken", ctx.getSharedPreferences("onderweg", android.content.Context.MODE_PRIVATE).getBoolean("wolken", true))
        wdir?.let { o.put("wdir", it) }
        o.put("wtxt", rain ?: when (kind) { "mist" -> "Mist"; "sneeuw" -> "Sneeuw"; "regen" -> "Lichte regen, straks droog"; else -> if (temp == null) "" else "Blijft droog" })
        o.put("sym", symbol?.name?.uppercase(nl) ?: "")
        o.put("glyph", org.json.JSONArray(symbol?.paths ?: emptyList<String>()))
        o.put("date", now.format(dateFmt).uppercase(nl))
        o.put("meteor", meteor ?: org.json.JSONObject.NULL)
        val inc = incidentAhead
        if (inc != null) {
            val i = inc.incident
            o.put("inc", (i.kind.label + (i.road?.let { " $it" } ?: "") + " · over " + kmText(inc.km)).uppercase(nl))
            o.put("serious", i.kind.serious)
        } else o.put("inc", org.json.JSONObject.NULL)
        val sg = sign
        val sgSpeed = sg?.speed
        if (sg != null && sgSpeed != null) { o.put("sign", sgSpeed.toString()); o.put("ring", sg.redRing) }
        else if (sg != null && sg.lanesClosed > 0) { o.put("sign", "✕"); o.put("ring", true) }
        else o.put("sign", org.json.JSONObject.NULL)
        o.put("labels", org.json.JSONObject().apply { tiles.forEach { put(it.slot.key, it.label) } })
        o.toString()
    }

    fun horizonTap(id: String) {
        when (id) {
            "youtube" -> openTile(Slot.YOUTUBE)
            "verbruik" -> openTile(Slot.VERBRUIK)
            "auto" -> openTile(Slot.AUTO)
            "apps" -> openTile(Slot.APPS)
            "waze" -> if (fullScreen) { if (!Launch.split(ctx)) Launch.toast(ctx, "Waze niet gevonden") }
                else if (!Launch.app(ctx, Pkg.WAZE)) Launch.toast(ctx, "Waze niet gevonden")
            "radio" -> screen = Screen.Radio
            "gemini" -> if (!Launch.assistant(ctx, inSplit = !fullScreen)) Launch.toast(ctx, "Geen spraakassistent gevonden")
            "clock" -> screen = Screen.Instellingen
            "weather" -> if (!Launch.rainRadar(ctx)) Launch.toast(ctx, "Buienradar niet gevonden")
            "symbol" -> if (symbol != null) screen = Screen.Inspiratie
            "warn" -> screen = Screen.Meldingen
            "car" -> screen = Screen.Auto
        }
    }

    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
    if (horizon) HorizonPanel(
        json = horizonJson,
        visible = shown && screen == Screen.Panel,
        onTap = ::horizonTap,
        onLongTap = { id ->
            // YouTube lang indrukken: YouTube naast Onderweg, zonder Waze
            if (id == "youtube" && prefs.get(Slot.YOUTUBE) == null) { if (!Launch.youtubeNaastOnderweg(ctx)) Launch.toast(ctx, "Geen browser gevonden") }
            // Radio lang indrukken: de losse app Radio NL, zoals eerst
            else if (id == "radio") { if (!Launch.radio(ctx)) Launch.toast(ctx, "Radio NL niet gevonden") }
            else Slot.entries.firstOrNull { it.key == id }?.let { screen = Screen.Apps(pickFor = it) }
        },
    )
    if (!horizon || screen != Screen.Panel) Scaled {
        when (val s = screen) {
            Screen.Panel -> PanelScreen(
                now = now,
                time = now.format(timeFmt),
                date = now.format(dateFmt),
                temp = temp,
                lat = lat,
                lon = lon,
                symbol = symbol,
                speed = trip.speedKmh,
                avgSpeed = avg,
                tripKm = String.format(nl, "%.1f", km),
                tripUnit = tripUnit,
                rain = rain,
                meteor = meteor,
                moon = moon,
                carTint = tint,
                sign = sign,
                incident = incidentAhead,
                onIncident = { screen = Screen.Meldingen },
                onCloud = { if (!Launch.rainRadar(ctx)) Launch.toast(ctx, "Buienradar niet gevonden") },
                lightStyle = lightStyles[dayPart(now, lat, lon)] ?: LightStyle.NEON,
                tiles = tiles,
                onTile = ::openTile,
                onLongTile = { screen = Screen.Apps(pickFor = it) },
                onCar = { screen = Screen.Auto },
                onSymbol = { screen = Screen.Inspiratie },
                showSplit = fullScreen,
                onSplit = { if (!Launch.split(ctx)) Launch.toast(ctx, "Waze niet gevonden") },
                onMic = { if (!Launch.assistant(ctx, inSplit = !fullScreen)) Launch.toast(ctx, "Geen spraakassistent gevonden") },
                onDiagnose = { screen = Screen.Instellingen },
            )

            Screen.Inspiratie -> if (symbol != null) {
                InspirationScreen(today = symbol, onBack = { screen = Screen.Panel })
            }

            Screen.KnopTest -> KnopTestScreen(onBack = { screen = Screen.Instellingen })

            Screen.Radio -> RadioScreen(onBack = { screen = Screen.Panel })

            Screen.Diagnose -> DiagnoseScreen(onBack = { screen = Screen.Instellingen })

            Screen.Meldingen -> {
                val p = trip.position
                val list = remember(incidentsVersion, p?.latitude, p?.longitude) {
                    if (p == null) emptyList()
                    else incidents.near(p.latitude, p.longitude, if (p.hasBearing()) p.bearing.toDouble() else null)
                }
                val upd = if (incidents.fetchedAt > 0) java.time.Instant.ofEpochMilli(incidents.fetchedAt)
                    .atZone(java.time.ZoneId.systemDefault()).toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")) else null
                MeldingenScreen(list, upd, onBack = { screen = Screen.Panel })
            }

            Screen.Instellingen -> SettingsScreen(
                theme = theme,
                onTheme = { settings.setTheme(it); theme = it },
                styles = lightStyles,
                nowPart = dayPart(now, lat, lon),
                onPick = { part, style -> settings.setLightStyle(part, style); lightStyles = settings.allStyles() },
                onDiagnose = { screen = Screen.Diagnose },
                onKnopTest = { screen = Screen.KnopTest },
                version = Updater.currentVersion(ctx),
                onCheckUpdate = ::checkNow,
                onBack = { screen = Screen.Panel },
            )

            Screen.Auto -> AutoScreen(
                outsideTemp = temp,
                per100 = per100,
                onVerbruik = { screen = Screen.Tanken },
                onBack = { screen = Screen.Panel },
            )

            Screen.Tanken -> TankScreen(
                beurten = beurten,
                teller = { trip.tellerMeters.toLong() },
                onWijzig = { Tanken.bewaar(ctx, it); beurten = it },
                onBack = { screen = Screen.Panel },
            )

            is Screen.Apps -> AppsScreen(
                pickFor = s.pickFor,
                onBack = { screen = Screen.Panel },
                onPick = { app ->
                    if (s.pickFor != null) {
                        prefs.set(s.pickFor, app.pkg, app.label)
                        prefsVersion++
                        screen = Screen.Panel
                    } else {
                        if (!Launch.app(ctx, app.pkg)) Launch.toast(ctx, "${app.label} niet gevonden")
                    }
                },
                onReset = {
                    s.pickFor?.let { prefs.clear(it); prefsVersion++ }
                    screen = Screen.Panel
                },
            )
        }
    }
    }
}
