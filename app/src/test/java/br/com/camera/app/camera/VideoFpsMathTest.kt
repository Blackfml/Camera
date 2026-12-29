package br.com.camera.app.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoFpsMathTest {

    @Test
    fun supportedFpsOffersOnlyCommonSensorRates() {
        assertEquals(listOf(24, 30, 60), VideoFpsMath.supportedFps(listOf(15..30, 30..60, 60..60)))
        assertEquals(listOf(30), VideoFpsMath.supportedFps(listOf(30..30)))
        assertEquals(listOf(30), VideoFpsMath.supportedFps(emptyList()))
    }

    @Test
    fun selectRangePrefersExactThenNearestContainingRange() {
        val ranges = listOf(15..30, 30..60, 60..60)
        assertEquals(60..60, VideoFpsMath.selectRange(ranges, 60))
        assertEquals(15..30, VideoFpsMath.selectRange(ranges, 30))
        assertEquals(30..60, VideoFpsMath.selectRange(ranges, 45))
        assertNull(VideoFpsMath.selectRange(emptyList(), 30))
    }

    @Test
    fun sixtyFpsOnlyWithExactFixedRange() {
        assertEquals(listOf(30), VideoFpsMath.supportedFps(listOf(30..60)))
        assertEquals(listOf(60), VideoFpsMath.supportedFps(listOf(60..60)))
        assertEquals(listOf(30), VideoFpsMath.supportedFps(listOf(30..30)))
        assertNull(VideoFpsMath.selectRange(listOf(30..60), 60))
        assertEquals(60..60, VideoFpsMath.selectRange(listOf(30..60, 60..60), 60))
    }
}
