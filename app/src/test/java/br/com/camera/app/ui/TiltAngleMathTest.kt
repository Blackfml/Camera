package br.com.camera.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TiltAngleMathTest {

    private fun rad(deg: Double): Float = Math.toRadians(deg).toFloat()

    @Test
    fun requiresAtLeastTenSamples() {
        val nine = List(9) { rad(90.0) }
        assertNull(tiltFromGradientRadians(nine))
        val ten = List(10) { rad(90.0) }
        assertEquals(0f, tiltFromGradientRadians(ten)!!, 0.01f)
    }

    @Test
    fun handlesAnglesNearPositiveAndNegativeNinetyDegrees() {
        val aroundPositive = List(5) { rad(89.0) } + List(5) { rad(90.0) } + List(5) { rad(91.0) }
        assertEquals(0f, tiltFromGradientRadians(aroundPositive)!!, 0.01f)
        val aroundNegative = List(5) { rad(-89.0) } + listOf(rad(-90.0)) + List(5) { rad(-91.0) }
        assertEquals(0f, tiltFromGradientRadians(aroundNegative)!!, 0.01f)
    }

    @Test
    fun filtersDeviationsOutsideFifteenDegrees() {
        val valid = List(10) { rad(95.0) }
        val invalid = List(10) { rad(0.0) } + List(10) { rad(105.0) }
        assertEquals(5f, tiltFromGradientRadians(valid + invalid)!!, 0.01f)
        val boundary = List(10) { rad(105.0) }
        assertNull(tiltFromGradientRadians(boundary))
    }

    @Test
    fun returnsMedianForOddAndEvenSampleCounts() {
        val deviations = listOf(-4, -3, -2, -1, 0, 1, 2, 3, 4, 5)
        val even = deviations.map { rad(90.0 + it) }
        assertEquals(0.5f, tiltFromGradientRadians(even)!!, 0.01f)
        val odd = listOf(-6, -5, -4, -3, -2, 1, 2, 3, 4, 5, 6).map { rad(90.0 + it) }
        assertEquals(1f, tiltFromGradientRadians(odd)!!, 0.01f)
    }

    @Test
    fun ignoresNonFiniteAngles() {
        val angles = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY) +
            List(10) { rad(90.0) }
        assertEquals(0f, tiltFromGradientRadians(angles)!!, 0.01f)
    }

    @Test
    fun cleanupRemovesOldOriginalsAndKeepsOpenSession() {
        val dir = java.nio.file.Files.createTempDirectory("studio_originals").toFile()
        try {
            val first = File(dir, "studio_original_1.jpg").apply { writeText("a") }
            val second = File(dir, "studio_original_2.jpg").apply { writeText("b") }
            val legacy = File(dir, "last_capture_original.jpg").apply { writeText("c") }
            val other = File(dir, "other.txt").apply { writeText("d") }
            cleanupOldStudioOriginals(dir, second.absolutePath)
            assertTrue(!first.exists())
            assertTrue(!legacy.exists())
            assertTrue(second.exists())
            assertTrue(other.exists())
            cleanupOldStudioOriginals(dir, null)
            assertTrue(!second.exists())
            assertTrue(other.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
