package br.com.camera.app.processing

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class ExifExposure(
    val iso: Int? = null,
    val shutterSec: Float? = null
)

internal object ToneMath {
    const val GAMMA = 2.2f
    private const val SHOULDER_KNEE = 0.9f
    private const val SHOULDER_SPAN = 0.1f

    fun srgbToLinear(v: Float): Float = v.coerceIn(0f, 1f).pow(GAMMA)

    fun linearToGamma(v: Float): Float {
        if (v <= 0f) return 0f
        return v.pow(1f / GAMMA).coerceAtMost(1f)
    }

    fun softHighlightRollOff(linear: Float): Float {
        if (linear <= 0f) return 0f
        if (linear <= SHOULDER_KNEE) return linear
        return SHOULDER_KNEE + SHOULDER_SPAN *
            (1f - exp(-(linear - SHOULDER_KNEE) / SHOULDER_SPAN))
    }

    fun exposureChannel(normalized: Float, exposureEv: Float): Float {
        val linear = srgbToLinear(normalized)
        val gain = 2f.pow(exposureEv)
        return linearToGamma(softHighlightRollOff(linear * gain))
    }

    fun buildExposureLut(exposureEv: Float): IntArray =
        IntArray(256) { i ->
            (exposureChannel(i / 255f, exposureEv) * 255f).roundToInt().coerceIn(0, 255)
        }

    fun toneLuma(
        input: Float,
        contrast: Float,
        shadows: Float,
        highlights: Float,
        dehaze: Float,
        curveShadows: Float = 0f,
        curveMids: Float = 0f,
        curveHighlights: Float = 0f
    ): Float {
        var v = input.coerceIn(0f, 1f)

        val shadowLift = shadows * 0.36f
        v += shadowLift * (1f - v) * (1f - v) * v.coerceAtLeast(0.08f) * 2.1f

        val highlightRecover = highlights * 0.38f
        v += highlightRecover * v * v * (1f - v * 0.15f)
        v = v.coerceIn(0f, 1f)

        val contrastK = contrast * 0.85f
        if (abs(contrastK) > 0.005f) {
            val centered = v - 0.5f
            v = (v + contrastK * centered * (1f - 4f * centered * centered) * 1.45f)
                .coerceIn(0f, 1f)
        }

        val dh = dehaze.coerceIn(0f, 0.8f)
        if (dh > 0.005f) {
            val black = dh * 0.045f
            v = ((v - black) / (1f - black)).coerceIn(0f, 1f)
            val centered = v - 0.5f
            v = (v + dh * 0.26f * centered * (1f - 4f * centered * centered) * 1.45f)
                .coerceIn(0f, 1f)
        }

        if (abs(curveShadows) > 0.005f || abs(curveMids) > 0.005f || abs(curveHighlights) > 0.005f) {
            val n = v.coerceIn(0f, 1f)
            val oneMinus = 1f - n
            val lift = (curveShadows * oneMinus * oneMinus +
                curveMids * 4f * n * oneMinus +
                curveHighlights * n * n) * 0.22745f
            v = (v + lift).coerceIn(0f, 1f)
        }
        return v.coerceIn(0f, 1f)
    }

    fun applyLuminanceTone(
        r: Float,
        g: Float,
        b: Float,
        contrast: Float,
        shadows: Float,
        highlights: Float,
        dehaze: Float,
        curveShadows: Float = 0f,
        curveMids: Float = 0f,
        curveHighlights: Float = 0f
    ): FloatArray {
        val luma = 0.299f * r + 0.587f * g + 0.114f * b
        val mapped = toneLuma(
            luma.coerceIn(0f, 1f),
            contrast,
            shadows,
            highlights,
            dehaze,
            curveShadows,
            curveMids,
            curveHighlights
        )
        val out = FloatArray(3)
        if (luma > 1e-4f) {
            val scale = (mapped / luma).coerceIn(0.1f, 8f)
            out[0] = (r * scale).coerceIn(0f, 1f)
            out[1] = (g * scale).coerceIn(0f, 1f)
            out[2] = (b * scale).coerceIn(0f, 1f)
        } else {
            val delta = mapped - luma
            out[0] = (r + delta).coerceIn(0f, 1f)
            out[1] = (g + delta).coerceIn(0f, 1f)
            out[2] = (b + delta).coerceIn(0f, 1f)
        }
        return out
    }

