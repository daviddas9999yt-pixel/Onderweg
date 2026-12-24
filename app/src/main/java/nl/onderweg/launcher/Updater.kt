package nl.onderweg.launcher

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Bijwerken via GitHub.
 * De app kijkt naar de nieuwste "release" op github.com/daviddas9999yt-pixel/Onderweg.
 * Heeft die een hoger versienummer (tag zoals v3.4) en hangt er een .apk aan, dan bieden we de update aan.
 */
object Updater {
    const val OWNER = "daviddas9999yt-pixel"
    const val REPO = "Onderweg"

    data class Release(val version: String, val apkUrl: String, val notes: String)

    fun currentVersion(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "0"

    /** "v3.4" → [3, 4]. Vergelijkt per getal. */
    private fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V").split('.', '-', ' ')
        .map { it.takeWhile(Char::isDigit) }.filter { it.isNotEmpty() }.map { it.toInt() }

    fun isNewer(remote: String, local: String): Boolean {
        val a = parts(remote); val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Haalt de nieuwste release op. null als er niets is of als er geen internet is. */
    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("https://api.github.com/repos/$OWNER/$REPO/releases/latest").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "Onderweg-launcher")
            if (c.responseCode != 200) return@runCatching null
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val assets = j.optJSONArray("assets") ?: return@runCatching null
            var url: String? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk", ignoreCase = true)) { url = a.optString("browser_download_url"); break }
            }
            Release(j.optString("tag_name"), url ?: return@runCatching null, j.optString("body"))
        }.getOrNull()
    }

    /** Mag Onderweg apps installeren? Zo niet, open dan het scherm waar je dat aanzet. */
    fun canInstall(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Download de APK en geef hem aan Android om te installeren. */
    suspend fun downloadAndInstall(ctx: Context, r: Release, progress: (Int) -> Unit): Boolean {
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
                val f = File(dir, "onderweg.apk")
                var url = URL(r.apkUrl)
                var conn: HttpURLConnection? = null
                // GitHub stuurt door naar de echte opslag; volg dat zelf (ook van https naar https op een ander domein)
                for (hop in 0..5) {
                    val cc = url.openConnection() as HttpURLConnection
                    cc.instanceFollowRedirects = false
                    cc.connectTimeout = 10000; cc.readTimeout = 20000
                    cc.setRequestProperty("User-Agent", "Onderweg-launcher")
                    val code = cc.responseCode
                    if (code in 300..399) { url = URL(url, cc.getHeaderField("Location")); cc.disconnect(); continue }
                    if (code == 200) conn = cc
                    break
                }
                val c = conn ?: return@runCatching null
                val total = c.contentLengthLong
                c.inputStream.use { inp ->
                    f.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024); var done = 0L; var n: Int
                        while (inp.read(buf).also { n = it } > 0) {
                            out.write(buf, 0, n); done += n
                            if (total > 0) progress((done * 100 / total).toInt())
                        }
                    }
                }
                f
            }.getOrNull()
        } ?: return false

        return withContext(Dispatchers.IO) {
            runCatching {
                val pi = ctx.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                val id = pi.createSession(params)
                pi.openSession(id).use { s ->
                    s.openWrite("onderweg.apk", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; s.fsync(out) }
                    val intent = Intent(ctx, UpdateResultReceiver::class.java)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    s.commit(PendingIntent.getBroadcast(ctx, id, intent, flags).intentSender)
                }
                true
            }.getOrDefault(false)
        }
    }
}

/** Antwoord van Android op de installatie: toestemming vragen, of melden wat er misging. */
class UpdateResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // de app start opnieuw met de nieuwe versie
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                Toast.makeText(ctx, "Update geweigerd: de nieuwe versie heeft een andere sleutel. Verwijder Onderweg één keer en installeer de nieuwe versie via Firefox.", Toast.LENGTH_LONG).show()
            else -> Toast.makeText(ctx, "Update mislukt: " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "onbekende fout"), Toast.LENGTH_LONG).show()
        }
    }
}
