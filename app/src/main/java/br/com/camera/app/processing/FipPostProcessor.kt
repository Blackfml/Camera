package br.com.camera.app.processing

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal object FipPostProcessor {
    private const val CHUNK_ROWS = 64

    private class RowBuffer(val w: Int) {
        var row: Int = -1
        val yRow = FloatArray(w)
        val y3 = FloatArray(w)
        val y5 = FloatArray(w)
        val cbRow = FloatArray(w)
        val cb3 = FloatArray(w)
        val crRow = FloatArray(w)
        val cr3 = FloatArray(w)
    }

    private class Worker(val w: Int) {
        private val cache = Array(5) { RowBuffer(w) }
        private val outRow = IntArray(w)
        private var source = IntArray(0)
        private var sourceStart = 0
        private var height = 0
        private var profile: FipIsoMath.FipIsoProfile? = null
        private var params: FipStyleParams? = null

        fun prepare(
            source: IntArray,
            sourceStart: Int,
            height: Int,
            profile: FipIsoMath.FipIsoProfile,
            params: FipStyleParams
        ) {
            this.source = source
            this.sourceStart = sourceStart
            this.height = height
            this.profile = profile
            this.params = params
            for (buffer in cache) buffer.row = -1
        }

        fun processRow(y: Int, bitmap: Bitmap) {
            val rM2 = rowAt(y - 2)
            val rM1 = rowAt(y - 1)
            val r0 = rowAt(y)
            val rP1 = rowAt(y + 1)
            val rP2 = rowAt(y + 2)
            val iso = profile ?: return
            val style = params ?: return
            for (x in 0 until w) {
                val yc = r0.yRow[x]
                val cbc = r0.cbRow[x]
                val crc = r0.crRow[x]
                val y3 = (rM1.y3[x] + r0.y3[x] + rP1.y3[x]) * 0.33333334f
                val cb3 = (rM1.cb3[x] + r0.cb3[x] + rP1.cb3[x]) * 0.33333334f
                val cr3 = (rM1.cr3[x] + r0.cr3[x] + rP1.cr3[x]) * 0.33333334f
                val y5 = (rM2.y5[x] + rM1.y5[x] + r0.y5[x] + rP1.y5[x] + rP2.y5[x]) * 0.2f

                val skin = ToneMath.skinMaskYCbCr(yc * 255f, cbc, crc)
                val edge = abs(yc - y3)
                val edgeGate = 1f - FipToneMath.smoothstep(0.03f, 0.16f, edge)
                val lDen = iso.lumaDenoise * edgeGate * (1f - 0.35f * skin)
                val yDen = yc + (y3 - yc) * lDen
                val cDen = iso.chromaDenoise * (1f - 0.25f * skin)
                val cbDen = cbc + (cb3 - cbc) * cDen
                val crDen = crc + (cr3 - crc) * cDen

                val fine = (yc - y3) * (1f - lDen)
                val corr = FipToneMath.smoothstep(
                    iso.sharpenCoring, iso.sharpenCoring * 2.5f, abs(fine)
                )
                val sharp = fine * corr * iso.sharpness * style.sharpness *
                    0.55f * (1f - 0.68f * skin)
                val broad = yc - y5
                val clarityMask = (4f * yDen * (1f - yDen)).coerceIn(0f, 1f)
                val clarity = broad * iso.clarity * style.clarity *
                    clarityMask * (1f - 0.5f * skin)
                val grain = if (iso.grain > 0.001f) {
                    var hash = (x * 374761393) xor (y * 668265263)
                    hash = (hash xor (hash ushr 13)) * 1274126177
                    hash = hash xor (hash ushr 16)
                    ((hash and 0xFF) / 255f - 0.5f) * 2f * iso.grain
                } else {
                    0f
                }
                val yOut = (yDen + sharp + clarity + grain).coerceIn(0f, 1f)
                val y255 = yOut * 255f
                val cbDelta = cbDen - 128f
                val crDelta = crDen - 128f
                val rr = y255 + 1.402f * crDelta
                val gg = y255 - 0.344136f * cbDelta - 0.714136f * crDelta
                val bb = y255 + 1.772f * cbDelta
                val ri = (rr + 0.5f).toInt().coerceIn(0, 255)
                val gi = (gg + 0.5f).toInt().coerceIn(0, 255)
                val bi = (bb + 0.5f).toInt().coerceIn(0, 255)
                outRow[x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
            synchronized(bitmap) {
                bitmap.setPixels(outRow, 0, w, 0, y, w, 1)
            }
        }

        private fun rowAt(targetRow: Int): RowBuffer {
            val rr = targetRow.coerceIn(0, height - 1)
            val buffer = cache[rr % 5]
            if (buffer.row != rr) loadRow(buffer, rr)
            return buffer
        }

        private fun loadRow(buffer: RowBuffer, targetRow: Int) {
            val offset = (targetRow - sourceStart) * w
            val yRow = buffer.yRow
            val cbRow = buffer.cbRow
            val crRow = buffer.crRow
            for (x in 0 until w) {
                val p = source[offset + x]
                val r = ((p shr 16) and 0xFF).toFloat()
                val g = ((p shr 8) and 0xFF).toFloat()
                val b = (p and 0xFF).toFloat()
                yRow[x] = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                cbRow[x] = 128f - 0.168736f * r - 0.331264f * g + 0.5f * b
                crRow[x] = 128f + 0.5f * r - 0.418688f * g - 0.081312f * b
            }
            val y3 = buffer.y3
            val y5 = buffer.y5
            val cb3 = buffer.cb3
            val cr3 = buffer.cr3
            for (x in 0 until w) {
                val xm2 = (x - 2).coerceAtLeast(0)
                val xm1 = (x - 1).coerceAtLeast(0)
                val xp1 = (x + 1).coerceAtMost(w - 1)
                val xp2 = (x + 2).coerceAtMost(w - 1)
                y3[x] = (yRow[xm1] + yRow[x] + yRow[xp1]) * 0.33333334f
                y5[x] = (yRow[xm2] + yRow[xm1] + yRow[x] + yRow[xp1] + yRow[xp2]) * 0.2f
                cb3[x] = (cbRow[xm1] + cbRow[x] + cbRow[xp1]) * 0.33333334f
                cr3[x] = (crRow[xm1] + crRow[x] + crRow[xp1]) * 0.33333334f
            }
            buffer.row = targetRow
        }
    }

    fun apply(
        bitmap: Bitmap,
        w: Int,
        h: Int,
        profile: FipIsoMath.FipIsoProfile,
        params: FipStyleParams
    ) {
        if (w <= 0 || h <= 0) return
        val workers = Array(4) { Worker(w) }
        val source = IntArray((CHUNK_ROWS + 4) * w)
        val tailA = IntArray(w)
        val tailB = IntArray(w)
        var chunkStart = 0
        while (chunkStart < h) {
            val chunkEnd = min(h, chunkStart + CHUNK_ROWS)
            val srcStart = max(0, chunkStart - 2)
            val srcEnd = min(h, chunkEnd + 2)
            for (row in srcStart until srcEnd) {
                val dst = (row - srcStart) * w
                if (row < chunkStart) {
                    val saved = if (row == chunkStart - 2) tailA else tailB
                    System.arraycopy(saved, 0, source, dst, w)
                } else {
                    bitmap.getPixels(source, dst, w, 0, row, w, 1)
                }
            }
            if (chunkEnd < h) {
                val keepA = chunkEnd - 2 - srcStart
                val keepB = keepA + 1
                System.arraycopy(source, keepA * w, tailA, 0, w)
                System.arraycopy(source, keepB * w, tailB, 0, w)
            }
            val chunkLen = chunkEnd - chunkStart
            ParallelRows.forEachBand(chunkLen) { band, start, end ->
                val worker = workers[band]
                worker.prepare(source, srcStart, h, profile, params)
                for (i in start until end) {
                    worker.processRow(chunkStart + i, bitmap)
                }
            }
            chunkStart = chunkEnd
        }
    }
}