    fun midtoneWeight(luma01: Float): Float {
        val n = luma01.coerceIn(0f, 1f)
        return (4f * n * (1f - n)).coerceIn(0f, 1f)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private const val SKIN_LUT_SIZE = 1024
    private const val SKIN_LUT_SCALE = SKIN_LUT_SIZE / 255f
    private val CR_MASK_LUT = FloatArray(SKIN_LUT_SIZE + 1) { i ->
        val x = i / SKIN_LUT_SCALE
        smoothstep(132f, 141f, x) * (1f - smoothstep(170f, 184f, x))
    }
    private val CB_MASK_LUT = FloatArray(SKIN_LUT_SIZE + 1) { i ->
        val x = i / SKIN_LUT_SCALE
        smoothstep(70f, 84f, x) * (1f - smoothstep(124f, 134f, x))
    }
    private val LUMA_MASK_LUT = FloatArray(SKIN_LUT_SIZE + 1) { i ->
        val x = i / SKIN_LUT_SCALE
        smoothstep(28f, 58f, x) * (1f - smoothstep(222f, 248f, x))
    }

    private fun skinLutIndex(v: Float): Int =
        (v.coerceIn(0f, 255f) * SKIN_LUT_SCALE).toInt().coerceIn(0, SKIN_LUT_SIZE)

    fun skinMask(r: Float, g: Float, b: Float): Float {
        val rc = r.coerceIn(0f, 255f)
        val gc = g.coerceIn(0f, 255f)
        val bc = b.coerceIn(0f, 255f)
        val y = 0.299f * rc + 0.587f * gc + 0.114f * bc
        val cb = 128f - 0.168736f * rc - 0.331264f * gc + 0.5f * bc
        val cr = 128f + 0.5f * rc - 0.418688f * gc - 0.081312f * bc
        return CR_MASK_LUT[skinLutIndex(cr)] *
            CB_MASK_LUT[skinLutIndex(cb)] *
            LUMA_MASK_LUT[skinLutIndex(y)]
    }

    fun skinMaskYCbCr(y255: Float, cb255: Float, cr255: Float): Float =
        CR_MASK_LUT[skinLutIndex(cr255)] *
            CB_MASK_LUT[skinLutIndex(cb255)] *
            LUMA_MASK_LUT[skinLutIndex(y255)]

    fun splitToneVector(hue: Float): FloatArray {
        val h = ((hue % 1f) + 1f) % 1f
        val r = kotlin.math.cos(2.0 * Math.PI * (h - 0f)).toFloat()
        val g = kotlin.math.cos(2.0 * Math.PI * (h - 0.33333334f)).toFloat()
        val b = kotlin.math.cos(2.0 * Math.PI * (h - 0.6666667f)).toFloat()
        val luma = 0.299f * r + 0.587f * g + 0.114f * b
        return floatArrayOf(r - luma, g - luma, b - luma)
    }

    fun applySplitTone(
        rf: Float,
        gf: Float,
        bf: Float,
        shadowHue: Float,
        shadowSat: Float,
        highlightHue: Float,
        highlightSat: Float
    ): FloatArray {
        val lumN = ((0.299f * rf + 0.587f * gf + 0.114f * bf) / 255f).coerceIn(0f, 1f)
        val shadowMask = (1f - lumN) * (1f - lumN)
        val highMask = lumN * lumN
        var r = rf
        var g = gf
        var b = bf
        if (abs(shadowSat) > 0.005f) {
            val vec = splitToneVector(shadowHue)
            val s = shadowSat * shadowMask * 70f
            r += vec[0] * s
            g += vec[1] * s
            b += vec[2] * s
        }
        if (abs(highlightSat) > 0.005f) {
            val vec = splitToneVector(highlightHue)
            val s = highlightSat * highMask * 70f
            r += vec[0] * s
            g += vec[1] * s
            b += vec[2] * s
        }
        return floatArrayOf(r, g, b)
    }
}

internal object ParallelRows {
    private const val MAX_WORKERS = 4
    private val executor = java.util.concurrent.Executors.newFixedThreadPool(MAX_WORKERS) { runnable ->
        Thread(runnable, "camera-rows").apply { isDaemon = true }
    }

