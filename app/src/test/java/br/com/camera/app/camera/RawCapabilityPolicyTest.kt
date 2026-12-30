package br.com.camera.app.camera

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RawCapabilityPolicyTest {

    @Test
    fun lensNeedsRawCapabilityAndAtLeastOneRawStreamSize() {
        assertTrue(RawCapabilityPolicy.lensSupportsRaw(true, 1, 0))
        assertTrue(RawCapabilityPolicy.lensSupportsRaw(true, 0, 1))
        assertFalse(RawCapabilityPolicy.lensSupportsRaw(false, 2, 2))
        assertFalse(RawCapabilityPolicy.lensSupportsRaw(true, 0, 0))
    }

    @Test
    fun rawJpegOutputRequiresSupportedOutputFormat() {
        val rawJpeg = 42
        assertTrue(RawCapabilityPolicy.cameraOutputSupportsRawJpeg(listOf(1, rawJpeg), rawJpeg))
        assertFalse(RawCapabilityPolicy.cameraOutputSupportsRawJpeg(listOf(1, 2), rawJpeg))
        assertFalse(RawCapabilityPolicy.cameraOutputSupportsRawJpeg(emptyList(), rawJpeg))
    }

    @Test
    fun shouldRequestRawRequiresToggleDeviceLensAndPhotoMode() {
        assertTrue(RawCapabilityPolicy.shouldRequestRaw(true, true, true, true))
        assertFalse(RawCapabilityPolicy.shouldRequestRaw(false, true, true, true))
        assertFalse(RawCapabilityPolicy.shouldRequestRaw(true, false, true, true))
        assertFalse(RawCapabilityPolicy.shouldRequestRaw(true, true, false, true))
        assertFalse(RawCapabilityPolicy.shouldRequestRaw(true, true, true, false))
    }
}
