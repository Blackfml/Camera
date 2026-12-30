package br.com.camera.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeShutterPolicyTest {
    private fun allowed(
        screen: AppScreen = AppScreen.CAMERA,
        isCameraReady: Boolean = true,
        showSettingsSheet: Boolean = false,
        isRecording: Boolean = false,
        isTimelapseActive: Boolean = false,
        isTimelapseEncoding: Boolean = false,
        isCapturing: Boolean = false,
        countdownRemaining: Int = 0,
        onboardingVisible: Boolean = false,
        isHevcEncoding: Boolean = false
    ): Boolean = volumeShutterAllowed(
        screen = screen,
        isCameraReady = isCameraReady,
        showSettingsSheet = showSettingsSheet,
        isRecording = isRecording,
        isTimelapseActive = isTimelapseActive,
        isTimelapseEncoding = isTimelapseEncoding,
        isCapturing = isCapturing,
        countdownRemaining = countdownRemaining,
        onboardingVisible = onboardingVisible,
        isHevcEncoding = isHevcEncoding
    )

    @Test fun allowedOnlyOnReadyCamera() {
        assertTrue(allowed())
        assertFalse(allowed(screen = AppScreen.GALLERY))
        assertFalse(allowed(screen = AppScreen.STUDIO))
        assertFalse(allowed(screen = AppScreen.TIPS_LIBRARY))
        assertFalse(allowed(isCameraReady = false))
    }

    @Test fun blockedByOverlays() {
        assertFalse(allowed(showSettingsSheet = true))
        assertFalse(allowed(onboardingVisible = true))
    }

    @Test fun blockedByRecordingAndTimelapse() {
        assertFalse(allowed(isRecording = true))
        assertFalse(allowed(isTimelapseActive = true))
        assertFalse(allowed(isTimelapseEncoding = true))
        assertFalse(allowed(isHevcEncoding = true))
    }

    @Test fun blockedByCaptureAndCountdown() {
        assertFalse(allowed(isCapturing = true))
        assertFalse(allowed(countdownRemaining = 3))
    }
}
