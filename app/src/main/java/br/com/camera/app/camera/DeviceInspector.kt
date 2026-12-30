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

    private fun maxSize(sizes: List<Size>): Size =
        sizes.maxByOrNull { it.width.toLong() * it.height.toLong() } ?: Size(0, 0)

    private fun formatSize(size: Size): String =
        if (size.width > 0 && size.height > 0) "${size.width}×${size.height}" else "-"

    private fun formatSizes(sizes: List<Size>, limit: Int = 3): String =
        if (sizes.isEmpty()) "-"
        else sizes.sortedByDescending { it.width.toLong() * it.height.toLong() }
            .take(limit).joinToString(", ") { formatSize(it) }

    private fun mpLabel(size: Size): String =
        if (size.width > 0 && size.height > 0) {
            String.format(Locale.US, "%.1f MP (%d×%d)", (size.width * size.height) / 1_000_000f, size.width, size.height)
        } else ""

    fun inspect(
        context: Context,
        hdrSupported: Boolean = false,
        nightSupported: Boolean = false,
        bokehSupported: Boolean = false
    ): DeviceDiagnostics {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val lenses = mutableListOf<LensInfoItem>()
        val resolutionDiagnostics = mutableListOf<String>()
        val publicIds = runCatching { manager.cameraIdList.toList() }.getOrDefault(emptyList())
        val declaredPhysical = linkedSetOf<String>()
        val probedReadable = linkedSetOf<String>()
        val probedBlocked = linkedSetOf<String>()
        var mainHardwareLevel = "UNKNOWN"
        var anyRaw = false
        var anyOis = false
        var anyManual = false
        var bestSize = Size(0, 0)

        runCatching {
            for (cameraId in publicIds) {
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
                val hasRawCapability = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
                val supportsManual = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
                val supportsUhr = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR)
                if (supportsManual) anyManual = true

                val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: IntArray(0)
                val supportsOis = oisModes.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON)
                if (supportsOis) anyOis = true

                val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val focal = focalLengths?.firstOrNull() ?: 0f
                val apertures = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                val aperture = apertures?.firstOrNull() ?: 0f
                val pixelArray = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE) ?: Size(0, 0)

                val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val jpegSizes = runCatching { map?.getOutputSizes(ImageFormat.JPEG).orEmpty().toList() }.getOrDefault(emptyList())
                val highResJpegSizes = runCatching { map?.getHighResolutionOutputSizes(ImageFormat.JPEG).orEmpty().toList() }.getOrDefault(emptyList())
                val rawSizes = runCatching { map?.getOutputSizes(ImageFormat.RAW_SENSOR).orEmpty().toList() }.getOrDefault(emptyList())
                val maxResMap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching { chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION) }.getOrNull()
                } else null
                val maxResJpegSizes = runCatching { maxResMap?.getOutputSizes(ImageFormat.JPEG).orEmpty().toList() }.getOrDefault(emptyList())
                val maxResRawSizes = runCatching { maxResMap?.getOutputSizes(ImageFormat.RAW_SENSOR).orEmpty().toList() }.getOrDefault(emptyList())
                val supportsRaw = RawCapabilityPolicy.lensSupportsRaw(
                    hasRawCapability = hasRawCapability,
                    rawSizeCount = rawSizes.size,
                    maxResolutionRawSizeCount = maxResRawSizes.size
                )
                if (supportsRaw) anyRaw = true
                val allSizes = jpegSizes + highResJpegSizes + maxResJpegSizes
                val maxJpeg = maxSize(allSizes)

                if (!isFront && maxJpeg.width.toLong() * maxJpeg.height.toLong() >
                    bestSize.width.toLong() * bestSize.height.toLong()
                ) {
                    bestSize = maxJpeg
                }

                val physical = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    runCatching { chars.physicalCameraIds.toList() }.getOrDefault(emptyList())
                } else emptyList()
                declaredPhysical += physical
                val minZoom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    runCatching { chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.lower ?: 1f }.getOrDefault(1f)
                } else 1f

                val label = when {
                    isFront -> "Frontal"
                    focal > 0f && focal < 2.6f -> "Ultra-Wide"
                    focal > 2.6f && focal < 4.5f && aperture >= 2.25f -> "Macro / Aux"
                    else -> "Principal"
                }

                val diag = buildString {
                    append("ID $cameraId ($label): std=${formatSizes(jpegSizes)}")
                    append(" | high-res=${formatSizes(highResJpegSizes)}")
                    append(" | max-res=${formatSizes(maxResJpegSizes)}")
                    append(" | RAW=${formatSizes(rawSizes)}")
                    append(" | MAX-RAW=${formatSizes(maxResRawSizes)}")
                    append(" | pixelArray=${formatSize(pixelArray)}")
                    append(" | UHR=${if (supportsUhr) "sim" else "não"}")
                    append(" | zoomMin=").append(String.format(Locale.US, "%.2f", minZoom))
                    if (physical.isNotEmpty()) append(" | físicas=").append(physical.joinToString(","))
                    if (isFront && focal > 0f) append(" | frontal 4:3 nativo")
                }
                resolutionDiagnostics += diag

                lenses.add(
                    LensInfoItem(
                        id = cameraId,
                        label = label,
                        isFront = isFront,
                        focalLengthMm = focal,
                        aperture = aperture,
                        maxJpegSize = maxJpeg,
                        supportsOis = supportsOis,
                        supportsRaw = supportsRaw,
                        highResJpegSizes = highResJpegSizes,
                        maximumResolutionJpegSizes = maxResJpegSizes,
                        rawSizes = rawSizes,
                        maximumResolutionRawSizes = maxResRawSizes,
                        pixelArraySize = pixelArray,
                        supportsUltraHighResolution = supportsUhr,
                        physicalCameraIds = physical,
                        minZoomRatio = minZoom,
                        diagnostic = diag
                    )
                )
            }

            val probeIds = (listOf("2", "3", "4", "20", "21", "22") + declaredPhysical)
                .filter { it.isNotBlank() && it !in publicIds }.distinct()
            for (pid in probeIds) {
                if (runCatching { manager.getCameraCharacteristics(pid) }.isSuccess) {
                    probedReadable += pid
                } else {
                    probedBlocked += pid
                }
            }
        }

        val mp = mpLabel(bestSize).ifEmpty { "Padrão do sensor" }
        val auxDiag = buildString {
            append("IDs públicos: ").append(if (publicIds.isEmpty()) "-" else publicIds.joinToString(", "))
            append(" • físicas declaradas: ").append(if (declaredPhysical.isEmpty()) "-" else declaredPhysical.joinToString(", "))
            append(" • sondagem 2,3,4,20,21,22: legíveis=")
            append(if (probedReadable.isEmpty()) "-" else probedReadable.joinToString(", "))
            append("; bloqueados=")
            append(if (probedBlocked.isEmpty()) "-" else probedBlocked.joinToString(", "))
            append(" (legível via Camera2 não garante abertura; a câmera valida no CameraX)")
        }

        val modelUpper = "${Build.MANUFACTURER} ${Build.MODEL} ${Build.DEVICE}".uppercase(Locale.US)
        val isRedmi13Pro = modelUpper.contains("23117RA68") ||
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
            resolutionDiagnostics = resolutionDiagnostics,
            auxiliaryDiagnostics = auxDiag,
            availableLenses = lenses,
            isRedmiNote13Pro = isRedmi13Pro
        )
    }
}
