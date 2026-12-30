package br.com.camera.app.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.RggbChannelVector
import android.media.CamcorderProfile
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import android.util.Range
import android.util.Rational
import android.util.Size
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.CaptureAspectRatio
import br.com.camera.app.model.DeviceDiagnostics
import br.com.camera.app.model.FlashOption
import br.com.camera.app.model.LiveAnalysis
import br.com.camera.app.model.ManualSettings
import br.com.camera.app.model.TrackedFace
import br.com.camera.app.model.VideoQuality
import br.com.camera.app.model.VideoStabilizationMode
import br.com.camera.app.model.WhiteBalanceMode
import br.com.camera.app.processing.BracketAe
import br.com.camera.app.processing.KelvinWhiteBalance
import br.com.camera.app.processing.ManualBracketExposure
import br.com.camera.app.processing.ManualExposurePair
import br.com.camera.app.processing.ManualExposureSolver
import br.com.camera.app.processing.PhotoCapturePolicy
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

@ExperimentalCamera2Interop
class CameraController(
    private val context: Context,
    private val onAnalysis: (LiveAnalysis) -> Unit,
    private val onFaces: (List<TrackedFace>) -> Unit = {}
) {
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val analysisExecutor = Executors.newSingleThreadExecutor()

    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var previewUseCase: Preview? = null
    private var analysisUseCase: ImageAnalysis? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    @Volatile private var targetRotation: Int = Surface.ROTATION_0
    @Volatile private var previewTargetRotation: Int = Surface.ROTATION_0
    @Volatile private var zebraMaskEnabled: Boolean = false
    @Volatile private var peakingMaskEnabled: Boolean = false
    @Volatile private var lastMeteredIso: Int? = null
    @Volatile private var lastMeteredShutterNs: Long? = null
    @Volatile private var lastColorCorrectionTransform: ColorSpaceTransform? = null
    @Volatile private var manualKelvinActive: Boolean = false
    private val fallbackColorCorrectionTransform = ColorSpaceTransform(
        arrayOf(
            Rational(139, 100), Rational(-23, 100), Rational(-16, 100),
            Rational(-35, 100), Rational(145, 100), Rational(-10, 100),
            Rational(-7, 100), Rational(-20, 100), Rational(127, 100)
        )
    )
    private var analysisAnalyzer: FrameAnalyzer? = null
    private var selectedCameraId: String? = null
    var manualFocusMaxDiopters: Float = 0f
        private set
    @Volatile private var torchOn = false
    @Volatile private var torchStrengthLevel: Int = 2

    private val detectedFaceCount = AtomicInteger(0)
    private var faceGeneration: Int = 0
    private var currentPreviewView: PreviewView? = null
    private var reapplyPending = false
    private var focusRestoreRunnable: Runnable? = null
    private var activeManualSettings: ManualSettings = ManualSettings()
    private var activeManualMode: Boolean = false
    private var sensorManualActive: Boolean = false
    private var activeManualExposurePair: ManualExposurePair? = null
    private var aeAfLocked: Boolean = false
    private var lockedMeteringX: Float = 0f
    private var lockedMeteringY: Float = 0f
    @Volatile private var activeEvRange: Range<Int> = Range(0, 0)
    @Volatile private var activeEvStep: Float = 1f / 3f

    private val aeWaitLock = Any()
    private var aeWaitTarget: Int? = null
    private var manualWaitTarget: ManualExposurePair? = null
    private var aeWaitAction: (() -> Unit)? = null
    private var aeWaitTimeout: Runnable? = null

    var minZoomRatio: Float = 1f
        private set
    var maxZoomRatio: Float = 8f
        private set
    var isHdrExtensionAvailable: Boolean = false
        private set
    var isNightExtensionAvailable: Boolean = false
        private set
    var isBokehExtensionAvailable: Boolean = false
        private set
    var supportsManualSensor: Boolean = false
        private set
    var isUltraHdrCaptureSupported: Boolean = false
        private set
    var lastBindUsedUltraHdr: Boolean = false
        private set
    var activeLensSupportsRaw: Boolean = false
        private set
    var lastBindUsedRaw: Boolean = false
        private set
    val isAeAfLocked: Boolean
        get() = aeAfLocked

    private var currentLensFacing: Int = CameraSelector.LENS_FACING_BACK
    private var currentMode: CameraMode = CameraMode.NORMAL
    private var nightFpsRange: Range<Int>? = null
    private var videoFpsRange: Range<Int>? = null
    private var usingNightExtension: Boolean = false
    private var currentManualRanges: Triple<Range<Int>?, Range<Long>?, Range<Int>?> = Triple(null, null, null)

    // Secondary rear/front ultra-wide physical camera IDs detected via Camera2.
    private val ultraWideCameraIds = mutableMapOf<Int, String>()
    private val mainMaxZoomByFacing = mutableMapOf<Int, Float>()
    private val blockedWideCandidates = mutableMapOf<Int, String>()
    private var usingUltraWideLens: Boolean = false
    private var usingPhysicalUltraWide: Boolean = false

    fun hasUltraWideLens(lensFacing: Int): Boolean = ultraWideCameraIds.containsKey(lensFacing)

    private fun accessibleCameraIds(): Set<String> {
        val out = linkedSetOf<String>()
        val provider = cameraProvider ?: return out
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        provider.availableCameraInfos.forEach { info ->
            runCatching { Camera2CameraInfo.from(info).cameraId }.getOrNull()
                ?.takeIf { it.isNotBlank() }?.let { out += it }
            runCatching { Camera2CameraInfo.from(info).cameraCharacteristicsMap.keys.toList() }
                .getOrNull()?.forEach { out += it }
            val logicalId = runCatching { Camera2CameraInfo.from(info).cameraId }.getOrNull()
            if (logicalId != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { manager?.getCameraCharacteristics(logicalId)?.physicalCameraIds?.toList() }
                    .getOrNull()?.forEach { out += it }
            }
        }
        return out
    }

    private fun isLogicalCameraId(cameraId: String): Boolean =
        cameraProvider?.availableCameraInfos.orEmpty().any { info ->
            runCatching { Camera2CameraInfo.from(info).cameraId == cameraId }.getOrDefault(false)
        }

    private fun validateUltraWideLenses() {
        val accessible = accessibleCameraIds()
        val iter = ultraWideCameraIds.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (entry.value !in accessible) {
                blockedWideCandidates[entry.key] = entry.value
                iter.remove()
            }
        }
    }

    fun registerUltraWideLens(lensFacing: Int, cameraId: String) {
        if (cameraId.isBlank() || ultraWideCameraIds.containsKey(lensFacing)) return
        if (cameraId !in accessibleCameraIds()) {
            blockedWideCandidates[lensFacing] = cameraId
            return
        }
        ultraWideCameraIds[lensFacing] = cameraId
    }

    fun describeUltraWideStatus(): String {
        val back = ultraWideCameraIds[CameraSelector.LENS_FACING_BACK]
        if (back != null) {
            val kind = if (isLogicalCameraId(back)) "lógica" else "física via setPhysicalCameraId"
            return "Acessível: ID $back ($kind)"
        }
        val blocked = blockedWideCandidates[CameraSelector.LENS_FACING_BACK]
        return if (blocked != null) {
            "Bloqueada pelo HyperOS/HAL: candidata ID $blocked rejeitada pelo CameraX"
        } else {
            "Não exposta pelo HyperOS/HAL; 0.6× oculto"
        }
    }

    private fun scanUltraWideLenses() {
        ultraWideCameraIds.clear()
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        data class CamInfo(val id: String, val focal: Float, val maxJpegArea: Long)
        val byFacing = mutableMapOf<Int, MutableList<CamInfo>>()
        val visited = mutableSetOf<String>()
        val ids = runCatching { manager.cameraIdList }.getOrNull() ?: return

        fun inspect(id: String) {
            if (!visited.add(id)) return
            val chars = runCatching { manager.getCameraCharacteristics(id) }.getOrNull() ?: return
            val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: return
            val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
            if (caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT)) return
            // Ignore low-quality IR/aux sensors that cannot take regular stills.
            val focal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                ?.filter { it > 0f }?.minOrNull() ?: return
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
            val areas = buildList {
                runCatching { map.getOutputSizes(ImageFormat.JPEG) }.getOrNull()?.forEach { add(it.width.toLong() * it.height.toLong()) }
                runCatching { map.getOutputSizes(ImageFormat.PRIVATE) }.getOrNull()?.forEach { add(it.width.toLong() * it.height.toLong()) }
                runCatching { map.getOutputSizes(android.graphics.SurfaceTexture::class.java) }.getOrNull()?.forEach { add(it.width.toLong() * it.height.toLong()) }
            }
            val maxArea = areas.maxOrNull() ?: 0L
            if (maxArea > 0L) byFacing.getOrPut(facing) { mutableListOf() }.add(CamInfo(id, focal, maxArea))
            // Some OEMs hide physical camera IDs from cameraIdList; their IDs are still
            // listed on the logical camera and can be opened for ultra-wide framing.
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                val physical = runCatching { chars.physicalCameraIds }.getOrNull()
                physical?.filter { it.isNotBlank() && it != id }
                    ?.forEach { pid -> runCatching { inspect(pid) } }
            }
        }

        ids.forEach { runCatching { inspect(it) } }
        // HyperOS/MIUI sometimes hides auxiliary IDs from both lists; probe the usual slots.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            ((1..10) + (20..29)).map { it.toString() }.forEach { candidate ->
                if (candidate !in visited) runCatching { inspect(candidate) }
            }
        }

        fun pickWide(cams: List<CamInfo>, main: CamInfo, minArea: Long, maxFocalRatio: Float): CamInfo? =
            cams.filter {
                it.id != main.id && it.focal > 0f && it.focal <= main.focal * maxFocalRatio && it.maxJpegArea >= minArea
            }.minByOrNull { it.focal }

        for ((facing, cams) in byFacing) {
            if (cams.size < 2) continue
            val main = cams.maxByOrNull { it.maxJpegArea } ?: continue
            // Prefer a true 8MP+ ultra-wide (>= 3MP stills, <= 0.80x focal). Relax the
            // requirements slightly if the HAL reports the auxiliary at lower resolution.
            val wide = pickWide(cams, main, 3_000_000L, 0.82f)
                ?: pickWide(cams, main, 1_500_000L, 0.68f)
            if (wide != null) ultraWideCameraIds[facing] = wide.id
        }
    }

    suspend fun initialize(): DeviceDiagnostics {
        val provider = getCameraProvider()
        cameraProvider = provider
        runCatching { scanUltraWideLenses() }
        runCatching { validateUltraWideLenses() }

        extensionsManager = runCatching { getExtensionsManager(provider) }.getOrNull()
        val backSelector = CameraSelector.DEFAULT_BACK_CAMERA
        isHdrExtensionAvailable = extensionsManager?.isExtensionAvailable(backSelector, ExtensionMode.HDR) == true
        isNightExtensionAvailable = extensionsManager?.isExtensionAvailable(backSelector, ExtensionMode.NIGHT) == true
        isBokehExtensionAvailable = extensionsManager?.isExtensionAvailable(backSelector, ExtensionMode.BOKEH) == true

        return DeviceInspector.inspect(
            context = context,
            hdrSupported = isHdrExtensionAvailable,
            nightSupported = isNightExtensionAvailable,
            bokehSupported = isBokehExtensionAvailable
        )
    }

    @SuppressLint("RestrictedApi")
    @Suppress("UNUSED_PARAMETER")
    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: Int,
        mode: CameraMode,
        aspectRatio: CaptureAspectRatio,
        jpegQuality: Int,
        flash: FlashOption,
        videoQuality: VideoQuality,
        videoFps: Int = 30,
        stabilizationMode: VideoStabilizationMode = VideoStabilizationMode.OIS_EIS,
        audioSource: Int = MediaRecorder.AudioSource.CAMCORDER,
        preferHevc: Boolean = false,
        useUltraWide: Boolean = false,
        rawDngEnabled: Boolean = false,
        preferHighResolution: Boolean = true,
        showHistogram: Boolean = false,
        showZebraStripes: Boolean = false,
        showFocusPeaking: Boolean = false,
        useUltraHdr: Boolean = false,
        onBound: (minZoom: Float, maxZoom: Float, evMin: Int, evMax: Int, evStep: Float, isoRange: IntRange?, shutterRangeNs: LongRange?) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        val provider = cameraProvider ?: return
        currentLensFacing = lensFacing
        currentMode = mode
        nightFpsRange = null
        videoFpsRange = null
        val isVideoMode = mode == CameraMode.VIDEO
        var effectiveVideoFps = 30
        usingNightExtension = !isVideoMode && mode == CameraMode.NIGHT &&
            lensFacing == CameraSelector.LENS_FACING_BACK && isNightExtensionAvailable

        cancelAeWait()
        lastBindUsedUltraHdr = false
        lastBindUsedRaw = false
        activeLensSupportsRaw = false
        activeManualExposurePair = null
        sensorManualActive = false
        activeRecording?.let { runCatching { it.stop() } }
        activeRecording = null
        videoCapture = null

        currentPreviewView = previewView
        val wideId = ultraWideCameraIds[lensFacing]
        val usingWide = useUltraWide && wideId != null
        val wideIsLogical = usingWide && wideId != null &&
            provider.availableCameraInfos.any { info ->
                runCatching { Camera2CameraInfo.from(info).cameraId == wideId }.getOrDefault(false)
            }
        val usingPhysicalWide = usingWide && !wideIsLogical
        usingUltraWideLens = usingWide
        usingPhysicalUltraWide = usingPhysicalWide

        val baseSelector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()
        val coreSelector = if (usingWide && wideIsLogical) {
            CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .addCameraFilter { infos ->
                    infos.filter { info -> Camera2CameraInfo.from(info).cameraId == wideId }
                }
                .build()
        } else {
            baseSelector
        }

        // Use OEM CameraX Extensions where appropriate & available on Redmi/HyperOS (photo modes, main lens only)
        val selector = if (isVideoMode || usingWide) coreSelector else resolveSelectorForMode(coreSelector, mode, lensFacing)

        val targetAspect = if (isVideoMode) {
            AspectRatio.RATIO_16_9
        } else when (aspectRatio) {
            CaptureAspectRatio.RATIO_16_9 -> AspectRatio.RATIO_16_9
            CaptureAspectRatio.RATIO_9_16 -> AspectRatio.RATIO_16_9
            CaptureAspectRatio.RATIO_4_3, CaptureAspectRatio.RATIO_1_1 -> AspectRatio.RATIO_4_3
        }

        val aspectStrategy = AspectRatioStrategy(
            targetAspect,
            AspectRatioStrategy.FALLBACK_RULE_AUTO
        )

        val previewSelectorBuilder = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                if (isVideoMode) {
                    aspectStrategy
                } else {
                    // Photo previews use the full 4:3 sensor frame; no software
                    // 0.6x selfie crop is applied anymore.
                    AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)
                }
            )
        if (isVideoMode) {
            previewSelectorBuilder.setResolutionStrategy(
                ResolutionStrategy(
                    Size(1920, 1080),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                )
            )
        }
        val previewSelector = previewSelectorBuilder.build()

        // Always capture in 4:3 at the highest JPEG resolution (CameraX caps other
        // aspect ratios at ~1440p on this HAL). processCapturedFile crops to the
        // user's chosen frame afterwards. If the HAL rejects the maximum JPEG
        // stream, the ViewModel retries once with a conservative standard selector.
        val captureSelectorBuilder = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)
            )
        if (preferHighResolution) {
            captureSelectorBuilder
                .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                .setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
        } else {
            captureSelectorBuilder.setResolutionStrategy(
                ResolutionStrategy(
                    Size(1920, 1440),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
        }
        val captureSelector = captureSelectorBuilder.build()

        val analysisSelector = if (isVideoMode) {
            ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(640, 360),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                    )
                )
                .build()
        } else {
            ResolutionSelector.Builder()
                .setAspectRatioStrategy(aspectStrategy)
                .build()
        }

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(previewSelector)

        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val activeCameraId = when {
            usingWide && wideId != null -> wideId
            else -> provider.availableCameraInfos
                .firstOrNull { it.lensFacing == lensFacing }
                ?.let { runCatching { Camera2CameraInfo.from(it).cameraId }.getOrNull() }
        }
        selectedCameraId = activeCameraId
        val stillCameraInfo = provider.availableCameraInfos.firstOrNull { it.lensFacing == lensFacing }
        val activeInfo = selectedCameraInfo(lensFacing) ?: stillCameraInfo
        val activeChars = activeCameraId?.let {
            runCatching { cameraManager?.getCameraCharacteristics(it) }.getOrNull()
        }
        val rawCapability = activeChars
            ?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true
        val streamMap = activeChars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val rawSizeCount = runCatching {
            streamMap?.getOutputSizes(ImageFormat.RAW_SENSOR)?.size ?: 0
        }.getOrDefault(0)
        val maxResStreamMap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                activeChars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION)
            }.getOrNull()
        } else null
        val maxRawSizeCount = runCatching {
            maxResStreamMap?.getOutputSizes(ImageFormat.RAW_SENSOR)?.size ?: 0
        }.getOrDefault(0)
        val lensRawSupported = RawCapabilityPolicy.lensSupportsRaw(
            hasRawCapability = rawCapability,
            rawSizeCount = rawSizeCount,
            maxResolutionRawSizeCount = maxRawSizeCount
        )
        val rawJpegOutputSupported = activeInfo != null && runCatching {
            RawCapabilityPolicy.cameraOutputSupportsRawJpeg(
                supportedOutputFormats = ImageCapture.getImageCaptureCapabilities(activeInfo)
                    .supportedOutputFormats,
                rawJpegFormat = ImageCapture.OUTPUT_FORMAT_RAW_JPEG
            )
        }.getOrDefault(false)
        activeLensSupportsRaw = lensRawSupported && rawJpegOutputSupported
        val usingRaw = !isVideoMode && rawDngEnabled && activeLensSupportsRaw
        lastBindUsedRaw = usingRaw
        isUltraHdrCaptureSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            !usingWide && stillCameraInfo != null && runCatching {
                ImageCapture.getImageCaptureCapabilities(stillCameraInfo)
                    .supportedOutputFormats
                    .contains(ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR)
            }.getOrDefault(false)
        val usingUltraHdr = !usingRaw && useUltraHdr && !usingWide && isUltraHdrCaptureSupported
        lastBindUsedUltraHdr = usingUltraHdr
        zebraMaskEnabled = showZebraStripes
        peakingMaskEnabled = showFocusPeaking
        val faceModes = activeChars?.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES)
        val maxFaces = activeChars?.get(CameraCharacteristics.STATISTICS_INFO_MAX_FACE_COUNT) ?: 0
        val faceStatsSupported = !isVideoMode &&
            faceModes?.contains(CameraCharacteristics.STATISTICS_FACE_DETECT_MODE_SIMPLE) == true &&
            maxFaces > 0
        val activeArray = activeChars?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            ?: Rect(0, 0, 0, 0)
        val sensorOrientation = activeChars?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90

        faceGeneration++
        detectedFaceCount.set(0)
        onFaces(emptyList())
        val currentFaceGeneration = faceGeneration
        val previewInterop = Camera2Interop.Extender(previewBuilder)
        if (usingPhysicalWide && wideId != null) {
            previewInterop.setPhysicalCameraId(wideId)
        }
        // Preview keeps only AF mode; OIS/EIS are handled by CameraX VideoCapture to
        // avoid conflicting Camera2 overrides on MediaTek HALs.
        if (!usingWide) {
            previewInterop.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                if (isVideoMode) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }
        if (!isVideoMode) {
            if (faceStatsSupported) {
                previewInterop.setCaptureRequestOption(
                    CaptureRequest.STATISTICS_FACE_DETECT_MODE,
                    CaptureRequest.STATISTICS_FACE_DETECT_MODE_SIMPLE
                )
            }
            previewInterop.setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    handleAeStateResult(result)
                    result.get(CaptureResult.SENSOR_SENSITIVITY)?.takeIf { it > 0 }?.let {
                        lastMeteredIso = it
                    }
                    result.get(CaptureResult.SENSOR_EXPOSURE_TIME)?.takeIf { it > 0L }?.let {
                        lastMeteredShutterNs = it
                    }
                    if (!manualKelvinActive) {
                        result.get(CaptureResult.COLOR_CORRECTION_TRANSFORM)
                            ?.takeIf { isUsableCcm(it) }
                            ?.let { lastColorCorrectionTransform = it }
                    }
                    if (!faceStatsSupported) return
                    val faces = result.get(CaptureResult.STATISTICS_FACES) ?: return
                    val crop = result.get(CaptureResult.SCALER_CROP_REGION)
                    val mapped = faces.mapNotNull { face ->
                        val bounds = mapFaceRect(
                            faceBounds = face.bounds,
                            crop = crop,
                            activeArray = activeArray,
                            sensorOrientation = sensorOrientation,
                            mirror = lensFacing == CameraSelector.LENS_FACING_FRONT,
                            previewView = previewView
                        )
                        if (bounds.width() > 0.005f && bounds.height() > 0.005f) {
                            TrackedFace(face.id, bounds, face.score)
                        } else null
                    }
                    mainExecutor.execute {
                        if (currentFaceGeneration == faceGeneration) {
                            detectedFaceCount.set(mapped.size)
                            onFaces(mapped)
                        }
                    }
                }
            })
        }

        // Camera2 still-capture pipeline (photo modes only)
        val capture: ImageCapture? = if (isVideoMode) {
            null
        } else {
            val latencyProfile = PhotoCapturePolicy.resolveLatencyProfile(
                mode = mode,
                rawDngEnabled = rawDngEnabled,
                usingUltraHdr = usingUltraHdr,
                usingUltraWide = usingWide,
                zslSupported = isZslSupported(stillCameraInfo)
            )
            val fastCapture = latencyProfile != PhotoCapturePolicy.LatencyProfile.MAXIMIZE_QUALITY
            val captureBuilder = ImageCapture.Builder()
                .setResolutionSelector(captureSelector)
                .setCaptureMode(captureModeForLatency(latencyProfile))
                .setJpegQuality(jpegQuality.coerceIn(85, 100))
                .setOutputFormat(
                    when {
                        usingUltraHdr -> ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR
                        usingRaw -> ImageCapture.OUTPUT_FORMAT_RAW_JPEG
                        else -> ImageCapture.OUTPUT_FORMAT_JPEG
                    }
                )
                .setFlashMode(
                    when (flash) {
                        FlashOption.OFF -> ImageCapture.FLASH_MODE_OFF
                        FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
                        FlashOption.ON -> ImageCapture.FLASH_MODE_ON
                    }
                )

            if (usingPhysicalWide && wideId != null) {
                Camera2Interop.Extender(captureBuilder).setPhysicalCameraId(wideId)
            }
            if (!usingWide) {
                val captureInterop = Camera2Interop.Extender(captureBuilder)
                captureInterop.setCaptureRequestOption(
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                )
                captureInterop.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
                captureInterop.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_ANTIBANDING_MODE,
                    CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO
                )
                captureInterop.setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                )
                if (!fastCapture) {
                    captureInterop.setCaptureRequestOption(
                        CaptureRequest.HOT_PIXEL_MODE,
                        CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY
                    )
                    captureInterop.setCaptureRequestOption(
                        CaptureRequest.EDGE_MODE,
                        CaptureRequest.EDGE_MODE_HIGH_QUALITY
                    )
                    captureInterop.setCaptureRequestOption(
                        CaptureRequest.NOISE_REDUCTION_MODE,
                        CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
                    )
                    captureInterop.setCaptureRequestOption(
                        CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE,
                        CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY
                    )
                }
            }
            captureBuilder.build()
        }

        // Camera2-based high-quality video pipeline (VIDEO mode only)
        val videoUseCase: VideoCapture<Recorder>? = if (isVideoMode) {
            val quality = when (videoQuality) {
                VideoQuality.UHD -> Quality.UHD
                VideoQuality.FHD -> Quality.FHD
                VideoQuality.HD -> Quality.HD
            }
            val supportedFps = getSupportedVideoFps(lensFacing, videoQuality)
            val fps = if (supportedFps.contains(videoFps)) videoFps else 30
            effectiveVideoFps = fps
            val requestedFpsRange = resolveFpsRange(lensFacing, fps)
            videoFpsRange = requestedFpsRange
            Log.i(
                "CameraVideo",
                "fps range=$requestedFpsRange requested=$videoFps chosen=$fps quality=$videoQuality lens=$lensFacing supported=$supportedFps"
            )
            val selectedInfo = selectedCameraInfo(lensFacing)
            val stabilizationSupported = !usingWide && selectedInfo != null &&
                runCatching { Recorder.getVideoCapabilities(selectedInfo).isStabilizationSupported() }
                    .getOrDefault(false)
            // Bitrate tuned for the Helio G99 encoder: ~20 Mbps at 1080p30, 28–35 Mbps at
            // 1080p60, and 42 Mbps only when the device genuinely advertises 4K capture.
            val bitrate = when (videoQuality) {
                VideoQuality.UHD -> 42_000_000
                VideoQuality.FHD -> if (fps >= 60) 32_000_000 else 20_000_000
                VideoQuality.HD -> if (fps >= 60) 18_000_000 else 10_000_000
            }
            val recorder = Recorder.Builder()
                .setAudioSource(audioSource)
                .setQualitySelector(
                    QualitySelector.from(
                        quality,
                        FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                    )
                )
                .setTargetVideoEncodingBitRate(bitrate)
                .build()
            val videoBuilder = VideoCapture.Builder(recorder)
            if (requestedFpsRange != null) {
                videoBuilder.setTargetFrameRate(requestedFpsRange)
            }
            videoBuilder.setVideoStabilizationEnabled(
                stabilizationMode != VideoStabilizationMode.OFF && stabilizationSupported && fps < 60
            )
            val videoInterop = Camera2Interop.Extender(videoBuilder)
            if (usingPhysicalWide && wideId != null) {
                videoInterop.setPhysicalCameraId(wideId)
            }
            // Continuous-video AF avoids focus hunting; leave FPS, stabilization and
            // hot-pixel correction to CameraX/VideoCapture so they do not fight the HAL.
            videoInterop.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            )
            videoInterop.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_ANTIBANDING_MODE,
                CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO
            )
            videoBuilder.build()
        } else {
            null
        }

        videoFpsRange?.let { previewBuilder.setTargetFrameRate(it) }

        val preview = previewBuilder.build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }

        val needVideoAnalysis = isVideoMode && effectiveVideoFps < 60 &&
            (showHistogram || showZebraStripes || showFocusPeaking)
        val analysis: ImageAnalysis? = if (isVideoMode && !needVideoAnalysis) {
            analysisAnalyzer = null
            null
        } else {
            val analysisBuilder = ImageAnalysis.Builder()
                .setResolutionSelector(analysisSelector)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            if (usingPhysicalWide && wideId != null) {
                Camera2Interop.Extender(analysisBuilder).setPhysicalCameraId(wideId)
            }
            analysisBuilder.build()
                .also {
                    val analyzer = FrameAnalyzer(
                        faceCountProvider = { detectedFaceCount.get() },
                        onAnalysis = onAnalysis,
                        zebraEnabled = showZebraStripes,
                        peakingEnabled = showFocusPeaking
                    )
                    analysisAnalyzer = analyzer
                    it.setAnalyzer(analysisExecutor) { image ->
                        analyzer.analyze(image)
                    }
                }
        }

        lastMeteredIso = null
        lastMeteredShutterNs = null
        lastColorCorrectionTransform = null
        manualKelvinActive = activeManualSettings.kelvin != null && !usingUltraWideLens
        val initialPreviewRotation = previewView.display?.rotation ?: Surface.ROTATION_0
        previewTargetRotation = initialPreviewRotation
        runCatching { preview.targetRotation = initialPreviewRotation }
        runCatching { capture?.targetRotation = targetRotation }
        runCatching { videoUseCase?.targetRotation = targetRotation }

        try {
            provider.unbindAll()
            val camera: Camera = if (isVideoMode && videoUseCase != null) {
                // Video normally uses Preview + VideoCapture only. ImageAnalysis at 640x360
                // is added exclusively when histogram/zebra/peaking overlays need it.
                if (analysis != null) {
                    try {
                        provider.bindToLifecycle(lifecycleOwner, coreSelector, preview, videoUseCase, analysis)
                    } catch (_: Throwable) {
                        provider.unbindAll()
                        provider.bindToLifecycle(lifecycleOwner, coreSelector, preview, videoUseCase)
                    }
                } else {
                    provider.bindToLifecycle(lifecycleOwner, coreSelector, preview, videoUseCase)
                }
            } else if (capture != null && analysis != null) {
                try {
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, analysis)
                } catch (_: Throwable) {
                    // Fallback without extensions if OEM rejects ImageAnalysis combined with ExtensionMode
                    provider.unbindAll()
                    try {
                        provider.bindToLifecycle(lifecycleOwner, coreSelector, preview, capture, analysis)
                    } catch (_: Throwable) {
                        // Last resort: some HALs reject high-res JPEG + Analysis together
                        provider.unbindAll()
                        provider.bindToLifecycle(lifecycleOwner, coreSelector, preview, capture)
                    }
                }
            } else {
                throw IllegalStateException("Nenhum caso de uso disponível para o modo selecionado")
            }

            activeCamera = camera
            previewUseCase = preview
            imageCapture = capture
            videoCapture = videoUseCase
            analysisUseCase = analysis

            // In video mode the flash button controls the torch for the back lens.
            torchOn = isVideoMode && flash == FlashOption.ON &&
                lensFacing == CameraSelector.LENS_FACING_BACK && !usingWide
            applyTorchState()

            val zoomState = camera.cameraInfo.zoomState.value
            val nativeMin = zoomState?.minZoomRatio ?: 1f
            val nativeMax = (zoomState?.maxZoomRatio ?: 8f).coerceAtMost(10f)
            if (usingWide) {
                // Logical 0.6x on the physical ultra-wide sensor (native 1x there = 0.6x
                // relative to the main 23mm camera). Keep the main lens' max zoom for the UI.
                minZoomRatio = minOf(0.6f, nativeMin)
                maxZoomRatio = mainMaxZoomByFacing[lensFacing] ?: 8f
            } else {
                minZoomRatio = when {
                    nativeMin < 1f -> minOf(nativeMin, 0.6f)
                    ultraWideCameraIds.containsKey(lensFacing) -> 0.6f
                    else -> nativeMin.coerceAtLeast(1f)
                }
                maxZoomRatio = nativeMax
                mainMaxZoomByFacing[lensFacing] = nativeMax
            }

            val evState = runCatching { camera.cameraInfo.exposureState }.getOrNull()
            val charEvRange = runCatching {
                activeChars?.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
            }.getOrNull()
            val charEvStep = runCatching {
                activeChars?.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
            }.getOrNull()
            val evRange = charEvRange
                ?: evState?.exposureCompensationRange
                ?: Range(0, 0)
            val evStep = charEvStep?.toFloat()?.takeIf { it > 0f }
                ?: evState?.exposureCompensationStep?.toFloat()?.takeIf { it > 0f }
                ?: (1f / 3f)
            activeEvRange = evRange
            activeEvStep = evStep
            val evMin = evRange.lower
            val evMax = evRange.upper

            // Read Camera2 sensor ISO and shutter speed ranges
            var isoRange: IntRange? = null
            var shutterRangeNs: LongRange? = null
            runCatching {
                val c2Info = Camera2CameraInfo.from(camera.cameraInfo)
                val caps = c2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                supportsManualSensor = caps?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) == true
                val rIso = c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                val rExp = c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                if (rIso != null) isoRange = rIso.lower..rIso.upper.coerceAtMost(6400)
                if (rExp != null) shutterRangeNs = rExp.lower.coerceAtLeast(125_000L)..rExp.upper.coerceAtMost(1_000_000_000L)
                currentManualRanges = Triple(evRange, rExp, rIso)
                val minFocus = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
                manualFocusMaxDiopters = if (supportsManualSensor && !usingUltraWideLens) {
                    minFocus.coerceIn(0f, 15f)
                } else 0f
                // Night mode: pick the FPS range with the longest allowed exposure
                // (lowest min FPS, still capped at >= 10 fps and >= 24 fps max).
                val fpsRanges = c2Info.getCameraCharacteristic(
                    CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES
                )
                nightFpsRange = fpsRanges
                    ?.filter { it.upper >= 24 && it.lower >= 10 && it.lower < it.upper }
                    ?.minByOrNull { it.lower }
            }

            if (aeAfLocked) restoreAeAfLock()
            syncPreviewRotation()
            onBound(minZoomRatio, maxZoomRatio, evMin, evMax, evStep, isoRange, shutterRangeNs)
        } catch (t: Throwable) {
            onError(t)
        }
    }

    private fun mapFaceRect(
        faceBounds: Rect,
        crop: Rect?,
        activeArray: Rect,
        sensorOrientation: Int,
        mirror: Boolean,
        previewView: PreviewView
    ): RectF {
        val base = if (activeArray.width() > 0 && activeArray.height() > 0) activeArray else faceBounds
        val region = crop?.takeIf { it.width() > 0 && it.height() > 0 } ?: base
        val pvWidth = previewView.width.takeIf { it > 0 }
            ?: context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val pvHeight = previewView.height.takeIf { it > 0 }
            ?: context.resources.displayMetrics.heightPixels.coerceAtLeast(1)
        val targetAspect = pvWidth.toFloat() / pvHeight.coerceAtLeast(1)
        val targetDegrees = when (previewTargetRotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        val normalizedSensor = ((sensorOrientation % 360) + 360) % 360
        val rotation = if (mirror) {
            (normalizedSensor - targetDegrees + 360) % 360
        } else {
            (normalizedSensor + targetDegrees) % 360
        }
        val sourceAspect = if (rotation % 180 == 0) {
            base.width().toFloat() / base.height().coerceAtLeast(1)
        } else {
            base.height().toFloat() / base.width().coerceAtLeast(1)
        }
        fun transform(px: Float, py: Float): Pair<Float, Float> {
            val u = ((px - region.left) / region.width().coerceAtLeast(1)).coerceIn(0f, 1f)
            val v = ((py - region.top) / region.height().coerceAtLeast(1)).coerceIn(0f, 1f)
            val rotated = when (rotation) {
                90 -> (1f - v) to u
                180 -> (1f - u) to (1f - v)
                270 -> v to (1f - u)
                else -> u to v
            }
            var x = if (mirror) 1f - rotated.first else rotated.first
            var y = rotated.second
            if (sourceAspect > targetAspect) {
                x = (x - 0.5f) * (sourceAspect / targetAspect) + 0.5f
            } else if (sourceAspect < targetAspect) {
                y = (y - 0.5f) * (targetAspect / sourceAspect) + 0.5f
            }
            return x to y
        }
        val p1 = transform(faceBounds.left.toFloat(), faceBounds.top.toFloat())
        val p2 = transform(faceBounds.right.toFloat(), faceBounds.bottom.toFloat())
        return RectF(
            minOf(p1.first, p2.first),
            minOf(p1.second, p2.second),
            maxOf(p1.first, p2.first),
            maxOf(p1.second, p2.second)
        )
    }

    private fun resolveSelectorForMode(
        baseSelector: CameraSelector,
        mode: CameraMode,
        lensFacing: Int
    ): CameraSelector {
        val ext = extensionsManager ?: return baseSelector
        if (lensFacing != CameraSelector.LENS_FACING_BACK) return baseSelector
        val desiredExtension = when (mode) {
            CameraMode.NIGHT -> if (isNightExtensionAvailable) ExtensionMode.NIGHT else null
            // Portrait uses the built-in software bokeh (FX 0..16) so blur keeps adjustable
            CameraMode.PORTRAIT -> null
            CameraMode.NORMAL -> null
            // Auto IA is single-frame by default; OEM HDR extensions add their own latency.
            CameraMode.AUTO_PRO -> null
            CameraMode.FIP -> null
            CameraMode.MANUAL -> null
            CameraMode.VIDEO -> null
        } ?: return baseSelector
        return runCatching {
            ext.getExtensionEnabledCameraSelector(baseSelector, desiredExtension)
        }.getOrDefault(baseSelector)
    }

    private fun isZslSupported(info: CameraInfo?): Boolean =
        info != null && runCatching { info.isZslSupported() }.getOrDefault(false)

    private fun captureModeForLatency(profile: PhotoCapturePolicy.LatencyProfile): Int = when (profile) {
        PhotoCapturePolicy.LatencyProfile.ZERO_SHUTTER_LAG -> ImageCapture.CAPTURE_MODE_ZERO_SHUTTER_LAG
        PhotoCapturePolicy.LatencyProfile.MINIMIZE_LATENCY -> ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
        PhotoCapturePolicy.LatencyProfile.MAXIMIZE_QUALITY -> ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
    }

    private fun isUsableCcm(transform: ColorSpaceTransform): Boolean {
        var diagSum = 0f
        var diagDiff = 0f
        var offSum = 0f
        for (row in 0..2) {
            for (col in 0..2) {
                val v = transform.getElement(row, col).toFloat()
                if (!v.isFinite()) return false
                if (row == col) {
                    diagSum += abs(v)
                    diagDiff += abs(v - 1f)
                } else {
                    offSum += abs(v)
                }
            }
        }
        return diagSum > 0.2f && (diagDiff > 0.02f || offSum > 0.01f)
    }

    private fun reapplyActiveControls() {
        if (activeCamera == null || aeAfLocked) return
        applyManualSettings(activeManualSettings, activeManualMode)
    }

    private fun scheduleReapplyControls(delayMs: Long = 140L) {
        if (activeRecording != null || aeAfLocked || reapplyPending) return
        reapplyPending = true
        mainHandler.postDelayed({
            reapplyPending = false
            if (activeRecording == null) reapplyActiveControls()
        }, delayMs)
    }

    fun setZoomRatio(ratio: Float) {
        val clamped = ratio.coerceIn(minZoomRatio, maxZoomRatio)
        val camera = activeCamera ?: return
        val nativeZoom = camera.cameraInfo.zoomState.value
        val actual = if (usingUltraWideLens) {
            val nativeMax = nativeZoom?.maxZoomRatio ?: 8f
            (clamped / 0.6f).coerceIn(1f, nativeMax)
        } else {
            clamped.coerceAtLeast(nativeZoom?.minZoomRatio ?: 1f)
        }
        camera.cameraControl.setZoomRatio(actual).addListener({
            if (activeRecording == null) scheduleReapplyControls(140L)
        }, mainExecutor)
    }

    fun setFlashMode(flash: FlashOption) {
        imageCapture?.flashMode = when (flash) {
            FlashOption.OFF -> ImageCapture.FLASH_MODE_OFF
            FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
            FlashOption.ON -> ImageCapture.FLASH_MODE_ON
        }
    }

    private fun buildRequestOptions(
        manual: ManualSettings,
        isManualMode: Boolean,
        evIndex: Int,
        manualPair: ManualExposurePair? = null,
        manualSensor: Boolean = false
    ): CaptureRequestOptions {
        val options = CaptureRequestOptions.Builder()
        applyCommonRequestOptions(options, manual, isManualMode)
        if (manualSensor && manualPair != null) {
            options.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_OFF
            )
            options.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, manualPair.iso)
            options.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, manualPair.shutterNs)
        } else {
            options.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_ON
            )
            options.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                evIndex
            )
        }
        return options.build()
    }

    private fun atomicAeOptions(evIndex: Int): CaptureRequestOptions =
        buildRequestOptions(activeManualSettings, activeManualMode, evIndex)

    private fun resolveExposurePair(manual: ManualSettings): ManualExposurePair =
        ManualExposureSolver.resolve(
            manualIso = manual.iso,
            manualShutterNs = manual.shutterSpeedNs,
            isoRange = currentManualRanges.third?.let { it.lower..it.upper },
            exposureRange = currentManualRanges.second?.let { it.lower..it.upper },
            lastMeteredIso = lastMeteredIso,
            lastMeteredShutterNs = lastMeteredShutterNs
        ) ?: ManualExposurePair(manual.iso ?: 200, manual.shutterSpeedNs ?: 16_666_667L)

    fun setExposureCompensationIndex(index: Int) {
        val camera = activeCamera ?: return
        val range = activeEvRange
        if (range.lower == 0 && range.upper == 0) return
        val clamped = index.coerceIn(range.lower, range.upper)
        activeManualSettings = activeManualSettings.copy(evIndex = clamped)
        if (aeAfLocked) return
        if (usingUltraWideLens) {
            runCatching { camera.cameraControl.setExposureCompensationIndex(clamped) }
            return
        }
        val pair = if (sensorManualActive) {
            activeManualExposurePair ?: resolveExposurePair(activeManualSettings).also {
                activeManualExposurePair = it
            }
        } else null
        val options = buildRequestOptions(
            manual = activeManualSettings,
            isManualMode = activeManualMode,
            evIndex = clamped,
            manualPair = pair,
            manualSensor = sensorManualActive
        )
        runCatching {
            Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(options)
        }
    }

    /**
     * Applies an exposure-compensation index and waits for the CameraX future,
     * then for CONTROL_AE_STATE_CONVERGED (with a safe timeout), so bracket
     * frames are not shot with a stale or still-settling AE state.
     */
    fun applyExposureCompensationAndCapture(
        index: Int,
        outputFile: File,
        onSaved: (File) -> Unit,
        onError: (Throwable) -> Unit,
        baseEvIndex: Int = activeManualSettings.evIndex
    ) {
        val camera = activeCamera
        if (camera == null || (activeEvRange.lower == 0 && activeEvRange.upper == 0) || aeAfLocked) {
            takePhotoToFile(outputFile, onSaved, onError)
            return
        }
        val clamped = index.coerceIn(activeEvRange.lower, activeEvRange.upper)
        if (sensorManualActive) {
            val basePair = activeManualExposurePair ?: resolveExposurePair(activeManualSettings).also {
                activeManualExposurePair = it
            }
            val deltaEv = (clamped - baseEvIndex) * activeEvStep
            val targetPair = ManualBracketExposure.scale(
                base = basePair,
                deltaEv = deltaEv,
                isoRange = currentManualRanges.third?.let { it.lower..it.upper },
                exposureRangeNs = currentManualRanges.second?.let { it.lower..it.upper }
            )
            val options = buildRequestOptions(
                manual = activeManualSettings,
                isManualMode = activeManualMode,
                evIndex = clamped,
                manualPair = targetPair,
                manualSensor = true
            )
            val future = runCatching {
                Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(options)
            }.getOrElse {
                onError(it)
                return
            }
            future.addListener({
                waitForManualExposureThenCapture(targetPair) {
                    runCatching { takePhotoToFile(outputFile, onSaved, onError) }
                        .onFailure { onError(it) }
                }
            }, mainExecutor)
            return
        }
        val future = if (usingUltraWideLens) {
            camera.cameraControl.setExposureCompensationIndex(clamped)
        } else {
            Camera2CameraControl.from(camera.cameraControl)
                .setCaptureRequestOptions(atomicAeOptions(clamped))
        }
        future.addListener({
            waitForAeThenCapture(clamped) {
                runCatching { takePhotoToFile(outputFile, onSaved, onError) }
                    .onFailure { onError(it) }
            }
        }, mainExecutor)
    }

    private fun handleAeStateResult(result: TotalCaptureResult) {
        val action: (() -> Unit)
        synchronized(aeWaitLock) {
            val evTarget = aeWaitTarget
            val manualTarget = manualWaitTarget
            if (evTarget == null && manualTarget == null) return
            val ready = if (manualTarget != null) {
                manualExposureMatches(result, manualTarget)
            } else {
                val appliedEv = result.get(CaptureResult.CONTROL_AE_EXPOSURE_COMPENSATION)
                val aeState = result.get(CaptureResult.CONTROL_AE_STATE)
                val converged = aeState == CaptureResult.CONTROL_AE_STATE_CONVERGED ||
                    aeState == CaptureResult.CONTROL_AE_STATE_LOCKED
                appliedEv == evTarget && converged
            }
            if (!ready) return
            action = aeWaitAction ?: return
            aeWaitTarget = null
            manualWaitTarget = null
            aeWaitTimeout?.let { mainHandler.removeCallbacks(it) }
            aeWaitTimeout = null
        }
        mainHandler.postDelayed({
            var pending: (() -> Unit)? = null
            synchronized(aeWaitLock) {
                if (aeWaitAction === action) {
                    pending = aeWaitAction
                    aeWaitAction = null
                }
            }
            pending?.invoke()
        }, 28L)
    }

    private fun manualExposureMatches(
        result: TotalCaptureResult,
        target: ManualExposurePair
    ): Boolean {
        val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: return false
        val shutter = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return false
        val isoOk = abs(iso - target.iso) <= maxOf(1, target.iso / 50)
        val shutterOk = abs(shutter - target.shutterNs) <= maxOf(1000L, target.shutterNs / 50)
        return isoOk && shutterOk
    }

    private fun waitForAeThenCapture(targetEvIndex: Int, action: () -> Unit) =
        armWait(targetEvIndex, null, action)

    private fun waitForManualExposureThenCapture(target: ManualExposurePair, action: () -> Unit) =
        armWait(null, target, action)

    private fun armWait(
        targetEvIndex: Int?,
        targetPair: ManualExposurePair?,
        action: () -> Unit
    ) {
        val timeout = Runnable {
            var pending: (() -> Unit)? = null
            synchronized(aeWaitLock) {
                if (aeWaitAction === action) {
                    pending = aeWaitAction
                    aeWaitTarget = null
                    manualWaitTarget = null
                    aeWaitAction = null
                    aeWaitTimeout = null
                }
            }
            pending?.invoke()
        }
        synchronized(aeWaitLock) {
            aeWaitTimeout?.let { mainHandler.removeCallbacks(it) }
            aeWaitTarget = targetEvIndex
            manualWaitTarget = targetPair
            aeWaitAction = action
            aeWaitTimeout = timeout
        }
        mainHandler.postDelayed(timeout, BracketAe.TIMEOUT_MS)
    }

    private fun cancelAeWait() {
        synchronized(aeWaitLock) {
            aeWaitTimeout?.let { mainHandler.removeCallbacks(it) }
            aeWaitTarget = null
            manualWaitTarget = null
            aeWaitAction = null
            aeWaitTimeout = null
        }
    }

    fun tapToFocus(previewView: PreviewView, x: Float, y: Float, lockFocus: Boolean = false) {
        val camera = activeCamera ?: return
        focusRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        focusRestoreRunnable = null
        aeAfLocked = lockFocus
        if (lockFocus) {
            lockedMeteringX = x
            lockedMeteringY = y
        } else {
            lockedMeteringX = 0f
            lockedMeteringY = 0f
        }
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val actionBuilder = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB
        )
        if (lockFocus) {
            actionBuilder.disableAutoCancel()
        } else {
            actionBuilder.setAutoCancelDuration(4, TimeUnit.SECONDS)
            val restore = Runnable {
                focusRestoreRunnable = null
                reapplyActiveControls()
            }
            focusRestoreRunnable = restore
            mainHandler.postDelayed(restore, 4300L)
        }
        camera.cameraControl.startFocusAndMetering(actionBuilder.build())
    }

    private fun restoreAeAfLock() {
        val camera = activeCamera ?: return
        val pv = currentPreviewView ?: return
        val width = pv.width.takeIf { it > 0 } ?: 1
        val height = pv.height.takeIf { it > 0 } ?: 1
        val x = lockedMeteringX.takeIf { it > 0f }?.coerceIn(0f, width.toFloat())
            ?: (width / 2f)
        val y = lockedMeteringY.takeIf { it > 0f }?.coerceIn(0f, height.toFloat())
            ?: (height / 2f)
        val point = pv.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB
        ).disableAutoCancel().build()
        runCatching { camera.cameraControl.startFocusAndMetering(action) }
    }

    fun focusOnFace(xNorm: Float, yNorm: Float) {
        if (aeAfLocked) return
        val camera = activeCamera ?: return
        val pv = currentPreviewView ?: return
        if (pv.width <= 0 || pv.height <= 0) return
        val point = pv.meteringPointFactory.createPoint(
            (xNorm.coerceIn(0f, 1f)) * pv.width,
            (yNorm.coerceIn(0f, 1f)) * pv.height
        )
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        ).setAutoCancelDuration(2, TimeUnit.SECONDS).build()
        camera.cameraControl.startFocusAndMetering(action)
    }

    fun cancelFocusLock(reapply: Boolean = true) {
        focusRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        focusRestoreRunnable = null
        aeAfLocked = false
        lockedMeteringX = 0f
        lockedMeteringY = 0f
        activeCamera?.cameraControl?.cancelFocusAndMetering()
        if (reapply) scheduleReapplyControls(90L)
    }

    private fun applyCommonRequestOptions(
        builder: CaptureRequestOptions.Builder,
        manual: ManualSettings,
        isManualMode: Boolean
    ) {
        val kelvin = manual.kelvin?.coerceIn(2000, 9000)
        manualKelvinActive = kelvin != null
        if (kelvin != null) {
            val gains = KelvinWhiteBalance.gains(kelvin)
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AWB_MODE,
                CaptureRequest.CONTROL_AWB_MODE_OFF
            )
            builder.setCaptureRequestOption(
                CaptureRequest.COLOR_CORRECTION_MODE,
                CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX
            )
            builder.setCaptureRequestOption(
                CaptureRequest.COLOR_CORRECTION_GAINS,
                RggbChannelVector(gains.red, gains.green, gains.green, gains.blue)
            )
            builder.setCaptureRequestOption(
                CaptureRequest.COLOR_CORRECTION_TRANSFORM,
                lastColorCorrectionTransform ?: fallbackColorCorrectionTransform
            )
        } else {
            val awbMode = when (manual.wbMode) {
                WhiteBalanceMode.AUTO -> CaptureRequest.CONTROL_AWB_MODE_AUTO
                WhiteBalanceMode.DAYLIGHT -> CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT
                WhiteBalanceMode.CLOUDY -> CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
                WhiteBalanceMode.TUNGSTEN -> CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT
                WhiteBalanceMode.FLUORESCENT -> CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT
            }
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, awbMode)
        }

        if (currentMode == CameraMode.NIGHT && !isManualMode && !usingNightExtension) {
            nightFpsRange?.let {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it)
            }
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_ANTIBANDING_MODE,
                CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO
            )
            builder.setCaptureRequestOption(
                CaptureRequest.NOISE_REDUCTION_MODE,
                CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
            )
            builder.setCaptureRequestOption(
                CaptureRequest.EDGE_MODE,
                CaptureRequest.EDGE_MODE_HIGH_QUALITY
            )
            builder.setCaptureRequestOption(
                CaptureRequest.HOT_PIXEL_MODE,
                CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY
            )
        }

        val manualFocus = manual.manualFocus
        if (manualFocus != null && manualFocusMaxDiopters > 0f) {
            val clampedFocus = manualFocus.coerceIn(0f, manualFocusMaxDiopters)
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_OFF
            )
            builder.setCaptureRequestOption(
                CaptureRequest.LENS_FOCUS_DISTANCE,
                clampedFocus
            )
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                if (currentMode == CameraMode.VIDEO) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }

        if (currentMode == CameraMode.VIDEO) {
            videoFpsRange?.let {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it)
            }
        }
    }

    fun applyManualSettings(manual: ManualSettings, isManualMode: Boolean) {
        val previousManual = activeManualSettings
        activeManualSettings = manual
        activeManualMode = isManualMode
        val camera = activeCamera ?: return
        if (aeAfLocked) return
        // Ultra-wide auxiliary cameras usually expose a restricted LEGACY request set:
        // apply EV through CameraX and let it handle AWB/AF.
        if (usingUltraWideLens) {
            sensorManualActive = false
            manualKelvinActive = false
            activeManualExposurePair = null
            val range = activeEvRange
            if (range.lower != 0 || range.upper != 0) {
                runCatching {
                    camera.cameraControl.setExposureCompensationIndex(
                        manual.evIndex.coerceIn(range.lower, range.upper)
                    )
                }
            }
            return
        }

        val manualSensor = isManualMode && supportsManualSensor &&
            (manual.iso != null || manual.shutterSpeedNs != null)
        val exposureInputsChanged = manual.iso != previousManual.iso ||
            manual.shutterSpeedNs != previousManual.shutterSpeedNs
        val pair = if (manualSensor) {
            if (!exposureInputsChanged) {
                activeManualExposurePair
            } else null
        } else null
        val resolvedPair = if (manualSensor) {
            pair ?: resolveExposurePair(manual).also { activeManualExposurePair = it }
        } else {
            activeManualExposurePair = null
            null
        }
        sensorManualActive = manualSensor
        val options = buildRequestOptions(
            manual = manual,
            isManualMode = isManualMode,
            evIndex = manual.evIndex,
            manualPair = resolvedPair,
            manualSensor = manualSensor
        )
        runCatching {
            Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(options)
        }
    }

    fun takePhotoWithRawToFiles(
        jpegFile: File,
        rawFile: File,
        onSaved: (File) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        val capture = imageCapture
        if (capture == null || !lastBindUsedRaw) {
            onError(IllegalStateException("RAW/DNG não está ativo nesta lente"))
            return
        }
        val jpegOptions = ImageCapture.OutputFileOptions.Builder(jpegFile).build()
        val rawOptions = ImageCapture.OutputFileOptions.Builder(rawFile).build()
        capture.takePicture(
            jpegOptions,
            rawOptions,
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    reapplyActiveControls()
                    onSaved(jpegFile)
                }
                override fun onError(exception: ImageCaptureException) {
                    reapplyActiveControls()
                    onError(exception)
                }
            }
        )
    }

    fun takePhotoToFile(
        outputFile: File,
        onSaved: (File) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        val capture = imageCapture
        if (capture == null) {
            onError(IllegalStateException("Câmera ainda não está pronta"))
            return
        }
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
        capture.takePicture(
            outputOptions,
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    reapplyActiveControls()
                    onSaved(outputFile)
                }

                override fun onError(exception: ImageCaptureException) {
                    reapplyActiveControls()
                    onError(exception)
                }
            }
        )
    }

    fun setTargetRotation(rotation: Int) {
        targetRotation = rotation
        runCatching { imageCapture?.targetRotation = rotation }
        runCatching { videoCapture?.targetRotation = rotation }
    }

    /** Keeps the preview use case upright without rotating the activity window. */
    fun syncPreviewRotation(rotation: Int = currentPreviewView?.display?.rotation ?: Surface.ROTATION_0) {
        previewTargetRotation = rotation
        runCatching { previewUseCase?.targetRotation = rotation }
    }

    fun setAnalysisMaskFlags(zebra: Boolean, peaking: Boolean) {
        zebraMaskEnabled = zebra
        peakingMaskEnabled = peaking
        analysisAnalyzer?.setMaskFlags(zebra, peaking)
    }

    fun setTorch(enabled: Boolean) {
        torchOn = enabled
        applyTorchState()
    }

    private fun selectedCameraInfo(lensFacing: Int): CameraInfo? {
        val infos = cameraProvider?.availableCameraInfos.orEmpty().filter { it.lensFacing == lensFacing }
        val selectedId = selectedCameraId
        if (selectedId != null) {
            infos.firstOrNull { info ->
                runCatching { Camera2CameraInfo.from(info).cameraId }.getOrNull() == selectedId
            }?.let { return it }
        }
        return infos.firstOrNull()
    }

    private fun cameraCharacteristicsForLens(lensFacing: Int): CameraCharacteristics? {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        val directId = selectedCameraId
        val directChars = directId?.let { id ->
            runCatching { manager.getCameraCharacteristics(id) }.getOrNull()
                ?.takeIf { it.get(CameraCharacteristics.LENS_FACING) == lensFacing }
        }
        if (directChars != null) return directChars
        val infoId = selectedCameraInfo(lensFacing)?.let {
            runCatching { Camera2CameraInfo.from(it).cameraId }.getOrNull()
        }
        return infoId?.let { id ->
            runCatching { manager.getCameraCharacteristics(id) }.getOrNull()
        }
    }

    private fun fpsRanges(lensFacing: Int): List<Range<Int>> {
        val chars = cameraCharacteristicsForLens(lensFacing) ?: return emptyList()
        return chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.toList().orEmpty().distinct()
    }

    private fun minVideoFrameDurationNs(
        map: android.hardware.camera2.params.StreamConfigurationMap,
        size: Size
    ): Long {
        val codecMatch = runCatching { map.getOutputSizes(MediaCodec::class.java)?.toList() }
            .getOrNull().orEmpty().firstOrNull { it.width == size.width && it.height == size.height }
        if (codecMatch != null) {
            val duration = runCatching { map.getOutputMinFrameDuration(MediaCodec::class.java, codecMatch) }
                .getOrNull() ?: 0L
            if (duration > 0L) return duration
        }
        val recorderMatch = runCatching { map.getOutputSizes(MediaRecorder::class.java)?.toList() }
            .getOrNull().orEmpty().firstOrNull { it.width == size.width && it.height == size.height }
        if (recorderMatch != null) {
            val duration = runCatching { map.getOutputMinFrameDuration(MediaRecorder::class.java, recorderMatch) }
                .getOrNull() ?: 0L
            if (duration > 0L) return duration
        }
        val textureMatch = runCatching {
            map.getOutputSizes(android.graphics.SurfaceTexture::class.java)?.toList()
        }.getOrNull().orEmpty().firstOrNull { it.width == size.width && it.height == size.height }
        if (textureMatch != null) {
            val duration = runCatching {
                map.getOutputMinFrameDuration(android.graphics.SurfaceTexture::class.java, textureMatch)
            }.getOrNull() ?: 0L
            if (duration > 0L) return duration
        }
        return 0L
    }

    private fun supportsFpsAtQuality(lensFacing: Int, quality: VideoQuality, fps: Int): Boolean {
        val chars = cameraCharacteristicsForLens(lensFacing) ?: return true
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return true
        val target = when (quality) {
            VideoQuality.UHD -> Size(3840, 2160)
            VideoQuality.FHD -> Size(1920, 1080)
            VideoQuality.HD -> Size(1280, 720)
        }
        val minFrameDurationNs = minVideoFrameDurationNs(map, target)
        if (minFrameDurationNs <= 0L) return true
        return minFrameDurationNs <= 1_000_000_000L / fps
    }

    fun getSupportedVideoFps(lensFacing: Int, quality: VideoQuality? = null): List<Int> {
        val ranges = fpsRanges(lensFacing).map { it.lower..it.upper }
        val supported = VideoFpsMath.supportedFps(ranges).toMutableList()
        if (quality != null && supported.contains(60) && !supportsFpsAtQuality(lensFacing, quality, 60)) {
            supported.remove(60)
            Log.i("CameraVideo", "60fps indisponível para $quality na lente $lensFacing")
        }
        if (supported.isEmpty()) supported.add(30)
        return supported
    }

    private fun resolveFpsRange(lensFacing: Int, fps: Int): Range<Int>? {
        val ranges = fpsRanges(lensFacing)
        if (ranges.isEmpty()) return null
        val selected = VideoFpsMath.selectRange(ranges.map { it.lower..it.upper }, fps) ?: return null
        return Range(selected.first, selected.last)
    }

    fun isHevcEncoderAvailable(): Boolean = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            info.isEncoder && info.supportedTypes.any {
                it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true)
            }
        }
    }.getOrDefault(false)

    fun getSupportedVideoQualities(lensFacing: Int): List<VideoQuality> {
        val info = selectedCameraInfo(lensFacing) ?: return listOf(VideoQuality.FHD)
        val supported = runCatching {
            Recorder.getVideoCapabilities(info).getSupportedQualities(DynamicRange.SDR).toList()
        }.getOrNull().orEmpty().toSet()
        val list = VideoQuality.entries.filter { vq ->
            when (vq) {
                VideoQuality.UHD -> supported.contains(Quality.UHD)
                VideoQuality.FHD -> supported.contains(Quality.FHD)
                VideoQuality.HD -> supported.contains(Quality.HD)
            }
        }
        return list.ifEmpty { listOf(VideoQuality.FHD) }
    }

    fun setTorchStrength(level: Int) {
        torchStrengthLevel = level.coerceIn(1, 3)
        applyTorchState()
    }

    private fun applyTorchState() {
        val camera = activeCamera ?: return
        val ctx = context
        if (torchOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val applied = runCatching {
                val manager = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return@runCatching false
                val id = Camera2CameraInfo.from(camera.cameraInfo).cameraId
                val chars = manager.getCameraCharacteristics(id)
                val maxLevel = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                if (maxLevel <= 1) return@runCatching false
                val level = when (torchStrengthLevel) {
                    1 -> (maxLevel / 3).coerceAtLeast(1)
                    2 -> ((maxLevel * 2) / 3).coerceAtLeast(1)
                    else -> maxLevel
                }
                manager.turnOnTorchWithStrengthLevel(id, level)
                true
            }.getOrDefault(false)
            if (applied) return
        }
        runCatching { camera.cameraControl.enableTorch(torchOn) }
    }

    fun takeVideoSnapshot(outputFile: File, onComplete: (Boolean) -> Unit) {
        if (activeRecording == null) {
            onComplete(false)
            return
        }
        val preview = currentPreviewView ?: run {
            onComplete(false)
            return
        }
        val captureFromPreview = Runnable {
            val surfaceView = findSurfaceView(preview)
            if (surfaceView != null && surfaceView.holder.surface.isValid &&
                surfaceView.width > 0 && surfaceView.height > 0
            ) {
                val thread = HandlerThread("CameraSnapshot")
                thread.start()
                val bitmap = runCatching {
                    Bitmap.createBitmap(surfaceView.width, surfaceView.height, Bitmap.Config.ARGB_8888)
                }.getOrNull()
                if (bitmap == null) {
                    thread.quitSafely()
                    captureFallbackSnapshot(preview, outputFile, onComplete)
                    return@Runnable
                }
                val handler = Handler(thread.looper)
                val finished = AtomicBoolean(false)
                val timeout = Runnable {
                    if (finished.compareAndSet(false, true)) {
                        handler.removeCallbacksAndMessages(null)
                        if (!bitmap.isRecycled) bitmap.recycle()
                        thread.quitSafely()
                        mainExecutor.execute { captureFallbackSnapshot(preview, outputFile, onComplete) }
                    }
                }
                handler.postDelayed(timeout, 3000L)
                val requested = runCatching {
                    PixelCopy.request(surfaceView, bitmap, { result ->
                        if (!finished.compareAndSet(false, true)) return@request
                        handler.removeCallbacksAndMessages(null)
                        if (result == PixelCopy.SUCCESS) {
                            saveSnapshotBitmap(bitmap, outputFile) {
                                thread.quitSafely()
                                onComplete(it)
                            }
                        } else {
                            if (!bitmap.isRecycled) bitmap.recycle()
                            thread.quitSafely()
                            mainExecutor.execute { captureFallbackSnapshot(preview, outputFile, onComplete) }
                        }
                    }, handler)
                    true
                }.getOrDefault(false)
                if (!requested && finished.compareAndSet(false, true)) {
                    handler.removeCallbacksAndMessages(null)
                    if (!bitmap.isRecycled) bitmap.recycle()
                    thread.quitSafely()
                    mainExecutor.execute { captureFallbackSnapshot(preview, outputFile, onComplete) }
                }
            } else {
                captureFallbackSnapshot(preview, outputFile, onComplete)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            captureFromPreview.run()
        } else {
            mainExecutor.execute(captureFromPreview)
        }
    }

    private fun findSurfaceView(view: View): SurfaceView? {
        if (view is SurfaceView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findSurfaceView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    fun takePreviewFrameToFile(outputFile: File, onComplete: (Boolean) -> Unit) {
        val capture = Runnable {
            val bitmap = runCatching { currentPreviewView?.bitmap }.getOrNull()
            if (bitmap == null) {
                onComplete(false)
                return@Runnable
            }
            val submitted = runCatching {
                analysisExecutor.execute {
                    var ok = false
                    try {
                        FileOutputStream(outputFile).use { out ->
                            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                                error("Falha ao comprimir quadro")
                            }
                        }
                        if (outputFile.length() <= 0L) error("Quadro vazio")
                        ok = true
                    } catch (_: Throwable) {
                        ok = false
                        runCatching { outputFile.delete() }
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                    mainExecutor.execute { onComplete(ok) }
                }
                true
            }.getOrDefault(false)
            if (!submitted) {
                if (!bitmap.isRecycled) bitmap.recycle()
                runCatching { outputFile.delete() }
                mainExecutor.execute { onComplete(false) }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            capture.run()
        } else {
            mainExecutor.execute(capture)
        }
    }

    private fun captureFallbackSnapshot(
        preview: PreviewView,
        outputFile: File,
        onComplete: (Boolean) -> Unit
    ) {
        val bitmap = runCatching { preview.bitmap }.getOrNull()
        if (bitmap == null) {
            onComplete(false)
            return
        }
        saveSnapshotBitmap(bitmap, outputFile) { ok ->
            mainExecutor.execute { onComplete(ok) }
        }
    }

    private fun saveSnapshotBitmap(
        bitmap: Bitmap,
        outputFile: File,
        onComplete: (Boolean) -> Unit
    ) {
        val submitted = runCatching {
            analysisExecutor.execute {
                var ok = false
                try {
                    val matrix = Matrix()
                    when (targetRotation) {
                        Surface.ROTATION_90 -> matrix.postRotate(90f)
                        Surface.ROTATION_180 -> matrix.postRotate(180f)
                        Surface.ROTATION_270 -> matrix.postRotate(270f)
                    }
                    val rotated = if (matrix.isIdentity) bitmap else
                        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                    try {
                        FileOutputStream(outputFile).use { out ->
                            if (!rotated.compress(Bitmap.CompressFormat.JPEG, 94, out)) {
                                error("Falha ao comprimir snapshot")
                            }
                        }
                        if (outputFile.length() <= 0L) error("Snapshot vazio")
                        ok = true
                    } finally {
                        if (rotated !== bitmap) rotated.recycle()
                    }
                } catch (_: Throwable) {
                    ok = false
                    runCatching { outputFile.delete() }
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
                mainExecutor.execute { onComplete(ok) }
            }
            true
        }.getOrDefault(false)
        if (!submitted) {
            if (!bitmap.isRecycled) bitmap.recycle()
            runCatching { outputFile.delete() }
            mainExecutor.execute { onComplete(false) }
        }
    }

    fun startRecording(
        context: Context,
        outputOptions: MediaStoreOutputOptions,
        withAudio: Boolean,
        onEvent: (VideoRecordEvent) -> Unit
    ): Boolean {
        val capture = videoCapture ?: return false
        if (activeRecording != null) return false
        return runCatching {
            var pending = capture.output.prepareRecording(context, outputOptions)
            if (withAudio) {
                pending = pending.withAudioEnabled()
            }
            val recording = pending.start(mainExecutor) { event: VideoRecordEvent ->
                if (event is VideoRecordEvent.Finalize) {
                    activeRecording = null
                }
                onEvent(event)
            }
            activeRecording = recording
            true
        }.getOrElse {
            activeRecording = null
            false
        }
    }

    fun pauseRecording() {
        runCatching { activeRecording?.pause() }
    }

    fun resumeRecording() {
        runCatching { activeRecording?.resume() }
    }

    fun stopRecording() {
        runCatching { activeRecording?.stop() }
    }

    fun logRecordedVideoFps(uri: Uri) {
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val fps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                    ?.toFloatOrNull()
                Log.i("CameraVideo", "recorded fps=${fps ?: "unknown"} range=$videoFpsRange uri=$uri")
            } finally {
                runCatching { retriever.release() }
            }
        }.onFailure { Log.w("CameraVideo", "falha ao ler fps do arquivo: ${it.message}") }
    }

    fun unbind() {
        runCatching { activeRecording?.stop() }
        activeRecording = null
        cancelAeWait()
        focusRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        focusRestoreRunnable = null
        faceGeneration++
        detectedFaceCount.set(0)
        runCatching { activeCamera?.cameraControl?.enableTorch(false) }
        torchOn = false
        runCatching { cameraProvider?.unbindAll() }
        activeCamera = null
        previewUseCase = null
        imageCapture = null
        analysisUseCase = null
        videoCapture = null
        analysisAnalyzer = null
        currentPreviewView = null
        selectedCameraId = null
        usingUltraWideLens = false
        usingPhysicalUltraWide = false
        sensorManualActive = false
        activeManualExposurePair = null
        activeLensSupportsRaw = false
        lastBindUsedRaw = false
    }

    fun release() {
        unbind()
        analysisExecutor.shutdown()
    }

    private suspend fun getCameraProvider(): ProcessCameraProvider =
        suspendCancellableCoroutine { cont ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                runCatching { future.get() }
                    .onSuccess { cont.resume(it) }
                    .onFailure { cont.resumeWithException(it) }
            }, mainExecutor)
        }

    private suspend fun getExtensionsManager(provider: ProcessCameraProvider): ExtensionsManager =
        suspendCancellableCoroutine { cont ->
            val future = ExtensionsManager.getInstanceAsync(context, provider)
            future.addListener({
                runCatching { future.get() }
                    .onSuccess { cont.resume(it) }
                    .onFailure { cont.resumeWithException(it) }
            }, mainExecutor)
        }
}
