package br.com.camera.app.processing

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Lightweight multi-frame fusion for HDR+ / Night (Helio G99 friendly). */
object MultiFrameProcessor {
    enum class Mode { HDR_PLUS, NIGHT }

    /**
     * Fuses frames (same dimensions) using Mertens-style luminance weights or
     * temporal average. Small handheld translations are estimated on luminance
     * grids and compensated before fusion; NIGHT also down-weights moving pixels
     * against the reference frame to reduce ghosting.
     */
    fun fuse(frames: List<Bitmap>, mode: Mode): Bitmap {
        if (frames.isEmpty()) error("Nenhum frame para fusão")
        val first = frames.first()
        val w = first.width
        val h = first.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val n = frames.size

        val gw: Int
        val gh: Int
        if (w >= h) {
            gw = 160
            gh = max(1, (h * gw / w))
        } else {
            gh = 120
            gw = max(1, (w * gh / h))
        }
        val refGrid = lumaGrid(frames[0], gw, gh)
        val shifts = Array(n) { i ->
            if (i == 0) 0 to 0 else {
                val (dx, dy) = FrameAligner.estimateShift(refGrid, lumaGrid(frames[i], gw, gh), gw, gh, 2)
                (dx.toFloat() * w / gw).roundToInt() to (dy.toFloat() * h / gh).roundToInt()
            }
        }

        val pix = Array(n) { IntArray(w) }
        for (y in 0 until h) {
            for (i in 0 until n) {
                val sy = (y + shifts[i].second).coerceIn(0, h - 1)
                frames[i].getPixels(pix[i], 0, w, 0, sy, w, 1)
            }
            val row = IntArray(w)
            for (x in 0 until w) {
                var rr = 0f; var gg = 0f; var bb = 0f; var sw = 0f
                val refSrc = pix[0][x]
                val refR = ((refSrc shr 16) and 0xFF) / 255f
                val refG = ((refSrc shr 8) and 0xFF) / 255f
                val refB = (refSrc and 0xFF) / 255f
                for (i in 0 until n) {
                    val sx = if (i == 0) x else (x + shifts[i].first).coerceIn(0, w - 1)
                    val p = pix[i][sx]
                    val r = ((p shr 16) and 0xFF) / 255f
                    val g = ((p shr 8) and 0xFF) / 255f
                    val b = (p and 0xFF) / 255f
                    val wt = when (mode) {
                        Mode.NIGHT -> {
                            if (i == 0) 1f else {
                                val diff = (abs(r - refR) + abs(g - refG) + abs(b - refB)) / 3f
                                (1f / (1f + diff * 8f)).coerceAtLeast(0.08f)
                            }
                        }
                        Mode.HDR_PLUS -> {
                            // Favor well-exposed pixels: penalize clipping and crushed shadows.
                            val lum = 0.299f * r + 0.587f * g + 0.114f * b
                            val well = 1f - max(0f, abs(lum - 0.5f) * 1.6f)
                            well * well + 0.04f
                        }
                    }
                    rr += r * wt; gg += g * wt; bb += b * wt; sw += wt
                }
                val ri = (rr / sw * 255f + 0.5f).toInt().coerceIn(0, 255)
                val gi = (gg / sw * 255f + 0.5f).toInt().coerceIn(0, 255)
                val bi = (bb / sw * 255f + 0.5f).toInt().coerceIn(0, 255)
                row[x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
            out.setPixels(row, 0, w, 0, y, w, 1)
        }
        return out
    }


    /**
     * Streaming light-trail accumulator: frames are aligned to the first frame
     * and only brighter pixels are kept. Memory stays bounded to the
     * accumulator plus one decoded frame regardless of burst length.
     */
    class LightTrailSession(private val accumulator: Bitmap) {
        private val w = accumulator.width
        private val h = accumulator.height
        private val gw: Int
        private val gh: Int
        private val referenceGrid: FloatArray

        init {
            if (w >= h) {
                gw = 160
                gh = max(1, (h * gw / w))
            } else {
                gh = 120
                gw = max(1, (w * gh / h))
            }
            referenceGrid = MultiFrameProcessor.lumaGrid(accumulator, gw, gh)
        }

        fun add(frame: Bitmap): Boolean {
            if (frame.width != w || frame.height != h) return false
            val (dx, dy) = FrameAligner.estimateShift(
                referenceGrid, MultiFrameProcessor.lumaGrid(frame, gw, gh), gw, gh, 3
            )
            val shiftX = (dx.toFloat() * w / gw).roundToInt()
            val shiftY = (dy.toFloat() * h / gh).roundToInt()
            val accRow = IntArray(w)
            val frameRow = IntArray(w)
            val outRow = IntArray(w)
            for (y in 0 until h) {
                accumulator.getPixels(accRow, 0, w, 0, y, w, 1)
                val sy = (y + shiftY).coerceIn(0, h - 1)
                frame.getPixels(frameRow, 0, w, 0, sy, w, 1)
                var changed = false
                for (x in 0 until w) {
                    val sx = (x + shiftX).coerceIn(0, w - 1)
                    val a = accRow[x]
                    val f = frameRow[sx]
                    val al = luma(a)
                    val fl = luma(f)
                    if (fl > al + 0.025f) {
                        outRow[x] = f
                        changed = true
                    } else {
                        outRow[x] = a
                    }
                }
                if (changed) accumulator.setPixels(outRow, 0, w, 0, y, w, 1)
            }
            return true
        }

        private fun luma(p: Int): Float {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            return (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        }
    }

    internal fun lumaGrid(bitmap: Bitmap, gw: Int, gh: Int): FloatArray {
        val w = bitmap.width
        val h = bitmap.height
        val out = FloatArray(gw * gh)
        for (y in 0 until gh) {
            val py = min(h - 1, y * h / gh)
            for (x in 0 until gw) {
                val px = min(w - 1, x * w / gw)
                val c = bitmap.getPixel(px, py)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                out[y * gw + x] = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            }
        }
        return out
    }
}

/** Exposes integer-grid translation estimation as pure Kotlin for JVM tests. */
internal object FrameAligner {
    /**
     * Returns (dx, dy) in grid cells such that moving[y + dy, x + dx]
     * best matches reference[y, x]. A tiny displacement tie-breaker avoids
     * random offsets on flat or uniform scenes.
     */
    fun estimateShift(
        reference: FloatArray,
        moving: FloatArray,
        gw: Int,
        gh: Int,
        maxShift: Int = 2
    ): Pair<Int, Int> {
        require(reference.size == gw * gh && moving.size == gw * gh) { "Invalid grid size" }
        var bestX = 0
        var bestY = 0
        var bestScore = Float.MAX_VALUE
        for (dy in -maxShift..maxShift) {
            for (dx in -maxShift..maxShift) {
                var sad = 0f
                var count = 0
                for (y in 0 until gh) {
                    val yy = y + dy
                    if (yy !in 0 until gh) continue
                    val refRow = y * gw
                    val movRow = yy * gw
                    for (x in 0 until gw) {
                        val xx = x + dx
                        if (xx !in 0 until gw) continue
                        sad += abs(reference[refRow + x] - moving[movRow + xx])
                        count++
                    }
                }
                if (count == 0) continue
                val score = sad / count * 1000f + (abs(dx) + abs(dy))
                if (score < bestScore) {
                    bestScore = score
                    bestX = dx
                    bestY = dy
                }
            }
        }
        return bestX to bestY
    }
}
