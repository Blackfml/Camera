package br.com.camera.app.processing

import br.com.camera.app.model.FipStyle
import br.com.camera.app.model.SceneType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.random.Random

class FipEngineTest {

    @Test
    fun toneEncodeDecodeAndShoulderAreMonotonicAndBounded() {
        var prev = -1f
        for (i in 0..100) {
            val linear = i / 25f
            val shoulder = FipToneMath.filmicShoulder(linear)
            assertTrue(shoulder >= 0f && shoulder < 1.0001f)
            assertTrue(shoulder >= prev)
            prev = shoulder
        }
        assertEquals(FipToneMath.filmicShoulder(0.75f), FipToneMath.filmicShoulder(0.75f), 0.0001f)
        assertTrue(FipToneMath.filmicShoulder(0.8f) > FipToneMath.filmicShoulder(0.75f))
        for (i in 0..64) {
            val v = i / 64f
            val enc = FipToneMath.srgbEncode(v)
            assertTrue(enc in 0f..1f)
            assertEquals(v, FipToneMath.srgbDecode(enc), 0.02f)
        }
    }

    @Test
    fun bracketPlanIsAsymmetricAndUsesStepIndices() {
        val step = 1f / 3f
        val plan = FipBracketMath.plan(
            baseEvIndex = 0,
            evStep = step,
            meanLuma = 140f,
            crushedShadowsPct = 2f,
            scene = SceneType.BALANCED,
            clippedHighlightsPct = 0f
        )
        assertEquals(listOf(0f, -1.5f), plan.relativeOffsetsEv)
        assertEquals(0f, plan.highlightBiasEv, 0.0001f)
        val shadowIndex = (-1.5f / step).roundToInt()
        assertEquals(listOf(0, shadowIndex), plan.frameEvIndices)
        assertTrue(plan.frameEvIndices[1] < plan.frameEvIndices[0])
    }

    @Test
    fun bracketAddsFillForLowLightBacklightAndCrushedShadows() {
        val step = 1f / 3f
        val lowLight = FipBracketMath.plan(0, step, 80f, 2f, SceneType.LOW_LIGHT, 0f)
        assertEquals(listOf(0f, -1.5f, 0.7f), lowLight.relativeOffsetsEv)
        assertEquals(3, lowLight.frameEvIndices.size)

        val crushed = FipBracketMath.plan(0, step, 140f, 9f, SceneType.BALANCED, 0f)
        assertEquals(3, crushed.relativeOffsetsEv.size)

        val backlight = FipBracketMath.plan(0, step, 140f, 2f, SceneType.BACKLIGHT, 0f)
        assertEquals(3, backlight.relativeOffsetsEv.size)
        assertEquals(-0.35f, backlight.highlightBiasEv, 0.0001f)

        val disabled = FipBracketMath.plan(0, step, 60f, 10f, SceneType.LOW_LIGHT, 0f, fillEnabled = false)
        assertEquals(listOf(0f, -1.5f), disabled.relativeOffsetsEv)
        assertTrue(disabled.frameEvIndices.distinct().size == disabled.frameEvIndices.size)
    }

    @Test
    fun highlightBiasCoversHarshSunAndClippingRamp() {
        assertEquals(-0.45f, FipBracketMath.highlightBiasEv(SceneType.HARSH_SUN, 0f), 0.0001f)
        assertEquals(-0.35f, FipBracketMath.highlightBiasEv(SceneType.BACKLIGHT, 2f), 0.0001f)
        assertEquals(0f, FipBracketMath.highlightBiasEv(SceneType.BALANCED, 4f), 0.0001f)
        assertEquals(-0.40f, FipBracketMath.highlightBiasEv(SceneType.BALANCED, 12f), 0.001f)
        assertEquals(-0.50f, FipBracketMath.highlightBiasEv(SceneType.BALANCED, 20f), 0.001f)
        assertEquals(-0.50f, FipBracketMath.highlightBiasEv(SceneType.HARSH_SUN, 40f), 0.001f)
    }

    @Test
    fun isoProfilesIncreaseDenoiseAndReduceSharpening() {
        val low = FipIsoMath.profile(100)
        val mid = FipIsoMath.profile(800)
        val high = FipIsoMath.profile(6400)
        assertTrue(mid.chromaDenoise > low.chromaDenoise)
        assertTrue(high.chromaDenoise > mid.chromaDenoise)
        assertTrue(mid.lumaDenoise > low.lumaDenoise)
        assertTrue(high.lumaDenoise > mid.lumaDenoise)
        assertTrue(low.sharpness > mid.sharpness)
        assertTrue(mid.sharpness > high.sharpness)
        assertTrue(low.grain < mid.grain && mid.grain < high.grain)
        assertTrue(FipIsoMath.profile(400).chromaDenoise >= 0.25f)
        assertTrue(FipIsoMath.profile(400).lumaDenoise < 0.2f)
    }

