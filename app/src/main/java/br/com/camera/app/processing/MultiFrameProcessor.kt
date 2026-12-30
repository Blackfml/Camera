package br.com.camera.app.processing

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Lightweight multi-frame fusion for HDR+ / Night (Helio G99 friendly). */
object MultiFrameProcessor {
    private const val INV_255 = 1f / 255f
    enum class Mode { HDR_PLUS, NIGHT }

    /**
     * Fuses frames (same dimensions) using linear-light Mertens-style luminance
     * weights or temporal averaging. Small handheld translations are estimated on
     * luminance grids and compensated before fusion; NIGHT down-weights moving
     * pixels against the reference frame to reduce ghosting.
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
        val maxShift = FrameAligner.adaptiveMaxShift(gw, gh)
        val shifts = Array(n) { i ->
            if (i == 0) 0 to 0 else {
                val (dx, dy) = FrameAligner.estimateShift(
                    refGrid,
                    lumaGrid(frames[i], gw, gh),
                    gw,
                    gh,
                    maxShift
                )
                (dx.toFloat() * w / gw).roundToInt() to (dy.toFloat() * h / gh).roundToInt()
            }
        }

        val outLock = Any()
        ParallelRows.forEachBand(h) { _, yStart, yEnd ->
            val pix = Array(n) { IntArray(w) }
            val outRow = IntArray(w)
            val refScratch = IntArray(w)
            val linLut = FrameFusionMath.SRGB8_TO_LINEAR_LUT
            var refPrev = FloatArray(w)
            var refCurr = FloatArray(w)
            var refNext = FloatArray(w)

            fun fillRefRow(row: Int, target: FloatArray) {
                synchronized(frames[0]) {
                    frames[0].getPixels(refScratch, 0, w, 0, row.coerceIn(0, h - 1), w, 1)
                }
                for (x in 0 until w) {
                    val p = refScratch[x]
                    val r = linLut[(p shr 16) and 0xFF]
                    val g = linLut[(p shr 8) and 0xFF]
                    val b = linLut[p and 0xFF]
                    target[x] = 0.2126f * r + 0.7152f * g + 0.0722f * b
                }
            }
            fillRefRow(max(0, yStart - 1), refPrev)
            fillRefRow(yStart, refCurr)
            fillRefRow(min(yStart + 1, h - 1), refNext)

            for (y in yStart until yEnd) {
                for (i in 0 until n) {
                    val sy = (y + shifts[i].second).coerceIn(0, h - 1)
                    synchronized(frames[i]) {
                        frames[i].getPixels(pix[i], 0, w, 0, sy, w, 1)
                    }
                }
                for (x in 0 until w) {
                    val refSrc = pix[0][x]
                    val refR = ((refSrc shr 16) and 0xFF) * INV_255
                    val refG = ((refSrc shr 8) and 0xFF) * INV_255
                    val refB = (refSrc and 0xFF) * INV_255
                    var rr = 0f
                    var gg = 0f
                    var bb = 0f
                    var sw = 0f
                    for (i in 0 until n) {
                        val sx = if (i == 0) x else (x + shifts[i].first).coerceIn(0, w - 1)
                        val p = pix[i][sx]
                        val r8 = (p shr 16) and 0xFF
                        val g8 = (p shr 8) and 0xFF
                        val b8 = p and 0xFF
                        val rL = linLut[r8]
                        val gL = linLut[g8]
                        val bL = linLut[b8]
                        val wt = when (mode) {
                            Mode.NIGHT -> {
                                if (i == 0) 1f else FrameFusionMath.nightMotionWeight(
                                    r8 * INV_255, g8 * INV_255, b8 * INV_255,
                                    refR, refG, refB
                                )
                            }
                            Mode.HDR_PLUS -> FrameFusionMath.hdrWeightFromLinearLum(
                                0.2126f * rL + 0.7152f * gL + 0.0722f * bL
                            )
                        }
                        rr += rL * wt
                        gg += gL * wt
                        bb += bL * wt
                        sw += wt
                    }
                    var fr = if (sw > 1e-6f) rr / sw else 0f
                    var fg = if (sw > 1e-6f) gg / sw else 0f
                    var fb = if (sw > 1e-6f) bb / sw else 0f

                    if (mode == Mode.HDR_PLUS) {
                        val xl = max(0, x - 1)
                        val xr = min(w - 1, x + 1)
                        val localAvg =
                            (refCurr[xl] + refCurr[xr] + refPrev[x] + refNext[x]) * 0.25f
                        val detail = refCurr[x] - localAvg
                        fr = FrameFusionMath.preserveMicroContrast(fr, detail)
                        fg = FrameFusionMath.preserveMicroContrast(fg, detail)
                        fb = FrameFusionMath.preserveMicroContrast(fb, detail)
                    }

                    val ri = FrameFusionMath.softHighlightSrgb8(fr)
                    val gi = FrameFusionMath.softHighlightSrgb8(fg)
                    val bi = FrameFusionMath.softHighlightSrgb8(fb)
                    outRow[x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                }
                synchronized(outLock) {
                    out.setPixels(outRow, 0, w, 0, y, w, 1)
                }
                if (y + 1 < yEnd) {
                    val recycled = refPrev
                    refPrev = refCurr
                    refCurr = refNext
                    refNext = recycled
                    fillRefRow(min(y + 2, h - 1), refNext)
                }
            }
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
        private val maxShift: Int
        private val referenceGrid: FloatArray

        init {
            if (w >= h) {
                gw = 160
                gh = max(1, (h * gw / w))
            } else {
                gh = 120
                gw = max(1, (w * gh / h))
            }
            maxShift = FrameAligner.adaptiveMaxShift(gw, gh)
            referenceGrid = MultiFrameProcessor.lumaGrid(accumulator, gw, gh)
        }

        @Synchronized
        fun add(frame: Bitmap): Boolean {
            if (accumulator.isRecycled || frame.isRecycled) return false
            if (frame.width != w || frame.height != h) return false
            val (dx, dy) = FrameAligner.estimateShift(
                referenceGrid,
                MultiFrameProcessor.lumaGrid(frame, gw, gh),
                gw,
                gh,
                maxShift
            )
            val shiftX = (dx.toFloat() * w / gw).roundToInt()
            val shiftY = (dy.toFloat() * h / gh).roundToInt()
            val accRow = IntArray(w)
            val frameRow = IntArray(w)
            val outRow = IntArray(w)
            for (y in 0 until h) {
                if (accumulator.isRecycled || frame.isRecycled) return false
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
        val row = IntArray(w)
        var loadedY = -1
        for (y in 0 until gh) {
            val py = min(h - 1, y * h / gh)
            if (py != loadedY) {
                synchronized(bitmap) {
                    bitmap.getPixels(row, 0, w, 0, py, w, 1)
                }
                loadedY = py
            }
            val base = y * gw
            for (x in 0 until gw) {
                val px = min(w - 1, x * w / gw)
                val c = row[px]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                out[base + x] = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            }
        }
        return out
    }

    internal fun downsampleGrid(
        source: FloatArray,
        sourceW: Int,
        sourceH: Int,
        targetW: Int,
        targetH: Int
    ): FloatArray {
        val out = FloatArray(targetW * targetH)
        for (y in 0 until targetH) {
            val sy = min(sourceH - 1, y * sourceH / targetH)
            val srcRow = sy * sourceW
            val dstRow = y * targetW
            for (x in 0 until targetW) {
                val sx = min(sourceW - 1, x * sourceW / targetW)
                out[dstRow + x] = source[srcRow + sx]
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

    fun adaptiveMaxShift(gw: Int, gh: Int): Int {
        val minDim = min(gw, gh)
        return when {
            minDim >= 140 -> 5
            minDim >= 80 -> 4
            minDim >= 40 -> 3
            else -> 2
        }
    }
}
