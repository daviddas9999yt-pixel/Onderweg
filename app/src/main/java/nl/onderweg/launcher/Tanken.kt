package nl.onderweg.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

private val nl: Locale = Locale.forLanguageTag("nl-NL")

fun eenOp(per100: Double): String = String.format(nl, "1 op %.1f", 100 / per100)

/** Bewaart de tankbeurten op de radio. */
object Tanken {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("onderweg", Context.MODE_PRIVATE)

    /** Eén keer: de oude tankbeurten uit Fuelio erbij zetten (assets/fuelio.json). Dubbele (zelfde dag en stand) worden overgeslagen. */
    private fun fuelio(ctx: Context) {
        val p = sp(ctx)
        if (p.getBoolean("fuelio_1", false)) return
        try {
            val nu = JSONArray(p.getString("tankbeurten", "[]"))
            val f = JSONArray(ctx.assets.open("fuelio.json").bufferedReader().readText())
            val bestaand = (0 until nu.length()).map { nu.getJSONObject(it) }
            for (i in 0 until f.length()) {
                val o = f.getJSONObject(i)
                val dubbel = bestaand.any { Math.abs(it.getLong("t") - o.getLong("t")) < 36L * 3600 * 1000 ||
                    (it.has("km") && it.getInt("km") == o.getInt("km")) }
                if (!dubbel) nu.put(JSONObject().put("t", o.getLong("t")).put("l", o.getDouble("l")).put("eur", o.getDouble("eur"))
                    .put("km", o.getInt("km")).put("vol", o.getBoolean("vol")).put("teller", 0L))
            }
            p.edit().putString("tankbeurten", nu.toString()).putBoolean("fuelio_1", true).apply()
        } catch (_: Exception) { p.edit().putBoolean("fuelio_1", true).apply() }
    }

    fun alle(ctx: Context): List<Beurt> = try {
        fuelio(ctx)
        val a = JSONArray(sp(ctx).getString("tankbeurten", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            Beurt(it.getLong("t"), it.getDouble("l"), it.getDouble("eur"), if (it.has("km")) it.getInt("km") else null,
                it.optBoolean("vol", true), it.optLong("teller"))
        }.sortedBy { it.t }
    } catch (_: Exception) { emptyList() }

    fun bewaar(ctx: Context, l: List<Beurt>) {
        val a = JSONArray()
        l.sortedBy { it.t }.forEach { b ->
            val o = JSONObject().put("t", b.t).put("l", b.liters).put("eur", b.eur).put("vol", b.vol).put("teller", b.teller)
            b.stand?.let { o.put("km", it) }
            a.put(o)
        }
        sp(ctx).edit().putString("tankbeurten", a.toString()).apply()
    }

    /** Literprijs van je laatste tankbeurt; na twee maanden is de landelijke prijs beter. */
    fun prijs(l: List<Beurt>): Double? =
        l.maxByOrNull { it.t }?.takeIf { System.currentTimeMillis() - it.t < 60L * 24 * 60 * 60 * 1000 }?.prijs?.takeIf { it > 0 }
}

/** De Gemini-sleutel: alleen op deze radio, en niet in Android-back-ups. */
object Sleutel {
    private fun bestand(ctx: Context) = java.io.File(ctx.noBackupFilesDir, "gemini")
    fun lees(ctx: Context): String? = try { bestand(ctx).readText().trim().ifEmpty { null } } catch (_: Exception) { null }
    fun bewaar(ctx: Context, s: String) = bestand(ctx).writeText(s)
}

/** Leest de cijfers uit een foto. Aanroepen buiten de hoofdthread. */
object FotoTekst {
    /** Eerst Gemini; zonder sleutel of internet de herkenning op de radio zelf. Tweede waarde: uitleg voor op de telefoon. */
    fun cijfers(ctx: Context, foto: ByteArray, vorige: Int?, verwacht: Int?): Pair<Gelezen, String> {
        val s = Sleutel.lees(ctx)
        val uitleg = if (s == null) " (Zonder Gemini gelezen: er is nog geen sleutel.)" else try {
            return GeminiLezer(s).lees(foto) to ""
        } catch (_: SleutelFout) { " (Zonder Gemini gelezen: de sleutel werkt niet meer.)" }
        catch (_: java.io.IOException) { " (Zonder Gemini gelezen: geen verbinding.)" }
        val tekst = lees(foto) ?: throw IllegalArgumentException("geen foto")
        return FotoLezer.gok(tekst, vorige, verwacht) to uitleg
    }

    fun lees(foto: ByteArray): String? {
        val maat = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(foto, 0, foto.size, maat)
        var klein = 1
        while (maxOf(maat.outWidth, maat.outHeight) / klein > 3000) klein *= 2
        val bmp: Bitmap = BitmapFactory.decodeByteArray(foto, 0, foto.size, BitmapFactory.Options().apply { inSampleSize = klein }) ?: return null
        val draai = try {
            when (ExifInterface(ByteArrayInputStream(foto)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Exception) { 0 }
        val lezer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            Tasks.await(lezer.process(InputImage.fromBitmap(bmp, draai)), 30, TimeUnit.SECONDS).text
        } finally {
            lezer.close()
            bmp.recycle()
        }
    }
}

fun qrCode(tekst: String, maat: Int = 480): Bitmap {
    val m = QRCodeWriter().encode(tekst, BarcodeFormat.QR_CODE, maat, maat, mapOf(EncodeHintType.MARGIN to 2))
    val px = IntArray(maat * maat) { i -> if (m.get(i % maat, i / maat)) 0xFF0A1220.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(px, maat, maat, Bitmap.Config.ARGB_8888)
}
