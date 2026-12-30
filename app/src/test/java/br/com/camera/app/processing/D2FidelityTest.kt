package br.com.camera.app.processing

import java.util.Locale
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class D2FidelityTest {
    @Test fun exportPolicyPrefersFullOriginalAndFallsBackToPreview() {
        assertEquals(
            listOf(StudioExportSource.FULL_FILE, StudioExportSource.PREVIEW_BITMAP),
            StudioExportPolicy.candidates(
                hasOriginalFile = true,
                hasSourceUri = true,
                hasPreviewBitmap = true
            )
        )
        assertEquals(
            listOf(StudioExportSource.FULL_URI, StudioExportSource.PREVIEW_BITMAP),
            StudioExportPolicy.candidates(
                hasOriginalFile = false,
                hasSourceUri = true,
                hasPreviewBitmap = true
            )
        )
        assertEquals(
            listOf(StudioExportSource.PREVIEW_BITMAP),
            StudioExportPolicy.candidates(
                hasOriginalFile = false,
                hasSourceUri = false,
                hasPreviewBitmap = true
            )
        )
        assertTrue(StudioExportPolicy.candidates(false, false, false).isEmpty())
    }

    @Test fun exportPolicyMarksPreviewAsNonFullResolution() {
        assertTrue(StudioExportPolicy.isFullResolutionSource(StudioExportSource.FULL_FILE))
        assertTrue(StudioExportPolicy.isFullResolutionSource(StudioExportSource.FULL_URI))
        assertFalse(StudioExportPolicy.isFullResolutionSource(StudioExportSource.PREVIEW_BITMAP))
    }

    @Test fun cubeLutParsingIsIndependentOfTurkishDefaultLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale("tr", "TR"))
            val cube = """
                TITLE "Locale Test"
                LUT_3D_SIZE 2
                0.0 0.0 0.0
                0.0 0.0 1.0
                0.0 1.0 0.0
                0.0 1.0 1.0
                1.0 0.0 0.0
                1.0 0.0 1.0
                1.0 1.0 0.0
                1.0 1.0 1.0
            """.trimIndent()
            val lut = CubeLutParser.parse(cube)
            assertEquals("Locale Test", lut.title)
            assertEquals(2, lut.size)
            assertTrue(lut.is3D)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test fun applyIntoMatchesApplyAndKeepsOutputArray() {
        val values = listOf("0", "0.5", "1")
        val cube3d = buildString {
            appendLine("LUT_3D_SIZE 2")
            for (r in values) for (g in values) for (b in values) appendLine("$r $g $b")
        }
        val lut3d = CubeLutParser.parse(cube3d)
        val out3d = FloatArray(3) { -1f }
        CubeLutParser.applyInto(lut3d, 0.25f, 0.5f, 0.75f, out3d)
        assertArrayEquals(CubeLutParser.apply(lut3d, 0.25f, 0.5f, 0.75f), out3d, 0.0001f)

        val cube1d = """
            LUT_1D_SIZE 3
            0.0 0.0 0.0
            0.5 0.4 0.6
            1.0 1.0 1.0
        """.trimIndent()
        val lut1d = CubeLutParser.parse(cube1d)
        val out1d = FloatArray(3)
        CubeLutParser.applyInto(lut1d, 0.5f, 0.5f, 0.5f, out1d)
        val expected = CubeLutParser.apply(lut1d, 0.5f, 0.5f, 0.5f)
        assertArrayEquals(expected, out1d, 0.0001f)
        assertArrayEquals(floatArrayOf(0.5f, 0.4f, 0.6f), out1d, 0.0001f)

        out1d[0] = 0f
        CubeLutParser.applyInto(lut1d, -1f, 2f, 0.5f, out1d)
        assertArrayEquals(CubeLutParser.apply(lut1d, 0f, 1f, 0.5f), out1d, 0.0001f)
    }
}
