package nl.onderweg.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

/**
 * Snelheid en rit via de GPS van de radio. Werkt zonder CAN-bus.
 * De rit telt alleen tijd en afstand terwijl je rijdt, en begint opnieuw
 * als de auto langer dan [RESET_AFTER_MS] heeft stilgestaan.
 */
class TripTracker(private val ctx: Context) : LocationListener {

    companion object {
        private const val MOVING_KMH = 3f
        private const val RESET_AFTER_MS = 30 * 60 * 1000L
    }

    var speedKmh by mutableIntStateOf(0)
        private set
    var tripMeters by mutableDoubleStateOf(0.0)
        private set
    var movingMs by mutableLongStateOf(0L)
        private set
    var position by mutableStateOf<Location?>(null)
        private set

    /** Alle meters die de radio ooit telde; hiermee rekent de tankpagina als er geen kilometerstand is. */
    var tellerMeters = 0.0
        private set

    private var last: Location? = null
    private var lastMoveAt = 0L
    private var started = false
    private val sp = ctx.getSharedPreferences("onderweg", Context.MODE_PRIVATE)
    private var lastMoveWall = 0L
    private var tripStartWall = 0L
    private var lastSave = 0L

    init {
        tellerMeters = sp.getLong("teller_m", 0L).toDouble()
        // Rit van vóór het uitzetten terughalen; lang geleden? Dan in de geschiedenis zetten.
        val m = sp.getFloat("rit_m", 0f).toDouble(); val ms = sp.getLong("rit_ms", 0L)
        val lw = sp.getLong("rit_last", 0L); val st = sp.getLong("rit_start", 0L)
        if (m > 0 && System.currentTimeMillis() - lw <= RESET_AFTER_MS) {
            tripMeters = m; movingMs = ms; lastMoveWall = lw; tripStartWall = st
        } else if (m > 0) {
            Ritten.add(ctx, st, m, ms); clearSaved()
        }
    }

    private fun clearSaved() = sp.edit().remove("rit_m").remove("rit_ms").remove("rit_last").remove("rit_start").apply()

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (started || !hasPermission()) return
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return
        started = true
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (lm.allProviders.contains(p)) {
                try {
                    lm.getLastKnownLocation(p)?.let { if (position == null) position = it }
                    lm.requestLocationUpdates(p, 1000L, 0f, this, Looper.getMainLooper())
                } catch (_: Exception) { }
            }
        }
    }

    fun stop() {
        if (!started) return
        ctx.getSystemService(LocationManager::class.java)?.removeUpdates(this)
        started = false
    }

    override fun onLocationChanged(l: Location) {
        position = l
        if (l.provider != LocationManager.GPS_PROVIDER) return
        val kmh = if (l.hasSpeed()) l.speed * 3.6f else 0f
        speedKmh = kmh.roundToInt()
        val now = SystemClock.elapsedRealtime()
        val moving = kmh >= MOVING_KMH

        if (moving) {
            // Lang stilgestaan? Dan is dit een nieuwe rit.
            val wall = System.currentTimeMillis()
            if (lastMoveWall != 0L && wall - lastMoveWall > RESET_AFTER_MS) {
                Ritten.add(ctx, tripStartWall, tripMeters, movingMs)
                tripMeters = 0.0
                movingMs = 0L
                tripStartWall = 0L
            }
            if (tripStartWall == 0L) tripStartWall = wall
            lastMoveWall = wall
            if (wall - lastSave > 20_000L) {
                lastSave = wall
                sp.edit().putFloat("rit_m", tripMeters.toFloat()).putLong("rit_ms", movingMs)
                    .putLong("teller_m", tellerMeters.toLong())
                    .putLong("rit_last", wall).putLong("rit_start", tripStartWall).apply()
            }
            last?.let { prev ->
                val dist = prev.distanceTo(l)
                val dt = (l.elapsedRealtimeNanos - prev.elapsedRealtimeNanos) / 1_000_000L
                if (l.accuracy < 30f && dist < 500f) { tripMeters += dist; tellerMeters += dist }
                if (dt in 1..5000) movingMs += dt
            }
            lastMoveAt = now
        }
        last = l
    }

    // Nodig voor oudere Android-versies.
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
}


/** Geschiedenis van ritten: datum, km, minuten en geschatte kosten. */
object Ritten {
    data class Rit(val start: Long, val km: Double, val min: Int, val eur: Double?)

    private fun sp(ctx: Context) = ctx.getSharedPreferences("onderweg", Context.MODE_PRIVATE)

    fun add(ctx: Context, start: Long, meters: Double, ms: Long) {
        if (meters < 500) return
        val beurten = Tanken.alle(ctx)
        val price = Tanken.prijs(beurten) ?: sp(ctx).getFloat("brandstofprijs", 0f).toDouble().takeIf { it > 0 }
        val per100 = TankLogica.per100(beurten) ?: LITERS_PER_100KM
        val km = meters / 1000.0
        val o = org.json.JSONObject().put("t", if (start > 0) start else System.currentTimeMillis())
            .put("km", km).put("min", (ms / 60000L).toInt())
        price?.let { o.put("eur", km * per100 / 100.0 * it) }
        val arr = runCatching { org.json.JSONArray(sp(ctx).getString("ritten", "[]")) }.getOrElse { org.json.JSONArray() }
        arr.put(o)
        val keep = org.json.JSONArray(); val from = maxOf(0, arr.length() - 300)
        for (i in from until arr.length()) keep.put(arr.get(i))
        sp(ctx).edit().putString("ritten", keep.toString()).apply()
    }

    fun all(ctx: Context): List<Rit> {
        val arr = runCatching { org.json.JSONArray(sp(ctx).getString("ritten", "[]")) }.getOrElse { org.json.JSONArray() }
        return (0 until arr.length()).map { i -> arr.getJSONObject(i) }.map {
            Rit(it.optLong("t"), it.optDouble("km"), it.optInt("min"), if (it.has("eur")) it.optDouble("eur") else null)
        }.reversed()
    }
}
