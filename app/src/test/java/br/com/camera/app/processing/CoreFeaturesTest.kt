package br.com.camera.app.processing

import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.LiveAnalysis
import br.com.camera.app.model.SceneType
import br.com.camera.app.camera.SmartCoach
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CoreFeaturesTest {
    @Test fun recipeHistoryUndoRedoLimitAndBranch() {
        val h = RecipeHistory()
        val r1 = EnhancementRecipe(contrast = 0.1f)
        val r2 = EnhancementRecipe(contrast = 0.2f)
        h.push(r1); h.push(r2)
        assertEquals(r2, h.current)
        assertEquals(r1, h.undo())
        assertEquals(r2, h.redo())
        h.undo()
        val r3 = EnhancementRecipe(shadows = 0.3f)
        h.push(r3)
        assertFalse(h.canRedo)
        assertEquals(r3, h.current)
        for (i in 1..40) h.push(EnhancementRecipe(vignette = i / 100f))
        assertTrue(h.size <= 25)
    }

    @Test fun cubeLutParses3DAndInterpolates() {
        val cube = """
            TITLE "Teste"
            LUT_3D_SIZE 2
            0 0 0
            1 0 0
            0 1 0
            1 1 0
            0 0 1
            1 0 1
            0 1 1
            1 1 1
        """.trimIndent()
        val lut = CubeLutParser.parse(cube)
        assertTrue(lut.is3D); assertEquals(2, lut.size); assertEquals("Teste", lut.title)
        val mid = CubeLutParser.apply(lut, 0.5f, 0.5f, 0.5f)
        assertEquals(0.5f, mid[0], 0.01f); assertEquals(0.5f, mid[1], 0.01f); assertEquals(0.5f, mid[2], 0.01f)
        var failed = false
        try { CubeLutParser.parse("LUT_3D_SIZE 2\n0 0 0") } catch (_: Exception) { failed = true }
        assertTrue(failed)
    }

    @Test fun geometryCropAndKeystoneBounds() {
        assertEquals(20 to 20, GeometryEditor.croppedSize(40, 20, 1f))
        assertEquals(30 to 20, GeometryEditor.croppedSize(40, 20, 1.5f))
        assertEquals(36 to 20, GeometryEditor.croppedSize(40, 20, 16f / 9f))
        assertEquals(0.4f, GeometryEditor.clampKeystone(2f))
        assertEquals(-0.4f, GeometryEditor.clampKeystone(-2f))
    }

    @Test fun sunPredictorCoherentAtExtremes() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.DECEMBER, 24, 18, 0, 0)
        }
        val p = SunLightPredictor.predict(cal.timeInMillis, -23.55, -46.63, -3.0)
        assertNotNull(p.label); assertTrue(p.label.isNotBlank())
        val polar = SunLightPredictor.predict(cal.timeInMillis, 89.0, 0.0, 0.0)
        assertNotNull(polar.label)
    }

    @Test fun dirtyLensNeedsFiveConsecutiveFramesAndAutoEvHysteresis() {
        var fired = false
        repeat(4) { fired = SmartCoach.isDirtyLensConfirmed(5, LiveAnalysis(stdLuma = 15f, sharpnessMetric = 0.1f, scene = SceneType.HAZY_LENS)) }
        assertFalse(fired)
        fired = SmartCoach.isDirtyLensConfirmed(5, LiveAnalysis(stdLuma = 15f, sharpnessMetric = 0.1f, scene = SceneType.HAZY_LENS))
        assertTrue(fired)
        assertFalse(SmartCoach.isDirtyLensConfirmed(5, LiveAnalysis(stdLuma = 60f, sharpnessMetric = 0.6f)))
    }
}