    fun forEachBand(rows: Int, block: (band: Int, start: Int, end: Int) -> Unit) {
        if (rows <= 0) return
        val workers = minOf(MAX_WORKERS, rows)
        if (workers == 1) {
            block(0, 0, rows)
            return
        }
        val futures = ArrayList<java.util.concurrent.Future<*>>(workers)
        for (band in 0 until workers) {
            val start = band * rows / workers
            val end = (band + 1) * rows / workers
            futures += executor.submit { block(band, start, end) }
        }
        var failure: Throwable? = null
        for (future in futures) {
            try {
                future.get()
            } catch (e: java.util.concurrent.ExecutionException) {
                if (failure == null) failure = e.cause ?: e
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                if (failure == null) failure = e
            }
        }
        failure?.let { throw it }
    }
}

internal object IsoTuning {
    data class DenoiseProfile(
        val effectiveNoiseReduction: Float,
        val lumaBlend: Float,
        val chromaBlend: Float,
        val sharpnessScale: Float
    )

    data class RecipeTuning(
        val noiseReduction: Float,
        val sharpness: Float
    )

    fun parseRational(raw: String?): Float? {
        val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val token = s.substringBefore(',').substringBefore(';').trim()
        if (token.isEmpty()) return null
        return if ('/' in token) {
            val parts = token.split('/')
            val numerator = parts.getOrNull(0)?.trim()?.toFloatOrNull() ?: return null
            val denominator = parts.getOrNull(1)?.trim()?.toFloatOrNull() ?: return null
            if (denominator == 0f) null else numerator / denominator
        } else {
            token.toFloatOrNull()
        }
    }

    fun parseIso(raw: String?): Int? {
        val value = parseRational(raw) ?: return null
        if (value <= 0f) return null
        return value.roundToInt().takeIf { it > 0 }
    }

    fun denoiseProfile(
        iso: Int?,
        noiseReduction: Float,
        shutterSec: Float? = null,
        fromExtensionHdrNight: Boolean = false
    ): DenoiseProfile {
        val nr = noiseReduction.coerceIn(0f, 0.7f)
        val effective: Float
        val luma: Float
        val chroma: Float
        when {
            iso == null -> {
                val slowShutterBoost =
                    if (shutterSec != null && shutterSec in 0.0001f..0.04f) 0.08f else 0f
                effective = (nr + slowShutterBoost).coerceIn(0f, 0.75f)
                luma = (effective * 0.45f).coerceAtMost(0.32f)
                chroma = (effective * 1.25f).coerceAtMost(0.82f)
            }
            iso <= 200 -> {
                effective = (nr * 0.20f).coerceAtMost(0.05f)
                luma = effective * 0.25f
                chroma = effective * 0.80f
            }
            iso < 800 -> {
                val t = ((iso - 200) / 600f).coerceIn(0f, 1f)
                effective = (nr * 0.80f + 0.04f * t).coerceIn(0f, 0.4f)
                luma = effective * 0.45f
                chroma = (effective * 1.25f + 0.04f * t).coerceAtMost(0.70f)
            }
            else -> {
                val log = log2(iso / 800f).coerceIn(0f, 3f)
                val highNr = (0.28f + log * 0.11f).coerceAtMost(0.62f)
                effective = max(nr, highNr).coerceIn(0f, 0.75f)
                luma = (effective * 0.42f).coerceAtMost(0.30f)
                chroma = (effective * 1.45f + 0.10f).coerceAtMost(0.86f)
            }
        }
        val sharpScale = when {
            fromExtensionHdrNight -> 0.65f
            iso != null && iso <= 200 -> 1.12f
            iso != null && iso >= 800 -> 0.90f
            else -> 1f
        }
        return DenoiseProfile(effective, luma, chroma, sharpScale)
    }