    @Test
    fun styleParamsHaveExpectedDeltas() {
        val def = FipStyleTuning.params(FipStyle.DEFAULT)
        val rich = FipStyleTuning.params(FipStyle.RICH_CONTRAST)
        val warm = FipStyleTuning.params(FipStyle.WARM)
        val cool = FipStyleTuning.params(FipStyle.COOL)
        assertTrue(rich.contrast > def.contrast)
        assertTrue(rich.clarity > def.clarity)
        assertTrue(rich.sharpness > def.sharpness)
        assertTrue(warm.warmth > def.warmth)
        assertTrue(cool.warmth < def.warmth)
        assertTrue(def.vibrance < rich.vibrance)
    }

    @Test
    fun skinMaskIsContinuousAndSelective() {
        val skin = FipToneMath.skinMaskYCbCr(170f, 110f, 150f)
        assertTrue(skin > 0.4f)
        assertEquals(0f, FipToneMath.skinMaskYCbCr(20f, 110f, 150f), 0.0001f)
        assertEquals(0f, FipToneMath.skinMaskYCbCr(170f, 20f, 150f), 0.0001f)
        var prev = FipToneMath.skinMaskYCbCr(120f, 70f, 28f)
        var maxStep = 0f
        for (i in 1..255) {
            val cur = FipToneMath.skinMaskYCbCr(i.toFloat(), 105f, 145f)
            maxStep = maxOf(maxStep, abs(cur - prev))
            prev = cur
        }
        assertTrue(maxStep < 0.1f)
    }

    @Test
    fun contrastAndToneCurvesKeepEndpointsAndOrdering() {
        assertEquals(0f, FipToneMath.contrastCurve(0f, 0.2f), 0.0001f)
        assertEquals(1f, FipToneMath.contrastCurve(1f, 0.2f), 0.0001f)
        var prev = 0f
        for (i in 0..100) {
            val v = FipToneMath.contrastCurve(i / 100f, 0.2f)
            assertTrue(v >= prev - 0.0001f)
            prev = v
        }
        val def = FipStyleTuning.params(FipStyle.DEFAULT)
        prev = FipToneMath.toneCurve(0f, def.contrast, def.shadowLift, def.highlightTame)
        for (i in 1..100) {
            val cur = FipToneMath.toneCurve(i / 100f, def.contrast, def.shadowLift, def.highlightTame)
            assertTrue(cur >= prev - 0.001f)
            prev = cur
        }
    }

    @Test
    fun twoStageAlignmentRecoversSubpixelGridShiftAndFlatFallback() {
        val gw = 32
        val gh = 24
        val cgw = gw / 2
        val cgh = gh / 2
        val rng = Random(7)
        val refFine = FloatArray(gw * gh) { rng.nextFloat() }
        val dx = 2
        val dy = 2
        val movFine = FloatArray(gw * gh)
        for (y in 0 until gh) {
            for (x in 0 until gw) {
                val sy = (y - dy).coerceIn(0, gh - 1)
                val sx = (x - dx).coerceIn(0, gw - 1)
                movFine[y * gw + x] = refFine[sy * gw + sx]
            }
        }
        val refCoarse = FloatArray(cgw * cgh) { i ->
            val cy = i / cgw
            val cx = i % cgw
            refFine[(cy * 2) * gw + cx * 2]
        }
        val movCoarse = FloatArray(cgw * cgh) { i ->
            val cy = i / cgw
            val cx = i % cgw
            movFine[(cy * 2) * gw + cx * 2]
        }
        val (rx, ry) = FipAlignMath.estimateTwoStageShift(
            refCoarse, movCoarse, cgw, cgh, refFine, movFine, gw, gh, coarseMaxShift = 2
        )
        assertEquals(dx, rx)
        assertEquals(dy, ry)
        assertEquals(
            0 to 0,
            FipAlignMath.estimateTwoStageShift(
                FloatArray(cgw * cgh), FloatArray(cgw * cgh), cgw, cgh,
                FloatArray(gw * gh), FloatArray(gw * gh), gw, gh, coarseMaxShift = 2
            )
        )
    }

    @Test
    fun bracketTimeoutIsBoundedForBurstCapture() {
        assertTrue(BracketAe.TIMEOUT_MS in 250L..400L)
        assertFalse(BracketAe.settleDelayMs(4, 0) > BracketAe.TIMEOUT_MS)
    }

    @Test
    fun whiteWallStaysNeutralAndBright() {
        assertEquals(0f, FipStyleTuning.params(FipStyle.DEFAULT).warmth, 0.0001f)
        val white = ColorSpaceMath.srgbToLinear(240f / 255f)
        val globalLog = log2(white)
        val targetLog = log2(FipToneMath.targetGlobalMean(white))
        val mapped = FipToneMath.mappedLuminance(white, globalLog, globalLog, targetLog)
        val scaled = white * FipToneMath.shadowLimitedScale(white, mapped)
        val out = FloatArray(3)
        FipToneMath.filmicShoulderColor(scaled, scaled, scaled, out)
        val encoded = FipToneMath.encodeUnit(out[0]) * 255f
        assertEquals(out[0], out[1], 0.0001f)
        assertEquals(out[1], out[2], 0.0001f)
        assertTrue(encoded > 215f)
        assertTrue(encoded < 250f)
    }

