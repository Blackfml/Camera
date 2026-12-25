package br.com.camera.app.processing

import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import java.io.File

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

    fun exifSummary(path: String?): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        if (path != null) runCatching {
            val file = File(path)
            if (file.exists()) {
                val e = ExifInterface(path)
                e.getAttribute(ExifInterface.TAG_MODEL)?.let { out += "Câmera" to it }
                e.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { out += "Abertura" to "f/$it" }
                e.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { out += "ISO" to it }
                e.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { out += "Exposição" to "${it}s" }
                e.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)?.let { out += "Focal" to it }
                e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let { out += "Data" to it }
                e.latLong?.let { out += "GPS" to "%.4f, %.4f".format(it[0], it[1]) }
            }
        }
        return out
    }
}

object CubeLutProcessor {
    fun apply(bitmap: Bitmap, lut: CubeLut, strength: Float = 1f): Bitmap {
        val k = strength.coerceIn(0f, 1f)
        val out = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width; val h = out.height
        val row = IntArray(w)
        for (y in 0 until h) {
            out.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val p = row[x]
                val r = ((p shr 16) and 0xFF) / 255f
                val g = ((p shr 8) and 0xFF) / 255f
                val b = (p and 0xFF) / 255f
                val o = CubeLutParser.apply(lut, r, g, b)
                val rr = ((r + (o[0] - r) * k) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val gg = ((g + (o[1] - g) * k) * 255f + 0.5f).toInt().coerceIn(0, 255)
                val bb = ((b + (o[2] - b) * k) * 255f + 0.5f).toInt().coerceIn(0, 255)
                row[x] = (p and 0xFF000000.toInt()) or (rr shl 16) or (gg shl 8) or bb
            }
            out.setPixels(row, 0, w, 0, y, w, 1)
        }
        return out
    }
}
