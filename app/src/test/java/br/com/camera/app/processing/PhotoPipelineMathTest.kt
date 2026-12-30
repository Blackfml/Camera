package br.com.camera.app.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class PhotoPipelineMathTest {

    @Test
    fun exposureLutIsMonotonicAndRollsOffHighlights() {
        val lut = ToneMath.buildExposureLut(0f)
        assertTrue(lut.indices.drop(1).all { lut[it] >= lut[it - 1] })
        assertEquals(0, lut[0])
        assertTrue(lut[255] in 248..254)

        val boosted = ToneMath.exposureChannel(0.75f, 2f)
        assertTrue(boosted < 1f)
        assertTrue(ToneMath.softHighlightRollOff(4f) <= 1f)
    }

    @Test
    fun isoProfileRaisesDenoiseAndLowersSharpeningAtHighIso() {
        val low = IsoTuning.denoiseProfile(iso = 100, noiseReduction = 0.2f)
        val high = IsoTuning.denoiseProfile(iso = 6400, noiseReduction = 0.2f)
        assertTrue(high.lumaBlend > low.lumaBlend)
        assertTrue(high.chromaBlend > low.chromaBlend)
        assertTrue(high.sharpnessScale < low.sharpnessScale)
        assertTrue(IsoTuning.denoiseProfile(iso = 800, noiseReduction = 0.2f, fromExtensionHdrNight = true).sharpnessScale < high.sharpnessScale)
    }

    @Test
    fun manualExposureSolverKeepsKnownHalfAndClampsRanges() {
        val pair = ManualExposureSolver.resolve(
            manualIso = 400,
            manualShutterNs = null,
            isoRange = 100..1600,
            exposureRange = 1_000_000L..100_000_000L,
            lastMeteredIso = 200,
            lastMeteredShutterNs = 20_000_000L
        )
        assertNotNull(pair)
        assertEquals(400, pair!!.iso)
        assertEquals(20_000_000L, pair.shutterNs)

        val clamped = ManualExposureSolver.resolve(
            manualIso = 12800,
            manualShutterNs = 1L,
            isoRange = 100..1600,
            exposureRange = 1_000_000L..100_000_000L,
            lastMeteredIso = null,
            lastMeteredShutterNs = null
        )
        assertEquals(1600, clamped!!.iso)
        assertEquals(1_000_000L, clamped.shutterNs)
    }

    @Test
    fun manualBracketExposureScalesShutterThenIsoWithinRanges() {
        val base = ManualExposurePair(iso = 200, shutterNs = 40_000_000L)
        val bright = ManualBracketExposure.scale(
            base = base,
            deltaEv = 2f,
            isoRange = 100..1600,
            exposureRangeNs = 1_000_000L..80_000_000L
        )
        assertEquals(400, bright.iso)
        assertEquals(80_000_000L, bright.shutterNs)

        val unchanged = ManualBracketExposure.scale(
            base = base,
            deltaEv = 0f,
            isoRange = 100..1600,
            exposureRangeNs = 1_000_000L..80_000_000L
        )
        assertEquals(base, unchanged)
    }

    @Test
    fun manualBracketExposureLowersIsoBeforeShutterOnDarkBrackets() {
        val base = ManualExposurePair(iso = 800, shutterNs = 20_000_000L)
        val oneStopDown = ManualBracketExposure.scale(
            base = base,
            deltaEv = -1f,
            isoRange = 100..3200,
            exposureRangeNs = 1_000_000L..100_000_000L
        )
        assertEquals(400, oneStopDown.iso)
        assertEquals(20_000_000L, oneStopDown.shutterNs)

        val threeStopsDown = ManualBracketExposure.scale(
            base = ManualExposurePair(iso = 400, shutterNs = 20_000_000L),
            deltaEv = -3f,
            isoRange = 100..3200,
            exposureRangeNs = 1_000_000L..100_000_000L
        )
        assertEquals(100, threeStopsDown.iso)
        assertEquals(10_000_000L, threeStopsDown.shutterNs)
    }

    @Test
    fun manualBracketExposureClampsAtSensorRangeLimits() {
        val dark = ManualBracketExposure.scale(
            base = ManualExposurePair(iso = 100, shutterNs = 20_000_000L),
            deltaEv = -2f,
            isoRange = 100..3200,
            exposureRangeNs = 10_000_000L..100_000_000L
        )
        assertEquals(100, dark.iso)
        assertEquals(10_000_000L, dark.shutterNs)

        val bright = ManualBracketExposure.scale(
            base = ManualExposurePair(iso = 3200, shutterNs = 80_000_000L),
            deltaEv = 2f,
            isoRange = 100..3200,
            exposureRangeNs = 1_000_000L..100_000_000L
        )
        assertEquals(3200, bright.iso)
        assertEquals(100_000_000L, bright.shutterNs)
    }

    @Test
    fun kelvinGainsCorrectionIsOppositeWarmAndCool() {
        val warm = KelvinWhiteBalance.gains(2500)
        val cool = KelvinWhiteBalance.gains(8000)
        assertTrue(warm.red < warm.blue)
        assertTrue(cool.red > cool.blue)
        assertTrue(warm.red in 0.35f..3.2f && warm.blue in 0.35f..3.2f)
    }

    @Test
    fun videoStatusGateThrottlesAndUsesAudioDeadband() {
        val gate = VideoStatusUiGate()
        assertNotNull(gate.offer(1000L, 0L, false, 0f))
        assertEquals(null, gate.offer(1050L, 150_000_000L, false, 0f))
        assertEquals(null, gate.offer(1150L, 150_000_000L, false, 0f))
        assertEquals(1000L, gate.offer(1200L, 1_100_000_000L, false, 0f)?.elapsedMs)
        assertNotNull(gate.offer(1400L, 1_100_000_000L, true, -20f))
        assertEquals(null, gate.offer(1600L, 1_100_000_000L, true, -21f))
        assertEquals(null, gate.offer(1800L, 1_100_000_000L, true, -25f))
        assertEquals(-25f, gate.offer(1900L, 1_100_000_000L, true, -25f)?.audioDb)
    }

    @Test
    fun fusionLutsMatchDirectMath() {
        for (v in listOf(0f, 0.08f, 0.25f, 0.5f, 0.75f, 1f)) {
            val byte = (v * 255f).roundToInt()
            assertEquals(
                FrameFusionMath.srgbToLinear(v),
                FrameFusionMath.SRGB8_TO_LINEAR_LUT[byte],
                0.002f
            )
        }
        val r = 0.4f
        val g = 0.55f
        val b = 0.7f
        val lumLin = 0.2126f * r + 0.7152f * g + 0.0722f * b
        assertEquals(
            FrameFusionMath.hdrWellExposedWeight(r, g, b),
            FrameFusionMath.hdrWeightFromLinearLum(lumLin),
            0.002f
        )
        for (linear in listOf(0f, 0.05f, 0.4f, 0.9f, 1f, 1.2f, 2f)) {
            val direct = (
                FrameFusionMath.linearToSrgb(FrameFusionMath.softHighlightClamp(linear)) * 255f + 0.5f
                ).toInt().coerceIn(0, 255)
            assertTrue(abs(direct - FrameFusionMath.softHighlightSrgb8(linear)) <= 1)
        }
        assertEquals(0, FrameFusionMath.softHighlightSrgb8(-0.5f))
        assertEquals(255, FrameFusionMath.softHighlightSrgb8(2.5f))
    }

    @Test
    fun skinMaskKeepsSkinAndRejectsNeutralOrDarkTones() {
        assertTrue(ToneMath.skinMask(200f, 150f, 120f) > 0.9f)
        assertTrue(ToneMath.skinMask(128f, 128f, 128f) < 0.01f)
        assertTrue(ToneMath.skinMask(25f, 30f, 35f) < 0.01f)
    }

    @Test
    fun colorSpaceLutKeepsNeutralAndRoundTrips() {
        val p3 = ColorSpaceMath.convertEncoded(0.5f, 0.5f, 0.5f, toP3 = true)
        assertEquals(0.5f, p3[0], 0.01f)
        assertEquals(0.5f, p3[1], 0.01f)
        assertEquals(0.5f, p3[2], 0.01f)
        val srgb = ColorSpaceMath.convertEncoded(p3[0], p3[1], p3[2], toP3 = false)
        assertEquals(0.5f, srgb[0], 0.02f)
        assertEquals(0.5f, srgb[1], 0.02f)
        assertEquals(0.5f, srgb[2], 0.02f)
        val black = ColorSpaceMath.convertEncoded(0f, 0f, 0f, toP3 = true)
        assertEquals(0f, black[0], 0f)
        val white = ColorSpaceMath.convertEncoded(1f, 1f, 1f, toP3 = false)
        assertEquals(1f, white[0], 0.01f)
    }
}
