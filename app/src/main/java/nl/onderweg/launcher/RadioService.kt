package nl.onderweg.launcher

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C as M3
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Speelt de radio, ook als Waze of een andere app het hele scherm heeft. */
@OptIn(UnstableApi::class)
class RadioService : MediaSessionService() {
    private var session: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private var pogingen = 0

    override fun onCreate() {
        super.onCreate()
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setUserAgent("Onderweg-launcher")
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            // Android regelt zo zelf dat de radio zachter gaat als Waze praat, en stopt als YouTube begint
            .setAudioAttributes(AudioAttributes.Builder().setUsage(M3.USAGE_MEDIA).setContentType(M3.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .build()

        val opnieuw = Runnable {
            if (player.playWhenReady) { player.seekToDefaultPosition(); player.prepare() }
        }
        player.addListener(object : Player.Listener {
            // Verbinding weg (tunnel, hotspot): een paar minuten lang steeds opnieuw proberen
            override fun onPlayerError(error: PlaybackException) {
                handler.removeCallbacks(opnieuw)
                val netwerk = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                if (pogingen < if (netwerk) 15 else 2) handler.postDelayed(opnieuw, minOf(20_000L, 2_000L shl pogingen.coerceAtMost(4)))
                else player.playWhenReady = false
                pogingen++
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) pogingen = 0
                // Een livezender houdt niet op; einde betekent dat de server de verbinding sloot
                if (state == Player.STATE_ENDED && pogingen < 15) { pogingen++; handler.postDelayed(opnieuw, 2_000L) }
            }

            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                handler.removeCallbacks(opnieuw); pogingen = 0
            }

            // Pauze is bij live radio gewoon stoppen; verder luisteren begint weer bij nu
            override fun onPlayWhenReadyChanged(speelt: Boolean, reason: Int) {
                if (!speelt) { handler.removeCallbacks(opnieuw); pogingen = 0; player.stop() }
            }
        })

        session = MediaSession.Builder(this, player)
            .setSessionActivity(PendingIntent.getActivity(this, 0, Intent(this, PanelActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setCallback(object : MediaSession.Callback {
                // Knoppen in de auto (stuur, grote knop): komen hier binnen als muziektoetsen zolang de radio speelt.
                // Alles gaat naar de testpagina; vooruit/terug springt naar de volgende of vorige zender.
                override fun onMediaButtonEvent(s: MediaSession, c: MediaSession.ControllerInfo, intent: Intent): Boolean {
                    @Suppress("DEPRECATION")
                    val e = intent.getParcelableExtra<android.view.KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
                    if (e.action == android.view.KeyEvent.ACTION_DOWN)
                        KnopTest.meld("Radio: ${android.view.KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_")}", true)
                    val stap = when (e.keyCode) {
                        android.view.KeyEvent.KEYCODE_MEDIA_NEXT, android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> 1
                        android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> -1
                        else -> 0
                    }
                    if (stap == 0) return false
                    if (e.action == android.view.KeyEvent.ACTION_DOWN && e.repeatCount == 0) Radio.volgende(this@RadioService, stap)
                    return true
                }
                // De controller geeft het streamadres niet vanzelf door; hier komt het er weer in
                override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
                    Futures.immediateFuture(items.map { item ->
                        item.buildUpon().setUri(item.requestMetadata.mediaUri)
                            .apply { if (item.requestMetadata.extras?.getBoolean("hls") == true) setMimeType(MimeTypes.APPLICATION_M3U8) }
                            .build()
                    }.toMutableList())
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (session?.player?.playWhenReady != true) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}

/** De bediening van de radio, met de toestand voor het scherm. */
object Radio {
    private var controller: MediaController? = null
    private var bezig = false
    private var straks: Zender? = null

    var zender by mutableStateOf<Zender?>(null); private set
    var aan by mutableStateOf(false); private set
    var hoorbaar by mutableStateOf(false); private set
    var fout by mutableStateOf(false); private set
    /** Wat er nu draait, als de zender dat meestuurt. */
    var nummer by mutableStateOf<String?>(null); private set

    private fun ververs(p: Player) {
        aan = p.playWhenReady
        hoorbaar = p.isPlaying
        fout = p.playerError != null
        nummer = p.mediaMetadata.title?.toString()?.trim()?.takeIf { it.length > 2 && aan }
    }

    fun verbind(ctx: Context) {
        if (zender == null) zender = RadioZenders.laatste(ctx)
        if (controller?.isConnected == true || bezig) return
        bezig = true
        val app = ctx.applicationContext
        val f = MediaController.Builder(app, SessionToken(app, ComponentName(app, RadioService::class.java))).buildAsync()
        f.addListener({
            bezig = false
            val c = runCatching { f.get() }.getOrNull()
            controller = c
            if (c == null) { fout = straks != null; straks = null } else {
                c.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) = ververs(player)
                })
                ververs(c)
                straks?.let { straks = null; start(c, it) }
            }
        }, ContextCompat.getMainExecutor(app))
    }

    fun speel(ctx: Context, z: Zender) {
        zender = z
        RadioZenders.bewaarLaatste(ctx, z)
        val c = controller?.takeIf { it.isConnected }
        if (c != null) start(c, z) else { straks = z; verbind(ctx) }
    }

    private fun start(c: MediaController, z: Zender) {
        c.setMediaItem(
            MediaItem.Builder()
                .setMediaId(z.id)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(z.url))
                    .setExtras(Bundle().apply { putBoolean("hls", z.hls) }).build())
                .setMediaMetadata(MediaMetadata.Builder().setArtist(z.naam).setStation(z.naam).build())
                .build()
        )
        c.prepare()
        c.play()
    }

    fun stop() { straks = null; controller?.pause() }

    /** Volgende (+1) of vorige (-1) zender uit de lijst. */
    fun volgende(ctx: Context, stap: Int) {
        val l = RadioZenders.lijst(ctx).ifEmpty { return }
        val i = l.indexOfFirst { it.id == zender?.id }
        val n = if (i < 0) 0 else ((i + stap) % l.size + l.size) % l.size
        speel(ctx, l[n])
    }
}
