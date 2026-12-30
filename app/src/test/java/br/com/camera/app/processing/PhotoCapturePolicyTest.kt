package br.com.camera.app.processing

import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.CameraSettings
import br.com.camera.app.model.CaptureAspectRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoCapturePolicyTest {

    @Test
    fun normalAndAutoAiUseZslWhenSupportedAndFallBackToLowLatency() {
        val zsl = PhotoCapturePolicy.LatencyProfile.ZERO_SHUTTER_LAG
        val minLatency = PhotoCapturePolicy.LatencyProfile.MINIMIZE_LATENCY
        val maxQuality = PhotoCapturePolicy.LatencyProfile.MAXIMIZE_QUALITY

        assertEquals(zsl, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.NORMAL, false, false, false, true))
        assertEquals(minLatency, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.NORMAL, false, false, false, false))
        assertEquals(zsl, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.AUTO_PRO, false, false, false, true))
        assertEquals(minLatency, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.AUTO_PRO, false, false, false, false))

        assertEquals(maxQuality, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.NIGHT, false, false, false, true))
        assertEquals(maxQuality, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.FIP, false, false, false, true))
        assertEquals(maxQuality, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.PORTRAIT, false, false, false, true))
        assertEquals(maxQuality, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.MANUAL, false, false, false, true))
        assertEquals(maxQuality, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.VIDEO, false, false, false, true))

        assertEquals(maxQuality, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.NORMAL, rawDngEnabled = true, false, false, true))
        assertEquals(maxQuality, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.NORMAL, false, usingUltraHdr = true, false, true))
        assertEquals(maxQuality, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.NORMAL, false, false, usingUltraWide = true, true))
        assertEquals(maxQuality, PhotoCapturePolicy.resolveLatencyProfile(CameraMode.AUTO_PRO, rawDngEnabled = true, false, false, true))
    }

    @Test
    fun nightMultiFrameIsRestrictedToNightAndHdrIsExplicitOptIn() {
        assertTrue(PhotoCapturePolicy.wantsNightMultiFrame(CameraMode.NIGHT, true))
        assertFalse(PhotoCapturePolicy.wantsNightMultiFrame(CameraMode.NIGHT, false))
        assertFalse(PhotoCapturePolicy.wantsNightMultiFrame(CameraMode.AUTO_PRO, true))
        assertFalse(PhotoCapturePolicy.wantsNightMultiFrame(CameraMode.NORMAL, true))

        assertFalse(PhotoCapturePolicy.wantsHdrMultiFrame(CameraMode.AUTO_PRO, hdrPlusEnabled = false, highDynamicRange = true))
        assertFalse(PhotoCapturePolicy.wantsHdrMultiFrame(CameraMode.AUTO_PRO, hdrPlusEnabled = true, highDynamicRange = false))
        assertTrue(PhotoCapturePolicy.wantsHdrMultiFrame(CameraMode.AUTO_PRO, hdrPlusEnabled = true, highDynamicRange = true))
        assertTrue(PhotoCapturePolicy.wantsHdrMultiFrame(CameraMode.PORTRAIT, hdrPlusEnabled = true, highDynamicRange = true))
        assertTrue(PhotoCapturePolicy.wantsHdrMultiFrame(CameraMode.MANUAL, hdrPlusEnabled = true, highDynamicRange = true))
        assertFalse(PhotoCapturePolicy.wantsHdrMultiFrame(CameraMode.NORMAL, hdrPlusEnabled = true, highDynamicRange = true))
        assertFalse(PhotoCapturePolicy.wantsHdrMultiFrame(CameraMode.NIGHT, hdrPlusEnabled = true, highDynamicRange = true))
        assertFalse(PhotoCapturePolicy.wantsHdrMultiFrame(CameraMode.FIP, hdrPlusEnabled = true, highDynamicRange = true))
    }

    @Test
    fun normalDirectSaveOnlySkipsWorkWhenNoGeometryIsNeeded() {
        assertFalse(PhotoCapturePolicy.normalNeedsGeometry(CaptureAspectRatio.RATIO_4_3, false, true, false, 0f))
        assertFalse(PhotoCapturePolicy.normalNeedsGeometry(CaptureAspectRatio.RATIO_4_3, true, false, false, 0f))
        assertFalse(PhotoCapturePolicy.normalNeedsGeometry(CaptureAspectRatio.RATIO_4_3, false, false, true, 2.19f))
        assertFalse(PhotoCapturePolicy.normalNeedsGeometry(CaptureAspectRatio.RATIO_4_3, false, false, false, 12f))

        assertTrue(PhotoCapturePolicy.normalNeedsGeometry(CaptureAspectRatio.RATIO_16_9, false, false, false, 0f))
        assertTrue(PhotoCapturePolicy.normalNeedsGeometry(CaptureAspectRatio.RATIO_1_1, true, false, false, 0f))
        assertTrue(PhotoCapturePolicy.normalNeedsGeometry(CaptureAspectRatio.RATIO_4_3, isFrontCamera = true, mirrorFront = true, autoLevelCapture = false, rollDegrees = 0f))
        assertTrue(PhotoCapturePolicy.normalNeedsGeometry(CaptureAspectRatio.RATIO_4_3, false, false, true, 2.2f))
        assertTrue(PhotoCapturePolicy.normalNeedsGeometry(CaptureAspectRatio.RATIO_4_3, false, false, true, -5f))
    }

    @Test
    fun defaultsKeepHdrAsOptInAndNightMultiFrameEnabledForNightMode() {
        val defaults = CameraSettings()
        assertFalse(defaults.hdrPlusEnabled)
        assertTrue(defaults.nightMultiFrameEnabled)
        assertTrue(defaults.rawDngEnabled.not())
    }
}
