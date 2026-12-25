package br.com.camera.app.processing

import br.com.camera.app.camera.SmartCoach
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

    @Test fun colorProfilesPresentAndCropRatios() {
        assertEquals(listOf("sRGB", "Display P3"), ColorProfile.entries.map { it.label })
        assertEquals(30 to 20, GeometryEditor.croppedSize(40, 20, 1.5f))
        assertEquals(20 to 20, GeometryEditor.croppedSize(40, 20, 1f))
        assertEquals(0.4f, GeometryEditor.clampKeystone(9f), 0.0001f)
    }
}