    fun applyToRecipe(
        noiseReduction: Float,
        sharpness: Float,
        iso: Int?,
        shutterSec: Float? = null,
        fromExtensionHdrNight: Boolean = false
    ): RecipeTuning {
        var nr = noiseReduction.coerceIn(0f, 0.7f)
        var sh = sharpness.coerceIn(0f, 0.35f)
        when {
            iso != null && iso <= 200 -> {
                nr = (nr * 0.20f).coerceAtMost(0.05f)
                sh = (sh + 0.025f).coerceAtMost(0.35f)
            }
            iso != null && iso >= 800 -> {
                val log = log2(iso / 800f).coerceIn(0f, 3f)
                nr = (nr + 0.16f + log * 0.07f).coerceAtMost(0.7f)
                sh = sh.coerceAtMost(0.15f)
            }
            else -> {
                if (shutterSec != null && shutterSec in 0.0001f..0.04f) {
                    nr = (nr + 0.07f).coerceAtMost(0.7f)
                }
            }
        }
        if (fromExtensionHdrNight) {
            sh *= 0.78f
        }
        return RecipeTuning(nr.coerceIn(0f, 0.7f), sh.coerceIn(0f, 0.35f))
    }
}

internal object FrameFusionMath {
    const val LUT_STEPS = 8192
    private const val LUT_MAX_LINEAR = 2f

    internal val SRGB8_TO_LINEAR_LUT = FloatArray(256) { i -> srgbToLinear(i / 255f) }

    private fun hdrWeightFromLinearLuma(lumLin: Float): Float {
        val gamma = if (lumLin <= 0f) 0f
        else lumLin.pow(1f / ToneMath.GAMMA).coerceAtMost(1f)
        val well = 1f - max(0f, abs(gamma - 0.5f) * 1.6f)
        return well * well + 0.04f
    }

    private val HDR_WEIGHT_BY_LUMA = FloatArray(LUT_STEPS + 1) { i ->
        hdrWeightFromLinearLuma(i.toFloat() / LUT_STEPS)
    }

    private val SOFT_SRGB8_BY_LINEAR = IntArray(LUT_STEPS * 2 + 1) { i ->
        val linear = i.toFloat() / LUT_STEPS
        val srgb = linearToSrgb(ToneMath.softHighlightRollOff(linear).coerceIn(0f, 1f))
        (srgb * 255f + 0.5f).toInt().coerceIn(0, 255)
    }

    fun srgbToLinear(v: Float): Float = v.coerceIn(0f, 1f).pow(ToneMath.GAMMA)

    fun linearToSrgb(v: Float): Float {
        val clamped = v.coerceIn(0f, 1f)
        if (clamped <= 0f) return 0f
        return clamped.pow(1f / ToneMath.GAMMA).coerceIn(0f, 1f)
    }

    fun hdrWellExposedWeight(rLin: Float, gLin: Float, bLin: Float): Float {
        val lumLin = 0.2126f * rLin + 0.7152f * gLin + 0.0722f * bLin
        return hdrWeightFromLinearLuma(lumLin)
    }

    fun hdrWeightFromLinearLum(lumLin: Float): Float =
        HDR_WEIGHT_BY_LUMA[(lumLin.coerceIn(0f, 1f) * LUT_STEPS).roundToInt()]

    fun softHighlightSrgb8(linear: Float): Int {
        val idx = (linear.coerceIn(0f, LUT_MAX_LINEAR) * LUT_STEPS + 0.5f)
            .toInt().coerceIn(0, SOFT_SRGB8_BY_LINEAR.lastIndex)
        return SOFT_SRGB8_BY_LINEAR[idx]
    }

    fun nightMotionWeight(
        r: Float,
        g: Float,
        b: Float,
        refR: Float,
        refG: Float,
        refB: Float
    ): Float {
        val diff = (abs(r - refR) + abs(g - refG) + abs(b - refB)) / 3f
        return (1f / (1f + diff * 8f)).coerceAtLeast(0.08f)
    }

    fun weightedAverage(values: FloatArray, weights: FloatArray): Float {
        var sum = 0f
        var weightSum = 0f
        for (i in values.indices) {
            val w = weights.getOrElse(i) { 0f }
            sum += values[i] * w
            weightSum += w
        }
        return if (weightSum > 1e-6f) sum / weightSum else 0f
    }

    fun softHighlightClamp(linear: Float): Float {
        if (linear <= 0f) return 0f
        return ToneMath.softHighlightRollOff(linear).coerceIn(0f, 1f)
    }

    fun preserveMicroContrast(fusedLinear: Float, detail: Float, gain: Float = 0.35f): Float =
        (fusedLinear + detail * gain).coerceAtLeast(0f)
}

internal object BracketAe {
    const val TIMEOUT_MS = 350L

