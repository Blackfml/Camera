package br.com.camera.app.processing

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min

/** Lightweight multi-frame fusion for HDR+ / Night (Helio G99 friendly). */
object MultiFrameProcessor {
    enum class Mode { HDR_PLUS, NIGHT }

    /** Fuses frames (same dimensions) using Mertens-style luminance weights or temporal average. */
    fun fuse(frames: List<Bitmap>, mode: Mode): Bitmap {
        if (frames.isEmpty()) error("Nenhum frame para fusão")
        val first = frames.first()
        val w = first.width; val h = first.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val n = frames.size
        val pix = Array(n) { IntArray(w) }
        for (y in 0 until h) {
            for (i in 0 until n) frames[i].getPixels(pix[i], 0, w, 0, y, w, 1)
            val row = IntArray(w)
            for (x in 0 until w) {
                var rr = 0f; var gg = 0f; var bb = 0f; var sw = 0f
                for (i in 0 until n) {
                    val p = pix[i][x]
                    val r = ((p shr 16) and 0xFF) / 255f
                    val g = ((p shr 8) and 0xFF) / 255f
                    val b = (p and 0xFF) / 255f
                    val lum = 0.299f * r + 0.587f * g + 0.114f * b
                    val wt = when (mode) {
                        Mode.NIGHT -> 1f
                        Mode.HDR_PLUS -> {
                            // Favor well-exposed pixels: penalize clipping and crushed shadows.
                            val well = 1f - max(0f, abs(lum - 0.5f) * 1.6f)
                            (well * well + 0.04f)
                        }
                    }
                    rr += r * wt; gg += g * wt; bb += b * wt; sw += wt
                }
                if (mode == Mode.NIGHT) { sw = n.toFloat() }
                val ri = (rr / sw * 255f + 0.5f).toInt().coerceIn(0, 255)
                val gi = (gg / sw * 255f + 0.5f).toInt().coerceIn(0, 255)
                val bi = (bb / sw * 255f + 0.5f).toInt().coerceIn(0, 255)
                row[x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
            out.setPixels(row, 0, w, 0, y, w, 1)
        }
        return out
    }
}

private fun abs(v: Float) = if (v < 0f) -v else v
