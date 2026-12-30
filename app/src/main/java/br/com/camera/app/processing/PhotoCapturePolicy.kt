package br.com.camera.app.processing

import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.CaptureAspectRatio
import kotlin.math.abs

object PhotoCapturePolicy {
    enum class LatencyProfile {
        ZERO_SHUTTER_LAG,
        MINIMIZE_LATENCY,
        MAXIMIZE_QUALITY
    }

    const val AUTO_LEVEL_MIN_ROLL_DEGREES = 2.2f

    fun resolveLatencyProfile(
        mode: CameraMode,
        rawDngEnabled: Boolean,
        usingUltraHdr: Boolean,
        usingUltraWide: Boolean,
        zslSupported: Boolean
    ): LatencyProfile {
        val fastPath = (mode == CameraMode.NORMAL || mode == CameraMode.AUTO_PRO) &&
            !rawDngEnabled && !usingUltraHdr && !usingUltraWide
        return when {
            !fastPath -> LatencyProfile.MAXIMIZE_QUALITY
            zslSupported -> LatencyProfile.ZERO_SHUTTER_LAG
            else -> LatencyProfile.MINIMIZE_LATENCY
        }
    }

    fun wantsNightMultiFrame(mode: CameraMode, nightMultiFrameEnabled: Boolean): Boolean =
        mode == CameraMode.NIGHT && nightMultiFrameEnabled

    fun wantsHdrMultiFrame(
        mode: CameraMode,
        hdrPlusEnabled: Boolean,
        highDynamicRange: Boolean
    ): Boolean = hdrPlusEnabled && highDynamicRange && when (mode) {
        CameraMode.AUTO_PRO, CameraMode.PORTRAIT, CameraMode.MANUAL -> true
        else -> false
    }

    fun normalNeedsGeometry(
        aspectRatio: CaptureAspectRatio,
        isFrontCamera: Boolean,
        mirrorFront: Boolean,
        autoLevelCapture: Boolean,
        rollDegrees: Float
    ): Boolean =
        aspectRatio != CaptureAspectRatio.RATIO_4_3 ||
            (isFrontCamera && mirrorFront) ||
            (autoLevelCapture && abs(rollDegrees) >= AUTO_LEVEL_MIN_ROLL_DEGREES)
}
