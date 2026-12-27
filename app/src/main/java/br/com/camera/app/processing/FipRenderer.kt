package br.com.camera.app.processing

import android.graphics.Bitmap
import android.graphics.ColorSpace
import br.com.camera.app.model.FipStyle
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

internal object FipRenderer {
    private const val EPS = 1e-4f

    fun render(
        frames: List<FipFrame>,
        style: FipStyle,
        iso: Int?,
        shutterSec: Float?
    ): Bitmap {
        require(frames.isNotEmpty()) { "Nenhum frame FIP" }
        val w = frames.first().bitmap.width
        val h = frames.first().bitmap.height
        val valid = frames.filter { it.bitmap.width == w && it.bitmap.height == h }
        val base = valid.first().bitmap
        val n = valid.size
        val relEv = FloatArray(n) { i -> valid[i].exposureEv - valid[0].exposureEv }
        val params = FipStyleTuning.params(style)
        val isoProfile = FipIsoMath.profile(iso, shutterSec)

        val gw: Int
        val gh: Int
        if (w >= h) {
            gw = 160
            gh = max(1, h * gw / w)
        } else {
            gh = 120
            gw = max(1, w * gh / h)
        }
        val cgw = max(2, gw / 2)
        val cgh = max(2, gh / 2)
        val refFine = MultiFrameProcessor.lumaGrid(base, gw, gh)
        val refCoarse = MultiFrameProcessor.lumaGrid(base, cgw, cgh)
        val adaptive = FrameAligner.adaptiveMaxShift(gw, gh)
        val coarseMax = max(1, adaptive / 2)
        val shiftX = IntArray(n)
        val shiftY = IntArray(n)
        for (i in 1 until n) {
            val movFine = MultiFrameProcessor.lumaGrid(valid[i].bitmap, gw, gh)
            val movCoarse = MultiFrameProcessor.lumaGrid(valid[i].bitmap, cgw, cgh)
            val (dx, dy) = FipAlignMath.estimateTwoStageShift(
                refCoarse, movCoarse, cgw, cgh,
                refFine, movFine, gw, gh,
                coarseMax
            )
            shiftX[i] = (dx.toFloat() * w / gw).roundToInt()
            shiftY[i] = (dy.toFloat() * h / gh).roundToInt()
        }

        val gain = FloatArray(n) { i -> 2f.pow(-relEv[i]) }
        val center = FloatArray(n) { i ->
            val ownLin = (0.18f * 2f.pow(relEv[i])).coerceIn(0.002f, 0.95f)
            FipToneMath.srgbEncode(ownLin)
        }
        val normGamma = FloatArray(n) { i -> 2f.pow(-relEv[i] / FipToneMath.GAMMA) }
        val gateType = IntArray(n) { i ->
            when {
                relEv[i] < -0.2f -> 1
                relEv[i] > 0.2f -> 2
                else -> 0
            }
        }
        val scratch = FloatArray(3)

        val lw = max(1, (w + 7) / 8)
        val lh = max(1, (h + 7) / 8)
        val rawMap = FloatArray(lw * lh)
        val tmpMap = FloatArray(lw * lh)
        val smoothMap = FloatArray(lw * lh)
        val samplePixels = IntArray(n)
        var sumY = 0f
        var sumR = 0f
        var sumG = 0f
        var sumB = 0f
        val count = lw * lh
        for (gy in 0 until lh) {
            val py = (gy * h / lh).coerceIn(0, h - 1)
            for (gx in 0 until lw) {
                val px = (gx * w / lw).coerceIn(0, w - 1)
                for (i in 0 until n) {
                    val sx = (px + shiftX[i]).coerceIn(0, w - 1)
                    val sy = (py + shiftY[i]).coerceIn(0, h - 1)
                    samplePixels[i] = valid[i].bitmap.getPixel(sx, sy)
                }
                val fy = FipFusionMath.fusePixel(
                    samplePixels, n, gain, center, normGamma, gateType, scratch
                )
                sumY += fy
                sumR += scratch[0]
                sumG += scratch[1]
                sumB += scratch[2]
                rawMap[gy * lw + gx] = log2(fy.coerceAtLeast(EPS))
            }
        }
        val globalMean = (sumY / count).coerceAtLeast(EPS)
        val globalLog = log2(globalMean + EPS)
        boxBlurHorizontal(rawMap, tmpMap, lw, lh, 2)
        boxBlurVertical(tmpMap, smoothMap, lw, lh, 2)

        val meanR = sumR / count
        val meanG = (sumG / count).coerceAtLeast(1e-4f)
        val meanB = sumB / count
        val greenRatio = ((meanR + meanB) / (2f * meanG)).coerceIn(0.85f, 1.15f)
        val wbGreenGain = (1f / greenRatio).pow(0.22f).coerceIn(0.975f, 1.025f)

        val targetGlobal = (globalMean * 1.75f + 0.012f).coerceIn(0.05f, 0.18f)
        val targetLog = log2(targetGlobal)

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        runCatching { out.setColorSpace(ColorSpace.get(ColorSpace.Named.SRGB)) }
        val pix = Array(n) { IntArray(w) }
        val outRow = IntArray(w)
        val columnPixels = IntArray(n)
        val linLut = FrameFusionMath.SRGB8_TO_LINEAR_LUT
        var basePrev = FloatArray(w)
        var baseCurr = FloatArray(w)
        var baseNext = FloatArray(w)
        val baseRowPixels = IntArray(w)

        fun fillBaseRow(row: Int, target: FloatArray) {
            base.getPixels(baseRowPixels, 0, w, 0, row, w, 1)
            for (x in 0 until w) {
                val p = baseRowPixels[x]
                val r = linLut[(p shr 16) and 0xFF]
                val g = linLut[(p shr 8) and 0xFF]
                val b = linLut[p and 0xFF]
                target[x] = 0.2126f * r + 0.7152f * g + 0.0722f * b
            }
        }
        fillBaseRow(0, basePrev)
        fillBaseRow(0, baseCurr)
        fillBaseRow(min(1, h - 1), baseNext)

        val mapX0 = IntArray(w)
        val mapX1 = IntArray(w)
        val mapTX = FloatArray(w)
        if (w > 1) {
            for (x in 0 until w) {
                val fx = x * (lw - 1).toFloat() / (w - 1)
                val x0 = fx.toInt().coerceIn(0, lw - 1)
                mapX0[x] = x0
                mapX1[x] = min(lw - 1, x0 + 1)
                mapTX[x] = fx - x0
            }
        }

        for (y in 0 until h) {
            for (i in 0 until n) {
                val sy = (y + shiftY[i]).coerceIn(0, h - 1)
                valid[i].bitmap.getPixels(pix[i], 0, w, 0, sy, w, 1)
            }
            val fyMap = if (h > 1) y * (lh - 1).toFloat() / (h - 1) else 0f
            val y0 = fyMap.toInt().coerceIn(0, lh - 1)
            val y1 = min(lh - 1, y0 + 1)
            val ty = fyMap - y0
            val row0 = y0 * lw
            val row1 = y1 * lw
            for (x in 0 until w) {
                for (i in 0 until n) {
                    val sx = if (shiftX[i] == 0) x else (x + shiftX[i]).coerceIn(0, w - 1)
                    columnPixels[i] = pix[i][sx]
                }
                val fusedY = FipFusionMath.fusePixel(
                    columnPixels, n, gain, center, normGamma, gateType, scratch
                )
                var fr = scratch[0]
                var fg = scratch[1]
                var fb = scratch[2]

                val xl = if (x > 0) x - 1 else x
                val xr = if (x < w - 1) x + 1 else x
                val baseLocal = (baseCurr[xl] + baseCurr[xr] + basePrev[x] + baseNext[x]) * 0.25f
                val detail = (baseCurr[x] - baseLocal) * 0.22f
                fr += detail
                fg += detail
                fb += detail
                val fy = FipToneMath.luminanceLinear(fr, fg, fb)

                val x0 = mapX0[x]
                val x1 = mapX1[x]
                val tx = mapTX[x]
                val top = smoothMap[row0 + x0] * (1f - tx) + smoothMap[row0 + x1] * tx
                val bottom = smoothMap[row1 + x0] * (1f - tx) + smoothMap[row1 + x1] * tx
                val localLog = top * (1f - ty) + bottom * ty
                val detailLog = (log2(fy.coerceAtLeast(EPS)) - localLog).coerceIn(-3f, 3f)
                val broadLog = (localLog - globalLog).coerceIn(-7f, 5f)
                val outLog = targetLog + detailLog * 0.60f + broadLog * 0.32f
                val mappedY = 2f.pow(outLog).coerceIn(0f, 4f)
                val scale = if (fy > 1e-6f) (mappedY / fy).coerceIn(0f, 16f) else 0f
                var lr = fr * scale
                var lg = fg * scale
                var lb = fb * scale

                lg *= wbGreenGain
                val warmth = params.warmth
                lr *= 1f + warmth
                lg *= 1f + warmth * 0.08f
                lb *= 1f - warmth * 0.85f

                var gr = FipToneMath.encodeUnit(FipToneMath.filmicShoulder(lr.coerceAtLeast(0f)))
                var gg = FipToneMath.encodeUnit(FipToneMath.filmicShoulder(lg.coerceAtLeast(0f)))
                var gb = FipToneMath.encodeUnit(FipToneMath.filmicShoulder(lb.coerceAtLeast(0f)))
                val gLum = FipToneMath.luminanceGamma(gr, gg, gb)
                val gTone = FipToneMath.toneCurve(
                    gLum, params.contrast, params.shadowLift, params.highlightTame
                )
                val toneRatio = if (gLum > 1e-4f) gTone / gLum else 1f
                gr = (gr * toneRatio).coerceIn(0f, 1f)
                gg = (gg * toneRatio).coerceIn(0f, 1f)
                gb = (gb * toneRatio).coerceIn(0f, 1f)

                val luma2 = FipToneMath.luminanceGamma(gr, gg, gb)
                val maxC = max(gr, max(gg, gb))
                val minC = min(gr, min(gg, gb))
                val sat = (maxC - minC).coerceIn(0f, 1f)
                val skin = ToneMath.skinMask(gr * 255f, gg * 255f, gb * 255f)
                val skyGreen = when {
                    gb > gr * 1.08f && gb > gg * 1.03f -> 0.65f
                    gg > gr * 1.05f && gg > gb * 1.03f -> 0.72f
                    else -> 1f
                }
                val vib = params.vibrance * (1f - sat) * skyGreen * (1f - 0.35f * skin)
                val factor = (1f + vib + params.saturation).coerceIn(0.6f, 1.8f)
                gr = (luma2 + (gr - luma2) * factor).coerceIn(0f, 1f)
                gg = (luma2 + (gg - luma2) * factor).coerceIn(0f, 1f)
                gb = (luma2 + (gb - luma2) * factor).coerceIn(0f, 1f)

                val ri = (gr * 255f + 0.5f).toInt().coerceIn(0, 255)
                val gi = (gg * 255f + 0.5f).toInt().coerceIn(0, 255)
                val bi = (gb * 255f + 0.5f).toInt().coerceIn(0, 255)
                outRow[x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
            out.setPixels(outRow, 0, w, 0, y, w, 1)

            val recycled = basePrev
            basePrev = baseCurr
            baseCurr = baseNext
            baseNext = recycled
            fillBaseRow(min(y + 2, h - 1), baseNext)
        }

        FipPostProcessor.apply(out, w, h, isoProfile, params)
        return out
    }

    private fun boxBlurHorizontal(src: FloatArray, dst: FloatArray, w: Int, h: Int, radius: Int) {
        val span = radius * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var sum = 0f
                for (k in -radius..radius) {
                    sum += src[row + (x + k).coerceIn(0, w - 1)]
                }
                dst[row + x] = sum / span
            }
        }
    }

    private fun boxBlurVertical(src: FloatArray, dst: FloatArray, w: Int, h: Int, radius: Int) {
        val span = radius * 2 + 1
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sum = 0f
                for (k in -radius..radius) {
                    sum += src[(y + k).coerceIn(0, h - 1) * w + x]
                }
                dst[y * w + x] = sum / span
            }
        }
    }
}
