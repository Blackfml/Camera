package br.com.camera.app.processing

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.Segmenter
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Portrait mode software bokeh: ML Kit Selfie Segmentation isolates the subject
 * and a fast two-pass box blur replaces the background, creating DSLR-style depth
 * of field. FX strength goes from 0 (off) up to 16 (strong blur). Runs 100% offline
 * (bundled model). Falls back to a soft center-subject ellipse if segmentation fails.
 */
object PortraitBlurProcessor {

    private class MaskData(val width: Int, val height: Int, val confidence: FloatArray)
    private class MaskEntry(val mask: MaskData?)

    // Small identity-keyed cache keeps up to 3 masks for rapid FX changes without holding bitmaps.
    private val maskCache = java.util.WeakHashMap<Bitmap, MaskEntry>()
    private val inferenceLock = Any()

    private fun cachedMask(bitmap: Bitmap): MaskData? = synchronized(maskCache) {
        maskCache[bitmap]?.mask
    }

    private fun storeMask(bitmap: Bitmap, mask: MaskData?) = synchronized(maskCache) {
        if (maskCache.size >= 3) {
            val iterator = maskCache.entries.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }
        maskCache[bitmap] = MaskEntry(mask)
    }

    private val segmenter: Segmenter by lazy {
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .enableRawSizeMask()
            .build()
        Segmentation.getClient(options)
    }

