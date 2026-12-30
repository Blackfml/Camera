package br.com.camera.app.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PeripheralFixesTest {
    @Test fun truncated3dCubeThrowsIllegalArgumentException() {
        val cube = """
            TITLE "Truncated"
            LUT_3D_SIZE 2
            0.0 0.0 0.0
            1.0 1.0 1.0
        """.trimIndent()
        assertThrows(IllegalArgumentException::class.java) { CubeLutParser.parse(cube) }
    }

    @Test fun truncated1dCubeThrowsIllegalArgumentException() {
        val cube = """
            LUT_1D_SIZE 4
            0.0 0.0 0.0
            1.0 1.0 1.0
        """.trimIndent()
        val error = runCatching { CubeLutParser.parse(cube) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun completeCubeParses() {
        val values = listOf("0", "0.5", "1")
        val cube = buildString {
            appendLine("TITLE \"Tiny\"")
            appendLine("LUT_3D_SIZE 2")
            for (r in values) for (g in values) for (b in values) appendLine("$r $g $b")
        }
        val lut = CubeLutParser.parse(cube)
        assertEquals("Tiny", lut.title)
        assertEquals(2, lut.size)
        assertTrue(lut.is3D)
        assertEquals(8, lut.r.size)
    }

    @Test fun rationalExifFormattingAvoidsRawFractions() {
        assertEquals("1.65", StudioInspector.formatRational(165.0 / 100.0))
        assertEquals("6.25", StudioInspector.formatRational(625.0 / 100.0))
        assertEquals("2", StudioInspector.formatRational(2.0))
        assertEquals("2.8", StudioInspector.formatRational(2.8))
        assertEquals("", StudioInspector.formatRational(Double.NaN))
    }

    @Test fun exposureFormattingUsesFractionsBelowOneSecond() {
        assertEquals("1/125s", StudioInspector.formatExposureTime(1.0 / 125.0))
        assertEquals("2s", StudioInspector.formatExposureTime(2.0))
        assertEquals("", StudioInspector.formatExposureTime(0.0))
    }

    @Test fun thermalGuardOnlyAbortsAtSevere() {
        assertTrue(ThermalGuard.allowsHighLoad(ThermalGuard.LEVEL_MODERATE))
        assertTrue(ThermalGuard.allowsHighLoad(ThermalGuard.LEVEL_LIGHT))
        assertTrue(!ThermalGuard.allowsHighLoad(ThermalGuard.LEVEL_SEVERE))
        assertTrue(!ThermalGuard.requiresAbort(ThermalGuard.LEVEL_MODERATE))
        assertTrue(ThermalGuard.requiresAbort(ThermalGuard.LEVEL_SEVERE))
        assertTrue(ThermalGuard.message(ThermalGuard.LEVEL_MODERATE) != null)
        assertTrue(ThermalGuard.message(ThermalGuard.LEVEL_SEVERE) != null)
        assertEquals(null, ThermalGuard.message(ThermalGuard.LEVEL_LIGHT))
    }

    @Test fun thermalHysteresisRequiresTwoConsecutiveReadings() {
        val hysteresis = ThermalGuardHysteresis()
        assertEquals(ThermalGuard.LEVEL_NONE, hysteresis.offer(ThermalGuard.LEVEL_SEVERE))
        assertEquals(ThermalGuard.LEVEL_SEVERE, hysteresis.offer(ThermalGuard.LEVEL_SEVERE))
        assertEquals(ThermalGuard.LEVEL_SEVERE, hysteresis.offer(ThermalGuard.LEVEL_NONE))
        assertEquals(ThermalGuard.LEVEL_NONE, hysteresis.offer(ThermalGuard.LEVEL_NONE))
    }
}
