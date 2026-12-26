package br.com.camera.app.processing

import br.com.camera.app.camera.SmartCoach
import br.com.camera.app.data.normalizeVideoFps
import br.com.camera.app.model.LiveAnalysis
import br.com.camera.app.model.SceneType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtraFeaturesTest {
    @Test fun smoothAutoEvDeadbandAndConvergence() {
        assertEquals(1f, SmartCoach.smoothAutoEv(1.03f, 1f), 0.0001f)
        val first = SmartCoach.smoothAutoEv(1f, 0f)
        assertEquals(0.28f, first, 0.0001f)
        var cur = 0f
        repeat(40) { cur = SmartCoach.smoothAutoEv(1f, cur) }
        assertTrue(kotlin.math.abs(1f - cur) < 0.07f)
    }

    @Test fun autoEvStopsReactsToHighlightsAndBacklight() {
        assertEquals(-0.7f, SmartCoach.computeAutoEvStops(LiveAnalysis(clippedHighlightsPct = 20f)), 0.001f)
        assertEquals(-0.4f, SmartCoach.computeAutoEvStops(LiveAnalysis(clippedHighlightsPct = 9f)), 0.001f)
        assertEquals(0.5f, SmartCoach.computeAutoEvStops(LiveAnalysis(scene = SceneType.BACKLIGHT, clippedHighlightsPct = 2f)), 0.001f)
        assertEquals(0.4f, SmartCoach.computeAutoEvStops(LiveAnalysis(meanLuma = 40f, clippedHighlightsPct = 0f)), 0.001f)
        assertEquals(-0.5f, SmartCoach.computeAutoEvStops(LiveAnalysis(meanLuma = 200f, clippedHighlightsPct = 0f)), 0.001f)
        assertEquals(0f, SmartCoach.computeAutoEvStops(LiveAnalysis(meanLuma = 120f, clippedHighlightsPct = 2f)), 0.001f)
    }

    @Test fun videoFpsNormalizationRejectsInvalidValues() {
        assertEquals(24, normalizeVideoFps(24))
        assertEquals(30, normalizeVideoFps(30))
        assertEquals(60, normalizeVideoFps(60))
        assertEquals(60, normalizeVideoFps(120))
        assertEquals(30, normalizeVideoFps(0))
        assertEquals(30, normalizeVideoFps(15))
        assertEquals(30, normalizeVideoFps(-1))
    }

    @Test fun frameAlignerRecoversTranslationAndKeepsFlatSceneStill() {
        val gw = 16
        val gh = 12
        val base = FloatArray(gw * gh) { ((it * 37 + 11) % 97) / 96f }
        fun shifted(ox: Int, oy: Int) = FloatArray(gw * gh) { idx ->
            val x = idx % gw
            val y = idx / gw
            val sx = x - ox
            val sy = y - oy
            if (sx in 0 until gw && sy in 0 until gh) base[sy * gw + sx] else 0f
        }
        assertEquals(2 to -1, FrameAligner.estimateShift(base, shifted(2, -1), gw, gh, 2))
        assertEquals(-2 to 2, FrameAligner.estimateShift(base, shifted(-2, 2), gw, gh, 2))
        val flat = FloatArray(gw * gh) { 0.5f }
        assertEquals(0 to 0, FrameAligner.estimateShift(flat, flat, gw, gh, 2))
    }

    @Test fun colorProfilesPresentAndCropRatios() {
        assertEquals(listOf("sRGB", "Display P3"), ColorProfile.entries.map { it.label })
        assertEquals(30 to 20, GeometryEditor.croppedSize(40, 20, 1.5f))
        assertEquals(20 to 20, GeometryEditor.croppedSize(40, 20, 1f))
        assertEquals(0.4f, GeometryEditor.clampKeystone(9f), 0.0001f)
    }
}
