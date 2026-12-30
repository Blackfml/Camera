package br.com.camera.app.ui

import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.ManualSettings
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.model.WhiteBalanceMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraStatePoliciesTest {
    @Test fun handsFreeRequiresCameraReadyAndMicPermission() {
        assertEquals(
            HandsFreeAction.NONE,
            resolveHandsFreeAction(
                screen = AppScreen.GALLERY,
                voiceCommands = true,
                handFreeCapture = true,
                isRecording = false,
                isTimelapseActive = false,
                isCameraReady = true,
                hasMicPermission = true
            )
        )
        assertEquals(
            HandsFreeAction.NONE,
            resolveHandsFreeAction(
                screen = AppScreen.CAMERA,
                voiceCommands = true,
                handFreeCapture = true,
                isRecording = false,
                isTimelapseActive = false,
                isCameraReady = false,
                hasMicPermission = true
            )
        )
        assertEquals(
            HandsFreeAction.NONE,
            resolveHandsFreeAction(
                screen = AppScreen.CAMERA,
                voiceCommands = true,
                handFreeCapture = true,
                isRecording = false,
                isTimelapseActive = false,
                isCameraReady = true,
                hasMicPermission = false
            )
        )
    }

    @Test fun handsFreeStopsWhileRecordingAudio() {
        assertEquals(
            HandsFreeAction.NONE,
            resolveHandsFreeAction(
                screen = AppScreen.CAMERA,
                voiceCommands = true,
                handFreeCapture = true,
                isRecording = true,
                isTimelapseActive = false,
                isCameraReady = true,
                hasMicPermission = true
            )
        )
    }

    @Test fun handsFreePrefersVoiceAndFallsBackToClap() {
        val voice = resolveHandsFreeAction(
            screen = AppScreen.CAMERA,
            voiceCommands = true,
            handFreeCapture = true,
            isRecording = false,
            isTimelapseActive = false,
            isCameraReady = true,
            hasMicPermission = true
        )
        val clap = resolveHandsFreeAction(
            screen = AppScreen.CAMERA,
            voiceCommands = false,
            handFreeCapture = true,
            isRecording = false,
            isTimelapseActive = false,
            isCameraReady = true,
            hasMicPermission = true
        )
        val none = resolveHandsFreeAction(
            screen = AppScreen.CAMERA,
            voiceCommands = false,
            handFreeCapture = false,
            isRecording = false,
            isTimelapseActive = false,
            isCameraReady = true,
            hasMicPermission = true
        )
        assertEquals(HandsFreeAction.VOICE, voice)
        assertEquals(HandsFreeAction.CLAP, clap)
        assertEquals(HandsFreeAction.NONE, none)
    }

    @Test fun timelapseAllowsHandsFreeCommandsDuringRecording() {
        assertEquals(
            HandsFreeAction.CLAP,
            resolveHandsFreeAction(
                screen = AppScreen.CAMERA,
                voiceCommands = false,
                handFreeCapture = true,
                isRecording = true,
                isTimelapseActive = true,
                isCameraReady = true,
                hasMicPermission = true
            )
        )
        assertEquals(
            HandsFreeAction.VOICE,
            resolveHandsFreeAction(
                screen = AppScreen.CAMERA,
                voiceCommands = true,
                handFreeCapture = false,
                isRecording = true,
                isTimelapseActive = true,
                isCameraReady = true,
                hasMicPermission = true
            )
        )
    }

    @Test fun videoShortcutBlocksUnsafeStates() {
        assertEquals(
            VideoShortcutBlock.NO_CAMERA_PERMISSION,
            videoShortcutBlock(
                hasCameraPermission = false,
                isRecording = false,
                isTimelapseActive = false,
                isTimelapseEncoding = false,
                isCapturing = false,
                hasPendingCaptures = false
            )
        )
        assertEquals(
            VideoShortcutBlock.NONE,
            videoShortcutBlock(
                hasCameraPermission = true,
                isRecording = false,
                isTimelapseActive = false,
                isTimelapseEncoding = false,
                isCapturing = false,
                hasPendingCaptures = false
            )
        )
        assertEquals(
            VideoShortcutBlock.TIMELAPSE,
            videoShortcutBlock(
                hasCameraPermission = true,
                isRecording = false,
                isTimelapseActive = true,
                isTimelapseEncoding = false,
                isCapturing = false,
                hasPendingCaptures = false
            )
        )
        assertEquals(
            VideoShortcutBlock.RECORDING,
            videoShortcutBlock(
                hasCameraPermission = true,
                isRecording = true,
                isTimelapseActive = false,
                isTimelapseEncoding = false,
                isCapturing = false,
                hasPendingCaptures = false
            )
        )
        assertEquals(
            VideoShortcutBlock.CAPTURING,
            videoShortcutBlock(
                hasCameraPermission = true,
                isRecording = false,
                isTimelapseActive = false,
                isTimelapseEncoding = false,
                isCapturing = true,
                hasPendingCaptures = false
            )
        )
        assertEquals(
            VideoShortcutBlock.CAPTURING,
            videoShortcutBlock(
                hasCameraPermission = true,
                isRecording = false,
                isTimelapseActive = false,
                isTimelapseEncoding = false,
                isCapturing = false,
                hasPendingCaptures = true
            )
        )
    }

    @Test fun videoShortcutBlocksWhileHevcIsEncoding() {
        assertEquals(
            VideoShortcutBlock.HEVC_ENCODING,
            videoShortcutBlock(
                hasCameraPermission = true,
                isRecording = false,
                isTimelapseActive = false,
                isTimelapseEncoding = false,
                isCapturing = false,
                hasPendingCaptures = false,
                isHevcEncoding = true
            )
        )
        assertEquals(
            VideoShortcutBlock.TIMELAPSE,
            videoShortcutBlock(
                hasCameraPermission = true,
                isRecording = false,
                isTimelapseActive = false,
                isTimelapseEncoding = true,
                isCapturing = false,
                hasPendingCaptures = false,
                isHevcEncoding = true
            )
        )
    }

    @Test fun applyingProTipResetsManualControlsButKeepsRanges() {
        val original = ManualSettings(
            evIndex = 4,
            evMinIndex = -4,
            evMaxIndex = 5,
            evStep = 0.5f,
            iso = 1600,
            isoMin = 200,
            isoMax = 6400,
            shutterSpeedNs = 50_000_000L,
            shutterMinNs = 2_000_000L,
            shutterMaxNs = 500_000_000L,
            wbMode = WhiteBalanceMode.TUNGSTEN,
            kelvin = 4200,
            manualFocus = 1.25f,
            manualFocusMax = 4f,
            focusLocked = true
        )
        val reset = original.withAutoControls()
        assertEquals(0, reset.evIndex)
        assertEquals(-4, reset.evMinIndex)
        assertEquals(5, reset.evMaxIndex)
        assertEquals(0.5f, reset.evStep)
        assertNull(reset.iso)
        assertEquals(200, reset.isoMin)
        assertEquals(6400, reset.isoMax)
        assertNull(reset.shutterSpeedNs)
        assertEquals(2_000_000L, reset.shutterMinNs)
        assertEquals(500_000_000L, reset.shutterMaxNs)
        assertEquals(WhiteBalanceMode.AUTO, reset.wbMode)
        assertNull(reset.kelvin)
        assertNull(reset.manualFocus)
        assertEquals(4f, reset.manualFocusMax)
        assertFalse(reset.focusLocked)
    }

    @Test fun autoPresetMatchesModeDefaults() {
        assertEquals(PhotoPreset.AUTO_AI, autoPresetForMode(CameraMode.AUTO_PRO, PhotoPreset.NATURAL_PRO))
        assertEquals(PhotoPreset.FIP_NATURAL, autoPresetForMode(CameraMode.FIP, PhotoPreset.AUTO_AI))
        assertEquals(PhotoPreset.PORTRAIT_WARM, autoPresetForMode(CameraMode.PORTRAIT, PhotoPreset.AUTO_AI))
        assertEquals(PhotoPreset.CLEAN_NIGHT, autoPresetForMode(CameraMode.NIGHT, PhotoPreset.AUTO_AI))
        assertEquals(PhotoPreset.NATURAL_PRO, autoPresetForMode(CameraMode.MANUAL, PhotoPreset.AUTO_AI))
        assertEquals(PhotoPreset.VIVID_LANDSCAPE, autoPresetForMode(CameraMode.VIDEO, PhotoPreset.VIVID_LANDSCAPE))
    }

    @Test fun motion3DOnlyWhenCameraIsIdle() {
        assertTrue(motion3DAllowed(isRecording = false, isTimelapseActive = false, isTimelapseEncoding = false))
        assertFalse(motion3DAllowed(isRecording = true, isTimelapseActive = false, isTimelapseEncoding = false))
        assertFalse(motion3DAllowed(isRecording = false, isTimelapseActive = true, isTimelapseEncoding = false))
        assertFalse(motion3DAllowed(isRecording = false, isTimelapseActive = false, isTimelapseEncoding = true))
        assertFalse(motion3DAllowed(isRecording = false, isTimelapseActive = false, isTimelapseEncoding = false, isHevcEncoding = true))
    }

    @Test fun autoExposureAdjustmentStopsDuringCaptureAndLocks() {
        assertTrue(
            canAutoAdjustExposure(
                mode = CameraMode.AUTO_PRO,
                isCapturing = false,
                hasPendingCaptures = false,
                aeAfLocked = false,
                focusLocked = false
            )
        )
        assertFalse(
            canAutoAdjustExposure(
                mode = CameraMode.MANUAL,
                isCapturing = false,
                hasPendingCaptures = false,
                aeAfLocked = false,
                focusLocked = false
            )
        )
        assertFalse(
            canAutoAdjustExposure(
                mode = CameraMode.VIDEO,
                isCapturing = false,
                hasPendingCaptures = false,
                aeAfLocked = false,
                focusLocked = false
            )
        )
        assertFalse(
            canAutoAdjustExposure(
                mode = CameraMode.AUTO_PRO,
                isCapturing = true,
                hasPendingCaptures = false,
                aeAfLocked = false,
                focusLocked = false
            )
        )
        assertFalse(
            canAutoAdjustExposure(
                mode = CameraMode.AUTO_PRO,
                isCapturing = false,
                hasPendingCaptures = true,
                aeAfLocked = false,
                focusLocked = false
            )
        )
        assertFalse(
            canAutoAdjustExposure(
                mode = CameraMode.AUTO_PRO,
                isCapturing = false,
                hasPendingCaptures = false,
                aeAfLocked = true,
                focusLocked = false
            )
        )
        assertFalse(
            canAutoAdjustExposure(
                mode = CameraMode.AUTO_PRO,
                isCapturing = false,
                hasPendingCaptures = false,
                aeAfLocked = false,
                focusLocked = true
            )
        )
    }
}
