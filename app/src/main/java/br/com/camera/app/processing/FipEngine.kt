package br.com.camera.app.processing

import android.graphics.Bitmap
import br.com.camera.app.model.FipStyle
import br.com.camera.app.model.SceneType
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

data class FipFrame(
    val bitmap: Bitmap,
    val exposureEv: Float = 0f
)

data class FipBracketPlan(
    val highlightBiasEv: Float,
    val relativeOffsetsEv: List<Float>,
    val frameEvIndices: List<Int>
)

internal object FipBracketMath {
    const val BASE_EV = 0f
    const val SHADOW_EV = -1.5f
    const val FILL_EV = 0.7f

    fun highlightBiasEv(scene: SceneType, clippedHighlightsPct: Float): Float {
        var bias = when (scene) {
            SceneType.HARSH_SUN -> -0.45f
            SceneType.BACKLIGHT -> -0.35f
            else -> 0f
        }
        if (clippedHighlightsPct > 4f) {
            val t = ((clippedHighlightsPct - 4f) / 16f).coerceIn(0f, 1f)
            val clippedBias = -0.30f - 0.20f * t
            if (clippedBias < bias) bias = clippedBias
        }
        return bias
    }

    fun needsFill(meanLuma: Float, crushedShadowsPct: Float, scene: SceneType): Boolean =
        meanLuma < 115f ||
            crushedShadowsPct > 6f ||
            scene == SceneType.LOW_LIGHT ||
            scene == SceneType.BACKLIGHT

    fun plan(
        baseEvIndex: Int,
        evStep: Float,
        meanLuma: Float,
        crushedShadowsPct: Float,
        scene: SceneType,
        clippedHighlightsPct: Float,
        fillEnabled: Boolean = true
    ): FipBracketPlan {
        val step = if (evStep > 0f) evStep else 1f / 3f
        val bias = highlightBiasEv(scene, clippedHighlightsPct)
        val offsets = buildList {
            add(BASE_EV)
            add(SHADOW_EV)
            if (fillEnabled && needsFill(meanLuma, crushedShadowsPct, scene)) add(FILL_EV)
        }
        val baseIndex = baseEvIndex + (bias / step).roundToInt()
        val pairs = offsets
            .map { it to baseIndex + (it / step).roundToInt() }
            .distinctBy { it.second }
        return FipBracketPlan(
            highlightBiasEv = bias,
            relativeOffsetsEv = pairs.map { it.first },
            frameEvIndices = pairs.map { it.second }
        )
    }
}

internal object FipToneMath {
    const val GAMMA = 2.2f
    private const val ENCODE_LUT_SIZE = 4096

    private val ENCODE_LUT = FloatArray(ENCODE_LUT_SIZE + 1) { i ->
        (i.toFloat() / ENCODE_LUT_SIZE).pow(1f / GAMMA)
    }

    fun srgbDecode(v: Float): Float = v.coerceIn(0f, 1f).pow(GAMMA)

    fun srgbEncode(v: Float): Float {
        if (v <= 0f) return 0f
        if (v >= 1f) return 1f
        return ENCODE_LUT[(v * ENCODE_LUT_SIZE).roundToInt().coerceIn(0, ENCODE_LUT_SIZE)]
    }

    fun encodeUnit(linear: Float): Float {
        if (linear <= 0f) return 0f
        if (linear >= 1f) return 1f
        val pos = linear * ENCODE_LUT_SIZE
        val i0 = pos.toInt().coerceIn(0, ENCODE_LUT_SIZE - 1)
        val frac = pos - i0
        return ENCODE_LUT[i0] + (ENCODE_LUT[i0 + 1] - ENCODE_LUT[i0]) * frac
    }

    fun filmicShoulder(linear: Float, knee: Float = 0.75f): Float {
        if (linear <= 0f) return 0f
        if (linear <= knee) return linear
        val span = (1f - knee).coerceAtLeast(0.01f)
        return knee + span * (1f - exp(-(linear - knee) / span))
    }

    fun contrastCurve(v: Float, contrast: Float): Float {
        val x = v.coerceIn(0f, 1f)
        val c = x - 0.5f
        return (x + contrast * c * (1f - 4f * c * c) * 0.75f).coerceIn(0f, 1f)
    }

    fun toneCurve(v: Float, contrast: Float, shadowLift: Float, highlightTame: Float): Float {
        var x = v.coerceIn(0f, 1f)
        val c = x - 0.5f
        x += contrast * c * (1f - 4f * c * c) * 0.75f
        x += shadowLift * 4f * x * (1f - x) * (1f - x)
        x -= highlightTame * 4f * x * x * (1f - x)
        return x.coerceIn(0f, 1f)
    }

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun skinMaskYCbCr(y255: Float, cb255: Float, cr255: Float): Float {
        val crMask = smoothstep(132f, 141f, cr255) * (1f - smoothstep(170f, 184f, cr255))
        val cbMask = smoothstep(70f, 84f, cb255) * (1f - smoothstep(124f, 134f, cb255))
        val lumaMask = smoothstep(28f, 58f, y255) * (1f - smoothstep(222f, 248f, y255))
        return crMask * cbMask * lumaMask
    }

