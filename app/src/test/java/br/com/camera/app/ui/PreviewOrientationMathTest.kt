package br.com.camera.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewOrientationMathTest {

    @Test
    fun rotationsMatchOrientationMapping() {
        assertEquals(0f, previewViewRotationForDegrees(0), 0f)
        assertEquals(-90f, previewViewRotationForDegrees(90), 0f)
        assertEquals(-180f, previewViewRotationForDegrees(180), 0f)
        assertEquals(90f, previewViewRotationForDegrees(270), 0f)
        assertEquals(-90f, previewViewRotationForDegrees(450), 0f)
        assertEquals(90f, previewViewRotationForDegrees(-90), 0f)
    }

    @Test
    fun smallTiltsKeepPortraitOrientation() {
        assertEquals(0, stableOrientationDegrees(0, 0))
        assertEquals(0, stableOrientationDegrees(15, 0))
        assertEquals(0, stableOrientationDegrees(345, 0))
        assertEquals(0, stableOrientationDegrees(59, 0))
        assertEquals(0, stableOrientationDegrees(301, 0))
        assertEquals(90, stableOrientationDegrees(60, 0))
        assertEquals(270, stableOrientationDegrees(300, 0))
    }

    @Test
    fun landscapeRequiresHysteresisBeforeReturningToPortrait() {
        assertEquals(90, stableOrientationDegrees(90, 90))
        assertEquals(90, stableOrientationDegrees(45, 90))
        assertEquals(90, stableOrientationDegrees(31, 90))
        assertEquals(0, stableOrientationDegrees(30, 90))
        assertEquals(90, stableOrientationDegrees(149, 90))
        assertEquals(180, stableOrientationDegrees(150, 90))
        assertEquals(180, stableOrientationDegrees(180, 180))
        assertEquals(180, stableOrientationDegrees(211, 180))
        assertEquals(180, stableOrientationDegrees(239, 180))
        assertEquals(270, stableOrientationDegrees(240, 180))
    }
}
