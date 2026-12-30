package br.com.camera.app.ui

import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.ManualSettings
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.model.WhiteBalanceMode

internal enum class HandsFreeAction {
    NONE,
    VOICE,
    CLAP
}

internal fun resolveHandsFreeAction(
    screen: AppScreen,
    voiceCommands: Boolean,
    handFreeCapture: Boolean,
    isRecording: Boolean,
    isTimelapseActive: Boolean,
    isCameraReady: Boolean,
    hasMicPermission: Boolean
): HandsFreeAction {
    if (screen != AppScreen.CAMERA || !isCameraReady || !hasMicPermission) return HandsFreeAction.NONE
    if (isRecording && !isTimelapseActive) return HandsFreeAction.NONE
    if (voiceCommands) return HandsFreeAction.VOICE
    if (handFreeCapture) return HandsFreeAction.CLAP
    return HandsFreeAction.NONE
}

internal enum class VideoShortcutBlock {
    NONE,
    NO_CAMERA_PERMISSION,
    RECORDING,
    TIMELAPSE,
    HEVC_ENCODING,
    CAPTURING
}

internal fun videoShortcutBlock(
    hasCameraPermission: Boolean,
    isRecording: Boolean,
    isTimelapseActive: Boolean,
    isTimelapseEncoding: Boolean,
    isCapturing: Boolean,
    hasPendingCaptures: Boolean,
    isHevcEncoding: Boolean = false
): VideoShortcutBlock = when {
    !hasCameraPermission -> VideoShortcutBlock.NO_CAMERA_PERMISSION
    isTimelapseActive || isTimelapseEncoding -> VideoShortcutBlock.TIMELAPSE
    isHevcEncoding -> VideoShortcutBlock.HEVC_ENCODING
    isRecording -> VideoShortcutBlock.RECORDING
    isCapturing || hasPendingCaptures -> VideoShortcutBlock.CAPTURING
    else -> VideoShortcutBlock.NONE
}

internal fun volumeShutterAllowed(
    screen: AppScreen,
    isCameraReady: Boolean,
    showSettingsSheet: Boolean,
    isRecording: Boolean,
    isTimelapseActive: Boolean,
    isTimelapseEncoding: Boolean,
    isCapturing: Boolean,
    countdownRemaining: Int,
    onboardingVisible: Boolean,
    isHevcEncoding: Boolean = false
): Boolean = screen == AppScreen.CAMERA &&
    isCameraReady &&
    !showSettingsSheet &&
    !isRecording &&
    !isTimelapseActive &&
    !isTimelapseEncoding &&
    !isHevcEncoding &&
    !isCapturing &&
    countdownRemaining == 0 &&
    !onboardingVisible

internal fun autoPresetForMode(mode: CameraMode, currentPreset: PhotoPreset): PhotoPreset = when (mode) {
    CameraMode.NORMAL -> PhotoPreset.AUTO_AI
    CameraMode.AUTO_PRO -> PhotoPreset.AUTO_AI
    CameraMode.FIP -> PhotoPreset.FIP_NATURAL
    CameraMode.PORTRAIT -> PhotoPreset.PORTRAIT_WARM
    CameraMode.NIGHT -> PhotoPreset.CLEAN_NIGHT
    CameraMode.MANUAL -> PhotoPreset.NATURAL_PRO
    CameraMode.VIDEO -> currentPreset
}

internal fun motion3DAllowed(
    isRecording: Boolean,
    isTimelapseActive: Boolean,
    isTimelapseEncoding: Boolean,
    isHevcEncoding: Boolean = false
): Boolean = !isRecording && !isTimelapseActive && !isTimelapseEncoding && !isHevcEncoding

internal fun canAutoAdjustExposure(
    mode: CameraMode,
    isCapturing: Boolean,
    hasPendingCaptures: Boolean,
    aeAfLocked: Boolean,
    focusLocked: Boolean
): Boolean = mode != CameraMode.MANUAL &&
    mode != CameraMode.VIDEO &&
    !isCapturing &&
    !hasPendingCaptures &&
    !aeAfLocked &&
    !focusLocked

internal fun ManualSettings.withAutoControls(): ManualSettings = copy(
    evIndex = 0,
    iso = null,
    shutterSpeedNs = null,
    wbMode = WhiteBalanceMode.AUTO,
    kelvin = null,
    manualFocus = null,
    focusLocked = false
)