    fun detectFaceCount(bitmap: Bitmap, maxFaces: Int = 5): Int {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return 0
        return runCatching {
            val maxDim = max(bitmap.width, bitmap.height)
            val scale = min(1f, 640f / maxDim)
            val sw = ((bitmap.width * scale).roundToInt().coerceAtLeast(32) and -2)
            val sh = ((bitmap.height * scale).roundToInt().coerceAtLeast(32) and -2)
            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, sw, sh, true) else bitmap
            var rgb565: Bitmap? = null
            try {
                rgb565 = if (scaled.config == Bitmap.Config.RGB_565) {
                    scaled
                } else {
                    scaled.copy(Bitmap.Config.RGB_565, false)
                }
                if (rgb565 == null || rgb565.width < 1 || rgb565.height < 1) return@runCatching 0
                val count = maxFaces.coerceAtLeast(1)
                val detector = android.media.FaceDetector(rgb565.width, rgb565.height, count)
                val faces = arrayOfNulls<android.media.FaceDetector.Face>(count)
                detector.findFaces(rgb565, faces).coerceIn(0, faces.size)
            } finally {
                if (rgb565 != null && rgb565 !== scaled && !rgb565.isRecycled) rgb565.recycle()
                if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
            }
        }.getOrDefault(0)
    }

    fun apply(
        bitmap: Bitmap,
        fx: Int,
        faceCount: Int = 0,
        onFallback: (() -> Unit)? = null
    ): Bitmap {
        val strength = fx.coerceIn(0, 16)
        val w = bitmap.width
        val h = bitmap.height
        if (strength <= 0 || w < 16 || h < 16) return bitmap

        val mask = obtainMask(bitmap)
        if (mask == null && faceCount <= 0) {
            // Never fake bokeh without a detected face: keep the original and warn discreetly.
            onFallback?.invoke()
            return bitmap
        }

        // Blur the background at reduced resolution, then upscale (fast + creamy bokeh)
        val scale = min(1f, 480f / max(w, h))
        val sw = (w * scale).roundToInt().coerceAtLeast(8)
        val sh = (h * scale).roundToInt().coerceAtLeast(8)
        val small = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        val blurRadius = (0.8f + strength * 0.42f).roundToInt().coerceIn(1, 24)
        val blurredSmall = boxBlur(small, blurRadius)
        small.recycle()
        val blurredFull = Bitmap.createScaledBitmap(blurredSmall, w, h, true)
        blurredSmall.recycle()

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val srcRow = IntArray(w)
        val blurRow = IntArray(w)
        val outRow = IntArray(w)

        if (mask != null) {
            val mw = mask.width
            val mh = mask.height
            val conf = mask.confidence
            val x0 = IntArray(w)
            val x1 = IntArray(w)
            val wx = FloatArray(w)
            for (x in 0 until w) {
                val fxPos = ((x + 0.5f) * mw / w - 0.5f).coerceIn(0f, (mw - 1).toFloat())
                val ix = fxPos.toInt()
                x0[x] = ix
                x1[x] = min(ix + 1, mw - 1)
                wx[x] = fxPos - ix
            }
            for (y in 0 until h) {
                bitmap.getPixels(srcRow, 0, w, 0, y, w, 1)
                blurredFull.getPixels(blurRow, 0, w, 0, y, w, 1)
                val fyPos = ((y + 0.5f) * mh / h - 0.5f).coerceIn(0f, (mh - 1).toFloat())
                val iy = fyPos.toInt()
                val iy1 = min(iy + 1, mh - 1)
                val wy = fyPos - iy
                val rowA = iy * mw
                val rowB = iy1 * mw
                val wyA = 1f - wy
                for (x in 0 until w) {
                    val a = x0[x]
                    val b = x1[x]
                    val wxb = wx[x]
                    val wxa = 1f - wxb
                    val c = (conf[rowA + a] * wxa + conf[rowA + b] * wxb) * wyA +
                        (conf[rowB + a] * wxa + conf[rowB + b] * wxb) * wy
                    // Smoothstep feather between foreground (keep sharp) and background (blur)
                    val t = ((c - 0.25f) / 0.45f).coerceIn(0f, 1f)
                    val keep = t * t * (3f - 2f * t)
                    if (keep >= 0.995f) {
                        outRow[x] = srcRow[x]
                    } else if (keep <= 0.005f) {
                        outRow[x] = blurRow[x]
                    } else {
                        val s = srcRow[x]
                        val b2 = blurRow[x]
                        val inv = 1f - keep
                        val r = (((s shr 16) and 0xFF) * keep + ((b2 shr 16) and 0xFF) * inv + 0.5f).toInt()
                        val g = (((s shr 8) and 0xFF) * keep + ((b2 shr 8) and 0xFF) * inv + 0.5f).toInt()
                        val bl = ((s and 0xFF) * keep + (b2 and 0xFF) * inv + 0.5f).toInt()
                        outRow[x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
                    }
                }
                out.setPixels(outRow, 0, w, 0, y, w, 1)
            }
        } else {
            // Fallback: soft portrait ellipse (keeps the centered subject sharp)
            val cx = w * 0.5f
            val cy = h * 0.46f
            val rx = w * 0.44f
            val ry = h * 0.54f
            val invRx2 = 1f / (rx * rx)
            val invRy2 = 1f / (ry * ry)
            for (y in 0 until h) {
                bitmap.getPixels(srcRow, 0, w, 0, y, w, 1)
                blurredFull.getPixels(blurRow, 0, w, 0, y, w, 1)
                val dy = y - cy
                val dy2 = dy * dy * invRy2
                for (x in 0 until w) {
                    val dx = x - cx
                    val d2 = dx * dx * invRx2 + dy2
                    val t = ((1f - sqrt(d2) - 0.72f) / 0.28f).coerceIn(0f, 1f)
                    val keep = t * t * (3f - 2f * t)
                    if (keep >= 0.995f) {
                        outRow[x] = srcRow[x]
                    } else if (keep <= 0.005f) {
                        outRow[x] = blurRow[x]
                    } else {
                        val s = srcRow[x]
                        val b2 = blurRow[x]
                        val inv = 1f - keep
                        val r = (((s shr 16) and 0xFF) * keep + ((b2 shr 16) and 0xFF) * inv + 0.5f).toInt()
                        val g = (((s shr 8) and 0xFF) * keep + ((b2 shr 8) and 0xFF) * inv + 0.5f).toInt()
                        val bl = ((s and 0xFF) * keep + (b2 and 0xFF) * inv + 0.5f).toInt()
                        outRow[x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
                    }
                }
                out.setPixels(outRow, 0, w, 0, y, w, 1)
            }
        }

        blurredFull.recycle()
        return out
    }

    private fun obtainMask(source: Bitmap): MaskData? {
        cachedMask(source)?.let { return it }
        synchronized(inferenceLock) {
            cachedMask(source)?.let { return it }
            var inputSmall: Bitmap? = null
            val mask = try {
                val maxDim = max(source.width, source.height)
                val scale = min(1f, 512f / maxDim.coerceAtLeast(1))
                val smallInput: Bitmap = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        source,
                        (source.width * scale).roundToInt().coerceAtLeast(8),
                        (source.height * scale).roundToInt().coerceAtLeast(8),
                        true
                    )
                } else {
                    source
                }
                inputSmall = smallInput
                val input = InputImage.fromBitmap(smallInput, 0)
                val result = Tasks.await(segmenter.process(input), 4, TimeUnit.SECONDS)
                val mw = result.width
                val mh = result.height
                val buffer = result.buffer
                buffer.rewind()
                val conf = FloatArray(mw * mh)
                var maxConf = 0f
                for (i in conf.indices) {
                    val v = buffer.float
                    conf[i] = v
                    if (v > maxConf) maxConf = v
                }
                if (maxConf < 0.25f) null else MaskData(mw, mh, conf)
            } catch (_: Throwable) {
                null
            } finally {
                val tmp = inputSmall
                if (tmp != null && tmp !== source) tmp.recycle()
            }
            storeMask(source, mask)
            return mask
        }
    }

    /** Fast RGB box blur with 2 iterations for smooth, creamy background bokeh. */
    private fun boxBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        var pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val temp = IntArray(w * h)
        val r = radius.coerceIn(1, 24)
        repeat(2) {
            horizontalBlur(pixels, temp, w, h, r)
            verticalBlur(temp, pixels, w, h, r)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun horizontalBlur(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val window = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (i in -r..r) {
                val p = src[row + i.coerceIn(0, w - 1)]
                sumR += (p shr 16) and 0xFF
                sumG += (p shr 8) and 0xFF
                sumB += p and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = (0xFF shl 24) or
                    ((sumR / window) shl 16) or
                    ((sumG / window) shl 8) or
                    (sumB / window)
                val outP = src[row + (x - r).coerceIn(0, w - 1)]
                val inP = src[row + (x + r + 1).coerceIn(0, w - 1)]
                sumR += ((inP shr 16) and 0xFF) - ((outP shr 16) and 0xFF)
                sumG += ((inP shr 8) and 0xFF) - ((outP shr 8) and 0xFF)
                sumB += (inP and 0xFF) - (outP and 0xFF)
            }
        }
    }

    private fun verticalBlur(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val window = 2 * r + 1
        val sumR = IntArray(w)
        val sumG = IntArray(w)
        val sumB = IntArray(w)
        for (y in -r..r) {
            val row = y.coerceIn(0, h - 1) * w
            for (x in 0 until w) {
                val p = src[row + x]
                sumR[x] += (p shr 16) and 0xFF
                sumG[x] += (p shr 8) and 0xFF
                sumB[x] += p and 0xFF
            }
        }
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                dst[row + x] = (0xFF shl 24) or
                    ((sumR[x] / window) shl 16) or
                    ((sumG[x] / window) shl 8) or
                    (sumB[x] / window)
            }
            val outRow = (y - r).coerceIn(0, h - 1) * w
            val inRow = (y + r + 1).coerceIn(0, h - 1) * w
            for (x in 0 until w) {
                val outP = src[outRow + x]
                val inP = src[inRow + x]
                sumR[x] += ((inP shr 16) and 0xFF) - ((outP shr 16) and 0xFF)
                sumG[x] += ((inP shr 8) and 0xFF) - ((outP shr 8) and 0xFF)
                sumB[x] += (inP and 0xFF) - (outP and 0xFF)
            }
        }
    }
}