    @Test
    fun contrastRangePreservedAndShadowGainBounded() {
        val mean = 0.25f
        val globalLog = log2(mean)
        val targetLog = log2(FipToneMath.targetGlobalMean(mean))
        fun encoded(linear: Float): Float {
            val mapped = FipToneMath.mappedLuminance(linear, globalLog, globalLog, targetLog)
            val scale = FipToneMath.shadowLimitedScale(linear, mapped)
            val out = FloatArray(3)
            FipToneMath.filmicShoulderColor(linear * scale, linear * scale, linear * scale, out)
            return FipToneMath.encodeUnit(out[0]) * 255f
        }
        val p5 = encoded(0.03f)
        val p95 = encoded(0.65f)
        assertTrue(p95 - p5 > 80f)
        assertTrue(p95 > 160f)
        assertTrue(p5 < 100f)
        assertTrue(FipToneMath.SHADOW_MAX_GAIN <= 3.0f)
        val darkScale = FipToneMath.shadowLimitedScale(0.002f, 0.02f)
        val brightScale = FipToneMath.shadowLimitedScale(0.05f, 0.2f)
        assertTrue(darkScale <= 1.6f)
        assertTrue(brightScale <= FipToneMath.SHADOW_MAX_GAIN + 0.0001f)
        for (fy in listOf(0.001f, 0.01f, 0.05f, 0.2f)) {
            assertTrue(FipToneMath.shadowLimitedScale(fy, 8f) <= FipToneMath.SHADOW_MAX_GAIN + 0.0001f)
        }
    }

    @Test
    fun wbGreenGainMovesMagentaTowardGreen() {
        assertTrue(FipToneMath.wbGreenGain(200f, 150f, 200f) > 1f)
        assertTrue(FipToneMath.wbGreenGain(100f, 180f, 100f) < 1f)
        assertEquals(1f, FipToneMath.wbGreenGain(120f, 120f, 120f), 0.0001f)
    }

    @Test
    fun filmicShoulderPreservesChannelRatios() {
        val out = FloatArray(3)
        FipToneMath.filmicShoulderColor(1.5f, 0.9f, 0.4f, out)
        assertTrue(FipToneMath.luminanceLinear(1.5f, 0.9f, 0.4f) > 0.75f)
        assertEquals(1.5f / 0.9f, out[0] / out[1], 0.001f)
        assertEquals(1.5f / 0.4f, out[0] / out[2], 0.001f)
    }

    @Test
    fun bracketPlanClampsDeduplicatesAndUsesRealExposure() {
        val step = 1f / 3f
        val clamped = FipBracketMath.plan(
            baseEvIndex = -3,
            evStep = step,
            meanLuma = 140f,
            crushedShadowsPct = 2f,
            scene = SceneType.BALANCED,
            clippedHighlightsPct = 0f,
            minEvIndex = -4,
            maxEvIndex = 4
        )
        assertEquals(listOf(-3, -4), clamped.frameEvIndices)

        val dedupFill = FipBracketMath.plan(
            baseEvIndex = 4,
            evStep = step,
            meanLuma = 80f,
            crushedShadowsPct = 2f,
            scene = SceneType.LOW_LIGHT,
            clippedHighlightsPct = 0f,
            minEvIndex = -4,
            maxEvIndex = 4
        )
        assertEquals(4, dedupFill.frameEvIndices.first())
        assertEquals(dedupFill.frameEvIndices.size, dedupFill.frameEvIndices.distinct().size)
        assertTrue(dedupFill.frameEvIndices.all { it in -4..4 })
        assertEquals(2, dedupFill.frameEvIndices.size)

        val sameExposure = FipBracketMath.relativeExposureEv(
            baseIso = 100,
            baseShutterSec = 1f / 100f,
            frameIso = 200,
            frameShutterSec = 1f / 200f,
            fallbackEv = -1.5f
        )
        assertEquals(0f, sameExposure, 0.0001f)
        val brighter = FipBracketMath.relativeExposureEv(
            baseIso = 100,
            baseShutterSec = 1f / 100f,
            frameIso = 100,
            frameShutterSec = 1f / 50f,
            fallbackEv = 0.7f
        )
        assertEquals(1f, brighter, 0.001f)
        val fallback = FipBracketMath.relativeExposureEv(
            baseIso = null,
            baseShutterSec = 1f / 100f,
            frameIso = 100,
            frameShutterSec = 1f / 200f,
            fallbackEv = -0.5f
        )
        assertEquals(-0.5f, fallback, 0.0001f)
    }
}