    fun settleDelayMs(targetEvIndex: Int, baseEvIndex: Int): Long =
        (140L + abs(targetEvIndex - baseEvIndex) * 16L).coerceIn(120L, 220L)
}

internal data class ManualExposurePair(val iso: Int, val shutterNs: Long)

internal object ManualExposureSolver {
    fun resolve(
        manualIso: Int?,
        manualShutterNs: Long?,
        isoRange: IntRange?,
        exposureRange: LongRange?,
        lastMeteredIso: Int?,
        lastMeteredShutterNs: Long?
    ): ManualExposurePair? {
        if (manualIso == null && manualShutterNs == null) return null
        var iso = manualIso ?: lastMeteredIso ?: isoRange?.let { (it.first + it.last) / 2 } ?: 100
        var shutter = manualShutterNs ?: lastMeteredShutterNs
            ?: exposureRange?.let { (it.first + it.last) / 2 } ?: 16_666_667L
        if (isoRange != null) iso = iso.coerceIn(isoRange.first, isoRange.last)
        if (exposureRange != null) shutter = shutter.coerceIn(exposureRange.first, exposureRange.last)
        return ManualExposurePair(iso, shutter)
    }
}

internal object ManualBracketExposure {
    fun scale(
        base: ManualExposurePair,
        deltaEv: Float,
        isoRange: IntRange?,
        exposureRangeNs: LongRange?
    ): ManualExposurePair {
        if (abs(deltaEv) < 0.0001f || base.iso <= 0 || base.shutterNs <= 0L) return base
        val factor = 2.0.pow(deltaEv.toDouble())
        var iso = base.iso.toDouble()
        var shutter = base.shutterNs.toDouble()
        val minIso = isoRange?.first?.toDouble() ?: 1.0
        val maxIso = isoRange?.last?.toDouble() ?: Int.MAX_VALUE.toDouble()
        val minShutter = exposureRangeNs?.first?.toDouble() ?: 1.0
        val maxShutter = exposureRangeNs?.last?.toDouble() ?: Long.MAX_VALUE.toDouble()

        if (factor > 1.0) {
            val neededShutter = shutter * factor
            if (neededShutter <= maxShutter) {
                shutter = neededShutter
            } else {
                shutter = maxShutter.coerceAtLeast(shutter)
                val remaining = factor / (shutter / base.shutterNs.toDouble())
                iso *= remaining
            }
            if (iso > maxIso) iso = maxIso
        } else {
            val neededIso = iso * factor
            if (neededIso >= minIso) {
                iso = neededIso
            } else {
                iso = minIso.coerceAtMost(iso)
                val remaining = factor / (iso / base.iso.toDouble())
                shutter *= remaining
            }
            if (shutter < minShutter) shutter = minShutter
        }

        iso = iso.coerceIn(minIso, maxIso)
        shutter = shutter.coerceIn(minShutter, maxShutter)
        return ManualExposurePair(
            iso = iso.roundToInt().coerceAtLeast(1),
            shutterNs = shutter.roundToLong().coerceAtLeast(1L)
        )
    }
}

internal data class KelvinGains(val red: Float, val green: Float, val blue: Float)

/** Plan black-body approximation converted to neutral RGB correction gains. */
internal object KelvinWhiteBalance {
    fun gains(kelvin: Int): KelvinGains {
        val temp = kelvin.coerceIn(2000, 9000) / 100f
        val r = if (temp <= 66f) 255f else 329.698727446f * Math.pow((temp - 60f).toDouble(), -0.1332047592).toFloat()
        val g = if (temp <= 66f) {
            (99.4708025861f * kotlin.math.ln(temp.toDouble()) - 161.1195681661).toFloat()
        } else {
            288.1221695283f * Math.pow((temp - 60f).toDouble(), -0.0755148492).toFloat()
        }
        val b = if (temp >= 66f) 255f
        else if (temp <= 19f) 0f
        else (138.5177312231f * kotlin.math.ln((temp - 10f).toDouble()) - 305.0447927307).toFloat()

        val rc = r.coerceIn(70f, 255f)
        val gc = g.coerceIn(70f, 255f)
        val bc = b.coerceIn(25f, 255f)
        return KelvinGains(
            red = (gc / rc).coerceIn(0.35f, 3.2f),
            green = 1f,
            blue = (gc / bc).coerceIn(0.35f, 3.2f)
        )
    }
}
