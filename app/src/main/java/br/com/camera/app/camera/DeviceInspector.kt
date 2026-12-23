package br.com.camera.app.camera

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.util.Size
import br.com.camera.app.model.DeviceDiagnostics
import br.com.camera.app.model.LensInfoItem
import java.util.Locale

object DeviceInspector {

    fun inspect(
        context: Context,
        hdrSupported: Boolean = false,
        nightSupported: Boolean = false,
        bokehSupported: Boolean = false
    ): DeviceDiagnostics {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val lenses = mutableListOf<LensInfoItem>()
        var mainHardwareLevel = "UNKNOWN"
        var anyRaw = false
        var anyOis = false
        var anyManual = false
        var bestSize = Size(0, 0)

        runCatching {
            for (cameraId in manager.cameraIdList) {
                val chars = manager.getCameraCharacteristics(cameraId)
                val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
                val isFront = facing == CameraCharacteristics.LENS_FACING_FRONT

                val hwLevel = chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
                if (!isFront && mainHardwareLevel == "UNKNOWN") {
                    mainHardwareLevel = when (hwLevel) {
                        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3 (Pro Completo)"
                        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL (Avançado)"
                        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED (Intermediário)"
                        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY (Básico)"
                        else -> "DESCONHECIDO"
                    }
                }

                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
                val supportsRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
                val supportsManual = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
                if (supportsRaw) anyRaw = true
                if (supportsManual) anyManual = true

                val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: IntArray(0)
                val supportsOis = oisModes.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON)
                if (supportsOis) anyOis = true

                val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val focal = focalLengths?.firstOrNull() ?: 0f

                val apertures = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                val aperture = apertures?.firstOrNull() ?: 0f

                val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val jpegSizes = map?.getOutputSizes(ImageFormat.JPEG).orEmpty()
                val maxJpeg = jpegSizes.maxByOrNull { it.width.toLong() * it.height.toLong() } ?: Size(0, 0)
                if (!isFront && maxJpeg.width.toLong() * maxJpeg.height.toLong() >
                    bestSize.width.toLong() * bestSize.height.toLong()
                ) {
                    bestSize = maxJpeg
                }

                val label = when {
                    isFront -> "Frontal"
                    focal > 0f && focal < 2.6f -> "Ultra-Wide"
                    focal > 2.6f && focal < 4.5f && aperture >= 2.25f -> "Macro / Aux"
                    else -> "Principal"
                }

                lenses.add(
                    LensInfoItem(
                        id = cameraId,
                        label = label,
                        isFront = isFront,
                        focalLengthMm = focal,
                        aperture = aperture,
                        maxJpegSize = maxJpeg,
                        supportsOis = supportsOis,
                        supportsRaw = supportsRaw
                    )
                )
            }
        }

        val mp = if (bestSize.width > 0 && bestSize.height > 0) {
            String.format(Locale.US, "%.1f MP (%dx%d)", (bestSize.width * bestSize.height) / 1_000_000f, bestSize.width, bestSize.height)
        } else {
            "Padrão do sensor"
        }

        val modelUpper = "${Build.MANUFACTURER} ${Build.MODEL} ${Build.DEVICE}".uppercase(Locale.US)
        val isRedmi13Pro = modelUpper.contains("23117RA68") || // Global Redmi Note 13 Pro 4G model codes
            modelUpper.contains("EMERALD") ||
            modelUpper.contains("NOTE 13 PRO")

        return DeviceDiagnostics(
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE,
            hardwareLevel = mainHardwareLevel,
            supportsRawDng = anyRaw,
            supportsOis = anyOis,
            supportsManualSensor = anyManual,
            supportsHdrExtension = hdrSupported,
            supportsNightExtension = nightSupported,
            supportsBokehExtension = bokehSupported,
            maxJpegResolution = mp,
            availableLenses = lenses,
            isRedmiNote13Pro = isRedmi13Pro
        )
    }
}