    fun luminanceLinear(r: Float, g: Float, b: Float): Float =
        0.2126f * r + 0.7152f * g + 0.0722f * b

    fun luminanceGamma(r: Float, g: Float, b: Float): Float =
        0.2126f * r + 0.7152f * g + 0.0722f * b
}

internal data class FipStyleParams(
    val contrast: Float,
    val shadowLift: Float,
    val highlightTame: Float,
    val vibrance: Float,
    val saturation: Float,
    val warmth: Float,
    val clarity: Float,
    val sharpness: Float
)

internal object FipStyleTuning {
    fun params(style: FipStyle): FipStyleParams = when (style) {
        FipStyle.DEFAULT -> FipStyleParams(
            contrast = 0.06f, shadowLift = 0.015f, highlightTame = 0.015f,
            vibrance = 0.05f, saturation = 0f, warmth = 0.012f,
            clarity = 1f, sharpness = 1f
        )
        FipStyle.RICH_CONTRAST -> FipStyleParams(
            contrast = 0.20f, shadowLift = -0.010f, highlightTame = 0.035f,
            vibrance = 0.09f, saturation = 0.035f, warmth = 0.004f,
            clarity = 1.35f, sharpness = 1.10f
        )
        FipStyle.WARM -> FipStyleParams(
            contrast = 0.06f, shadowLift = 0.012f, highlightTame = 0.012f,
            vibrance = 0.055f, saturation = 0.015f, warmth = 0.035f,
            clarity = 1f, sharpness = 1f
        )
        FipStyle.COOL -> FipStyleParams(
            contrast = 0.075f, shadowLift = 0.010f, highlightTame = 0.015f,
            vibrance = 0.045f, saturation = 0.005f, warmth = -0.030f,
            clarity = 1f, sharpness = 1f
        )
    }
}

internal object FipIsoMath {
    data class FipIsoProfile(
        val lumaDenoise: Float,
        val chromaDenoise: Float,
        val sharpness: Float,
        val clarity: Float,
        val grain: Float,
        val sharpenCoring: Float
    )

    fun profile(iso: Int?, shutterSec: Float? = null): FipIsoProfile {
        val value = iso?.coerceAtLeast(50) ?: 160
        val base = when {
            value <= 200 -> FipIsoProfile(
                lumaDenoise = 0.04f,
                chromaDenoise = 0.12f,
                sharpness = 0.40f,
                clarity = 0.16f,
                grain = 0.0025f,
                sharpenCoring = 0.004f
            )
            value <= 800 -> {
                val t = ((value - 200) / 600f).coerceIn(0f, 1f)
                FipIsoProfile(
                    lumaDenoise = 0.04f + 0.24f * t,
                    chromaDenoise = 0.12f + 0.56f * t,
                    sharpness = 0.40f - 0.16f * t,
                    clarity = 0.16f - 0.03f * t,
                    grain = 0.0025f + 0.0135f * t,
                    sharpenCoring = 0.004f + 0.008f * t
                )
            }
            else -> {
                val t = (log2(value / 800f) / 1.3f).coerceIn(0f, 1f)
                FipIsoProfile(
                    lumaDenoise = 0.28f + 0.20f * t,
                    chromaDenoise = 0.68f + 0.17f * t,
                    sharpness = 0.24f - 0.12f * t,
                    clarity = 0.13f - 0.05f * t,
                    grain = 0.016f + 0.020f * t,
                    sharpenCoring = 0.012f + 0.010f * t
                )
            }
        }
        val slowShutter = shutterSec != null && shutterSec in 0.0001f..0.02f
        return if (slowShutter && value > 800) {
            base.copy(
                lumaDenoise = (base.lumaDenoise - 0.04f).coerceAtLeast(0.2f),
                sharpness = (base.sharpness + 0.02f).coerceAtMost(0.4f)
            )
        } else {
            base
        }
    }
}

internal object FipAlignMath {
    fun estimateTwoStageShift(
        refCoarse: FloatArray,
        movCoarse: FloatArray,
        cgw: Int,
        cgh: Int,
        refFine: FloatArray,
        movFine: FloatArray,
        gw: Int,
        gh: Int,
        coarseMaxShift: Int,
        refineRadius: Int = 2
    ): Pair<Int, Int> {
        val first = FrameAligner.estimateShift(refCoarse, movCoarse, cgw, cgh, coarseMaxShift)
        val centerX = first.first * 2
        val centerY = first.second * 2
        var bestX = centerX
        var bestY = centerY
        var bestScore = Float.MAX_VALUE
        for (dy in centerY - refineRadius..centerY + refineRadius) {
            for (dx in centerX - refineRadius..centerX + refineRadius) {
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
                        sad += abs(refFine[refRow + x] - movFine[movRow + xx])
                        count++
                    }
                }
                if (count == 0) continue
                val tie = (abs(dx - centerX) + abs(dy - centerY)) * 1e-7f
                val score = sad / count + tie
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

object FipEngine {
    fun process(
        frames: List<FipFrame>,
        style: FipStyle = FipStyle.DEFAULT,
        iso: Int? = null,
        shutterSec: Float? = null
    ): Bitmap = FipRenderer.render(frames, style, iso, shutterSec)
}
