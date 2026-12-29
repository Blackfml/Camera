package br.com.camera.app.processing

import br.com.camera.app.camera.SmartCoach
import br.com.camera.app.data.normalizeVideoFps
import br.com.camera.app.model.CaptureAspectRatio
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

    @Test fun explicitLandscapeAndPortraitAspectCrops() {
        // 16:9 must stay horizontal and 9:16 vertical regardless of source orientation.
        assertEquals(3000 to 1688, ImageEnhancer.cropDimensionsFor(3000, 4000, CaptureAspectRatio.RATIO_16_9))
        assertEquals(2250 to 4000, ImageEnhancer.cropDimensionsFor(3000, 4000, CaptureAspectRatio.RATIO_9_16))
        assertEquals(1688 to 3000, ImageEnhancer.cropDimensionsFor(4000, 3000, CaptureAspectRatio.RATIO_9_16))
        // 4:3 follows the natural orientation.
        assertEquals(3000 to 4000, ImageEnhancer.cropDimensionsFor(3000, 4000, CaptureAspectRatio.RATIO_4_3))
        assertEquals(4000 to 3000, ImageEnhancer.cropDimensionsFor(4000, 3000, CaptureAspectRatio.RATIO_4_3))
        assertEquals(3000 to 3000, ImageEnhancer.cropDimensionsFor(3000, 4000, CaptureAspectRatio.RATIO_1_1))
    }

    @Test fun autoIntensityScalesRecipeAndKeepsFullStrength() {
        val full = br.com.camera.app.model.EnhancementRecipe(
            exposureEv = 0.4f, contrast = 0.2f, highlights = -0.3f, sharpness = 0.2f,
            vignette = 0.2f, grain = 0.16f, dehaze = 0.2f, clarity = 0.1f,
            hueSat = 0.2f, hueLum = -0.1f, noiseReduction = 0.4f, portraitFx = 8,
            splitShadowSat = 0.2f, splitHighlightSat = -0.2f,
            curveShadows = 0.1f, curveMids = 0.2f, curveHighlights = 0.1f
        )
        assertEquals(full, ImageEnhancer.scaleRecipe(full, 1f))
        assertEquals(br.com.camera.app.model.EnhancementRecipe(), ImageEnhancer.scaleRecipe(full, 0f))
        val half = ImageEnhancer.scaleRecipe(full, 0.5f)
        assertEquals(0.2f, half.exposureEv, 0.0001f)
        assertEquals(-0.15f, half.highlights, 0.0001f)
        assertEquals(4, half.portraitFx)
        assertEquals(0.2f, half.noiseReduction, 0.0001f)
    }

    @Test fun adaptiveAutoVariationsPickContextualVersions() {
        val sky = ImageEnhancer.buildAutoVariations(LiveAnalysis(clippedHighlightsPct = 12f))
        assertEquals(5, sky.size)
        assertEquals("Céu Salvo", sky[1].label)
        val face = ImageEnhancer.buildAutoVariations(LiveAnalysis(faceCount = 1))
        assertEquals("Pele Natural", face[2].label)
        val warm = ImageEnhancer.buildAutoVariations(LiveAnalysis(warmthScore = 0.3f))
        assertEquals("Cor Neutra", warm[2].label)
        assertEquals("Tirar Amarelão", warm[3].label)
        val food = ImageEnhancer.buildAutoVariations(LiveAnalysis(scene = SceneType.FOOD_HOT))
        assertEquals("Comida Viva", food[3].label)
        val night = ImageEnhancer.buildAutoVariations(LiveAnalysis(scene = SceneType.LOW_LIGHT))
        assertEquals("IA Noite", night[4].label)
    }

    @Test fun resolutionLabelFormatsRealMegapixelsAndRejectsInvalidSizes() {
        assertEquals("12.5 MP • 4080×3060", MediaStoreHelper.resolutionLabel(4080, 3060))
        assertEquals("3.0 MP • 2000×1500", MediaStoreHelper.resolutionLabel(2000, 1500))
        assertEquals("48.0 MP • 8000×6000", MediaStoreHelper.resolutionLabel(8000, 6000))
        assertEquals("-", MediaStoreHelper.resolutionLabel(0, 3060))
        assertEquals("-", MediaStoreHelper.resolutionLabel(4080, 0))
    }

    @Test fun portraitFacePreservesPriorityScenes() {
        assertEquals(SceneType.PORTRAIT, sceneWithPortrait(SceneType.BALANCED, 1))
        assertEquals(SceneType.PORTRAIT, sceneWithPortrait(SceneType.LANDSCAPE, 2))
        assertEquals(SceneType.LOW_LIGHT, sceneWithPortrait(SceneType.LOW_LIGHT, 1))
        assertEquals(SceneType.BACKLIGHT, sceneWithPortrait(SceneType.BACKLIGHT, 1))
        assertEquals(SceneType.SUNSET, sceneWithPortrait(SceneType.SUNSET, 1))
        assertEquals(SceneType.LOW_LIGHT, sceneWithPortrait(SceneType.LOW_LIGHT, 0))
        assertEquals(SceneType.BALANCED, sceneWithPortrait(SceneType.BALANCED, 0))
    }

    @Test fun portraitFxMarkerRoundTripsAndReplacesOldValue() {
        assertEquals(0, MediaStoreHelper.portraitFxFromDescription(null))
        assertEquals(0, MediaStoreHelper.portraitFxFromDescription("camera | Auto IA | Cena"))
        val marked = MediaStoreHelper.withPortraitFxMarker("camera | Retrato | score:80", 12)
        assertEquals("camera | Retrato | score:80 | fx:12", marked)
        assertEquals(12, MediaStoreHelper.portraitFxFromDescription(marked))
        assertEquals(16, MediaStoreHelper.portraitFxFromDescription("camera | fx:99"))
        assertEquals(
            "camera | Retrato | score:80 | fx:5",
            MediaStoreHelper.withPortraitFxMarker(marked, 5)
        )
        assertEquals(
            "camera | Retrato | score:80",
            MediaStoreHelper.withPortraitFxMarker(marked, 0)
        )
    }
}
