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

    private var last: Location? = null
    private var lastMoveAt = 0L
    private var started = false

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
            if (lastMoveAt != 0L && now - lastMoveAt > RESET_AFTER_MS) {
                tripMeters = 0.0
                movingMs = 0L
            }
            last?.let { prev ->
                val dist = prev.distanceTo(l)
                val dt = (l.elapsedRealtimeNanos - prev.elapsedRealtimeNanos) / 1_000_000L
                if (l.accuracy < 30f && dist < 500f) tripMeters += dist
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
