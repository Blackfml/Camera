package br.com.camera.app.processing

import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.util.Locale
import kotlin.math.roundToLong

data class RgbHistogram(val r: IntArray, val g: IntArray, val b: IntArray)

object StudioInspector {
    fun histogram(bitmap: Bitmap): RgbHistogram {
        val w = 160
        val h = (bitmap.height.toFloat() * w / bitmap.width.coerceAtLeast(1)).toInt().coerceIn(1, 160)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val r = IntArray(32); val g = IntArray(32); val b = IntArray(32)
        val px = IntArray(w)
        for (y in 0 until h) {
            small.getPixels(px, 0, w, 0, y, w, 1)
            for (p in px) {
                r[((p shr 16) and 0xFF) * 32 / 256]++
                g[((p shr 8) and 0xFF) * 32 / 256]++
                b[(p and 0xFF) * 32 / 256]++
            }
        }
        if (small !== bitmap) small.recycle()
        return RgbHistogram(r, g, b)
    }

    fun formatRational(value: Double, maxDecimals: Int = 2): String {
        if (!value.isFinite()) return ""
        val decimals = maxDecimals.coerceIn(0, 6)
        val formatted = String.format(Locale.US, "%.${decimals}f", value)
        val trimmed = if (formatted.contains('.')) {
            formatted.trimEnd('0').trimEnd('.')
        } else {
            formatted
        }
        return if (trimmed == "-0") "0" else trimmed
    }

    fun formatExposureTime(seconds: Double): String {
        if (!seconds.isFinite() || seconds <= 0.0) return ""
        if (seconds < 1.0) {
            val denominator = (1.0 / seconds).roundToLong().coerceAtLeast(1L)
            return "1/${denominator}s"
        }
        return "${formatRational(seconds)}s"
    }

    fun exifSummary(path: String?): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        if (path != null) runCatching {
            val file = File(path)
            if (file.exists()) {
                val e = ExifInterface(path)
                e.getAttribute(ExifInterface.TAG_MODEL)?.let { out += "Câmera" to it }
                e.getAttributeDouble(ExifInterface.TAG_F_NUMBER, Double.NaN)
                    .takeIf { it.isFinite() && it > 0.0 }
                    ?.let { out += "Abertura" to "f/${formatRational(it)}" }
                e.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { out += "ISO" to it }
                e.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, Double.NaN)
                    .takeIf { it.isFinite() && it > 0.0 }
                    ?.let { out += "Exposição" to formatExposureTime(it) }
                e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, Double.NaN)
                    .takeIf { it.isFinite() && it > 0.0 }
                    ?.let { out += "Focal" to "${formatRational(it)} mm" }
                e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let { out += "Data" to it }
                e.latLong?.let { out += "GPS" to "%.4f, %.4f".format(Locale.US, it[0], it[1]) }
            }
        }
        return out
    }
}

object CubeLutProcessor {
    fun blendChannel(original: Float, mapped: Float, lutIntensity: Float): Float {
        val t = lutIntensity.coerceIn(0f, 1f)
        return (original + (mapped - original) * t).coerceIn(0f, 1f)
    }

    fun apply(bitmap: Bitmap, lut: CubeLut, lutIntensity: Float = 1f): Bitmap {
        val k = lutIntensity.coerceIn(0f, 1f)
        val out = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width; val h = out.height
        val row = IntArray(w)
        val lutOut = FloatArray(3)
        for (y in 0 until h) {
            out.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val p = row[x]
                val r = ((p shr 16) and 0xFF) / 255f
                val g = ((p shr 8) and 0xFF) / 255f
                val b = (p and 0xFF) / 255f
                CubeLutParser.applyInto(lut, r, g, b, lutOut)
                val rr = (blendChannel(r, lutOut[0], k) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val gg = (blendChannel(g, lutOut[1], k) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val bb = (blendChannel(b, lutOut[2], k) * 255f + 0.5f).toInt().coerceIn(0, 255)
                row[x] = (p and 0xFF000000.toInt()) or (rr shl 16) or (gg shl 8) or bb
            }
            out.setPixels(row, 0, w, 0, y, w, 1)
        }
        return out
    }
}
