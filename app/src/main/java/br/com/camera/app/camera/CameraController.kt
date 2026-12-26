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
import android.media.CamcorderProfile
import android.media.MediaCodecList
import android.media.MediaRecorder
import android.media.MediaFormat
import android.os.Build
import android.util.Range
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProcessingUtil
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
import br.com.camera.app.model.VideoQuality
import br.com.camera.app.model.VideoStabilizationMode
import br.com.camera.app.model.WhiteBalanceMode
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

@ExperimentalCamera2Interop
class CameraController(
    private val context: Context,
    private val onAnalysis: (LiveAnalysis) -> Unit
) {
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val analysisExecutor = Executors.newSingleThreadExecutor()

    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var previewUseCase: Preview? = null
    private var analysisUseCase: ImageAnalysis? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private data class PendingSnapshot(val file: File, val callback: (Boolean) -> Unit)
    private val pendingSnapshot = AtomicReference<PendingSnapshot?>(null)
    @Volatile private var torchOn = false
    @Volatile private var torchStrengthLevel: Int = 2

    private val detectedFaceCount = AtomicInteger(0)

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

    private var currentLensFacing: Int = CameraSelector.LENS_FACING_BACK
    private var currentMode: CameraMode = CameraMode.AUTO_PRO
    private var nightFpsRange: Range<Int>? = null
    private var usingNightExtension: Boolean = false
    private var currentManualRanges: Triple<Range<Int>?, Range<Long>?, Range<Int>?> = Triple(null, null, null)

    // Secondary rear/front ultra-wide physical camera IDs detected via Camera2.
    private val ultraWideCameraIds = mutableMapOf<Int, String>()
    private val mainMaxZoomByFacing = mutableMapOf<Int, Float>()
    private var usingUltraWideLens: Boolean = false

    fun hasUltraWideLens(lensFacing: Int): Boolean = ultraWideCameraIds.containsKey(lensFacing)

    fun registerUltraWideLens(lensFacing: Int, cameraId: String) {
        if (cameraId.isNotBlank() && !ultraWideCameraIds.containsKey(lensFacing)) {
            ultraWideCameraIds[lensFacing] = cameraId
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
        onBound: (minZoom: Float, maxZoom: Float, evMin: Int, evMax: Int, evStep: Float, isoRange: IntRange?, shutterRangeNs: LongRange?) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        val provider = cameraProvider ?: return
        currentLensFacing = lensFacing
        currentMode = mode
        nightFpsRange = null
        val isVideoMode = mode == CameraMode.VIDEO
        usingNightExtension = !isVideoMode && mode == CameraMode.NIGHT &&
            lensFacing == CameraSelector.LENS_FACING_BACK && isNightExtensionAvailable

        activeRecording?.let { runCatching { it.stop() } }
        activeRecording = null
        videoCapture = null

        val wideId = ultraWideCameraIds[lensFacing]
        val usingWide = useUltraWide && wideId != null
        usingUltraWideLens = usingWide

        val baseSelector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()
        val coreSelector = if (usingWide && wideId != null) {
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
            CaptureAspectRatio.RATIO_4_3, CaptureAspectRatio.RATIO_1_1 -> AspectRatio.RATIO_4_3
        }

        val aspectStrategy = AspectRatioStrategy(
            targetAspect,
            AspectRatioStrategy.FALLBACK_RULE_AUTO
        )

        val previewSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                if (isVideoMode) {
                    aspectStrategy
                } else {
                    // Photo previews always use the full 4:3 sensor frame so the "0.6x"
                    // wide selfie fallback can show the whole sensor width.
                    AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)
                }
            )
            .build()

        // Always capture in 4:3 at the highest JPEG resolution (CameraX caps other
        // aspect ratios at ~1440p on this HAL). processCapturedFile crops to the
        // user's chosen 16:9 / 1:1 frame afterwards, e.g. 4080x3060 -> 4080x2295.
        val captureSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)
            )
            .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
            .build()

        val analysisSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(aspectStrategy)
            .build()

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(previewSelector)

        // Apply Camera2 high-quality ISP hints for MediaTek Helio G99-Ultra (main lens only;
        // ultra-wide auxiliaries often expose a restricted LEGACY request set).
        if (!usingWide) {
            val previewInterop = Camera2Interop.Extender(previewBuilder)
            val previewOisOn = supportsOis(lensFacing) && (!isVideoMode ||
                (stabilizationMode != VideoStabilizationMode.OFF &&
                    stabilizationMode != VideoStabilizationMode.EIS_ONLY))
            previewInterop.setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                if (previewOisOn) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
            )
            if (isVideoMode) {
                val previewEisOn = supportsEis(lensFacing) &&
                    (stabilizationMode == VideoStabilizationMode.OIS_EIS ||
                        stabilizationMode == VideoStabilizationMode.EIS_ONLY)
                previewInterop.setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    if (previewEisOn) CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                    else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                )
            }
            previewInterop.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                if (isVideoMode) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
            previewInterop.setCaptureRequestOption(
                CaptureRequest.STATISTICS_FACE_DETECT_MODE,
                CaptureRequest.STATISTICS_FACE_DETECT_MODE_SIMPLE
            )
            previewInterop.setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    val faces = result.get(CaptureResult.STATISTICS_FACES)
                    detectedFaceCount.set(faces?.size ?: 0)
                }
            })
        } else {
            detectedFaceCount.set(0)
        }

        // Camera2 still-capture pipeline (photo modes only)
        val capture: ImageCapture? = if (isVideoMode) {
            null
        } else {
            val captureBuilder = ImageCapture.Builder()
                .setResolutionSelector(captureSelector)
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setJpegQuality(jpegQuality.coerceIn(85, 100))
                .setOutputFormat(if (rawDngEnabled) ImageCapture.OUTPUT_FORMAT_RAW_JPEG else ImageCapture.OUTPUT_FORMAT_JPEG)
                .setFlashMode(
                    when (flash) {
                        FlashOption.OFF -> ImageCapture.FLASH_MODE_OFF
                        FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
                        FlashOption.ON -> ImageCapture.FLASH_MODE_ON
                    }
                )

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
            captureBuilder.build()
        }

        // Camera2-based high-quality video pipeline (VIDEO mode only)
        val videoUseCase: VideoCapture<Recorder>? = if (isVideoMode) {
            val quality = when (videoQuality) {
                VideoQuality.UHD -> Quality.UHD
                VideoQuality.FHD -> Quality.FHD
                VideoQuality.HD -> Quality.HD
            }
            val supportedFps = getSupportedVideoFps(lensFacing)
            val fps = if (supportedFps.contains(videoFps)) videoFps else 30
            val requestedFpsRange = resolveFpsRange(lensFacing, fps) ?: Range(fps, fps)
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
                .setTargetFrameRate(requestedFpsRange)
            val videoInterop = Camera2Interop.Extender(videoBuilder)
            // Continuous-video AF avoids the focus hunting/jumps of still-photo AF.
            videoInterop.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            )
            // These three are safe even on the restricted ultra-wide auxiliary lens: they
            // keep LED anti-banding, high-quality hot-pixel correction and smooth AF at 0.6x.
            videoInterop.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_ANTIBANDING_MODE,
                CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO
            )
            videoInterop.setCaptureRequestOption(
                CaptureRequest.HOT_PIXEL_MODE,
                CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY
            )
            if (!usingWide) {
                videoInterop.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                    requestedFpsRange
                )
                val oisOn = supportsOis(lensFacing) &&
                    (stabilizationMode == VideoStabilizationMode.OIS_EIS ||
                        stabilizationMode == VideoStabilizationMode.OIS_ONLY)
                val eisOn = supportsEis(lensFacing) &&
                    (stabilizationMode == VideoStabilizationMode.OIS_EIS ||
                        stabilizationMode == VideoStabilizationMode.EIS_ONLY)
                videoInterop.setCaptureRequestOption(
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    if (oisOn) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                    else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
                )
                videoInterop.setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    if (eisOn) CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                    else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                )
            }
            videoBuilder.build()
        } else {
            null
        }

        val preview = previewBuilder.build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }

        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(analysisSelector)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also {
                val analyzer = FrameAnalyzer(
                    faceCountProvider = { detectedFaceCount.get() },
                    onAnalysis = onAnalysis
                )
                it.setAnalyzer(analysisExecutor) { image ->
                    val pending = pendingSnapshot.getAndSet(null)
                    if (pending != null) {
                        captureSnapshotFromImage(image, pending)
                    }
                    analyzer.analyze(image)
                }
            }

        try {
            provider.unbindAll()
            val camera: Camera = if (isVideoMode && videoUseCase != null) {
                try {
                    provider.bindToLifecycle(lifecycleOwner, coreSelector, preview, videoUseCase, analysis)
                } catch (_: Throwable) {
                    // Some devices can't run Preview + Video + Analysis together: drop analysis first
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, coreSelector, preview, videoUseCase)
                }
            } else if (capture != null) {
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
                    // Front camera has a single wide lens on this phone: expose a software
                    // 0.6x "wide selfie" framing using the full 4:3 sensor field.
                    lensFacing == CameraSelector.LENS_FACING_FRONT -> 0.6f
                    else -> nativeMin
                }
                maxZoomRatio = nativeMax
                mainMaxZoomByFacing[lensFacing] = nativeMax
            }

            val evState = camera.cameraInfo.exposureState
            val evMin = evState.exposureCompensationRange.lower
            val evMax = evState.exposureCompensationRange.upper
            val evStep = evState.exposureCompensationStep.toFloat().let { if (it > 0f) it else 1f / 3f }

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
                currentManualRanges = Triple(evState.exposureCompensationRange, rExp, rIso)
                // Night mode: pick the FPS range with the longest allowed exposure
                // (lowest min FPS, still capped at >= 10 fps and >= 24 fps max).
                val fpsRanges = c2Info.getCameraCharacteristic(
                    CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES
                )
                nightFpsRange = fpsRanges
                    ?.filter { it.upper >= 24 && it.lower >= 10 && it.lower < it.upper }
                    ?.minByOrNull { it.lower }
            }

            onBound(minZoomRatio, maxZoomRatio, evMin, evMax, evStep, isoRange, shutterRangeNs)
        } catch (t: Throwable) {
            onError(t)
        }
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
            CameraMode.AUTO_PRO -> if (isHdrExtensionAvailable) ExtensionMode.HDR else null
            CameraMode.MANUAL -> null
            CameraMode.VIDEO -> null
        } ?: return baseSelector
        return runCatching {
            ext.getExtensionEnabledCameraSelector(baseSelector, desiredExtension)
        }.getOrDefault(baseSelector)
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
        camera.cameraControl.setZoomRatio(actual)
    }

    fun setFlashMode(flash: FlashOption) {
        imageCapture?.flashMode = when (flash) {
            FlashOption.OFF -> ImageCapture.FLASH_MODE_OFF
            FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
            FlashOption.ON -> ImageCapture.FLASH_MODE_ON
        }
    }

    fun setExposureCompensationIndex(index: Int) {
        val camera = activeCamera ?: return
        val range = camera.cameraInfo.exposureState.exposureCompensationRange
        if (range.lower == 0 && range.upper == 0) return
        val clamped = index.coerceIn(range.lower, range.upper)
        camera.cameraControl.setExposureCompensationIndex(clamped)
    }

    /**
     * Applies an exposure-compensation index and waits for the CameraX future
     * before capturing, so HDR+/Night bracket frames are not shot with a stale EV.
     */
    fun applyExposureCompensationAndCapture(
        index: Int,
        outputFile: File,
        onSaved: (File) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        val camera = activeCamera
        val range = camera?.cameraInfo?.exposureState?.exposureCompensationRange
        if (camera == null || range == null) {
            takePhotoToFile(outputFile, onSaved, onError)
            return
        }
        val clamped = index.coerceIn(range.lower, range.upper)
        camera.cameraControl.setExposureCompensationIndex(clamped).addListener({
            runCatching { takePhotoToFile(outputFile, onSaved, onError) }
                .onFailure { onError(it) }
        }, mainExecutor)
    }

    fun tapToFocus(previewView: PreviewView, x: Float, y: Float, lockFocus: Boolean = false) {
        val camera = activeCamera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val actionBuilder = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB
        )
        if (lockFocus) {
            actionBuilder.disableAutoCancel()
        } else {
            actionBuilder.setAutoCancelDuration(4, TimeUnit.SECONDS)
        }
        camera.cameraControl.startFocusAndMetering(actionBuilder.build())
    }

    fun cancelFocusLock() {
        activeCamera?.cameraControl?.cancelFocusAndMetering()
    }

    fun applyManualSettings(manual: ManualSettings, isManualMode: Boolean) {
        val camera = activeCamera ?: return
        // Ultra-wide auxiliary cameras usually expose a restricted LEGACY request set:
        // avoid Camera2Interop overrides there and let CameraX AE/AWB handle the scene.
        if (usingUltraWideLens) return
        val c2Control = Camera2CameraControl.from(camera.cameraControl)

        val optionsBuilder = CaptureRequestOptions.Builder()

        // White balance mode
        val awbMode = when (manual.wbMode) {
            WhiteBalanceMode.AUTO -> CaptureRequest.CONTROL_AWB_MODE_AUTO
            WhiteBalanceMode.DAYLIGHT -> CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT
            WhiteBalanceMode.CLOUDY -> CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
            WhiteBalanceMode.TUNGSTEN -> CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT
            WhiteBalanceMode.FLUORESCENT -> CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT
        }
        optionsBuilder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, awbMode)

        if (isManualMode && supportsManualSensor && (manual.iso != null || manual.shutterSpeedNs != null)) {
            optionsBuilder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_OFF
            )
            val isoRange = currentManualRanges.third
            val expRange = currentManualRanges.second
            val safeIso = (manual.iso ?: 200).let { v ->
                if (isoRange != null) v.coerceIn(isoRange.lower, isoRange.upper) else v
            }
            val safeExp = (manual.shutterSpeedNs ?: 16_666_667L).let { v ->
                if (expRange != null) v.coerceIn(expRange.lower, expRange.upper) else v
            }
            optionsBuilder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, safeIso)
            optionsBuilder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, safeExp)
        } else {
            optionsBuilder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_ON
            )
            setExposureCompensationIndex(manual.evIndex)
        }

        // Night mode (OEM-independent fallback): allow longer AE exposures via low FPS floor
        // and force high-quality ISP noise reduction/edge enhancement for low-light frames.
        if (currentMode == CameraMode.NIGHT && !isManualMode && !usingNightExtension) {
            nightFpsRange?.let {
                optionsBuilder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it)
            }
            optionsBuilder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_ANTIBANDING_MODE,
                CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO
            )
            optionsBuilder.setCaptureRequestOption(
                CaptureRequest.NOISE_REDUCTION_MODE,
                CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
            )
            optionsBuilder.setCaptureRequestOption(
                CaptureRequest.EDGE_MODE,
                CaptureRequest.EDGE_MODE_HIGH_QUALITY
            )
            optionsBuilder.setCaptureRequestOption(
                CaptureRequest.HOT_PIXEL_MODE,
                CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY
            )
        }

        c2Control.setCaptureRequestOptions(optionsBuilder.build())
    }

    fun takePhotoWithRawToFiles(
        jpegFile: File,
        rawFile: File,
        onSaved: (File) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        val capture = imageCapture
        if (capture == null) {
            onError(IllegalStateException("Câmera ainda não está pronta"))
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
                    onSaved(jpegFile)
                }
                override fun onError(exception: ImageCaptureException) {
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
                    onSaved(outputFile)
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception)
                }
            }
        )
    }

    fun setTargetRotation(rotation: Int) {
        runCatching { imageCapture?.targetRotation = rotation }
        runCatching { videoCapture?.targetRotation = rotation }
        runCatching { previewUseCase?.targetRotation = rotation }
    }

    fun setTorch(enabled: Boolean) {
        torchOn = enabled
        applyTorchState()
    }

    private fun cameraIdsForFacing(lensFacing: Int): List<String> {
        val ids = linkedSetOf<String>()
        cameraProvider?.availableCameraInfos.orEmpty()
            .filter { it.lensFacing == lensFacing }
            .forEach { info ->
                runCatching { Camera2CameraInfo.from(info).cameraId }.getOrNull()
                    ?.takeIf { it.isNotBlank() }?.let { ids.add(it) }
            }
        // CameraX may expose only the logical camera. Query CameraManager as well so
        // physical/main IDs are included when checking FPS and CamcorderProfile support.
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        runCatching {
            manager?.cameraIdList?.forEach { id ->
                val chars = runCatching { manager.getCameraCharacteristics(id) }.getOrNull()
                if (chars?.get(CameraCharacteristics.LENS_FACING) == lensFacing) ids.add(id)
            }
        }
        if (ids.isEmpty()) {
            if (lensFacing == CameraSelector.LENS_FACING_BACK) ids.add("0")
            if (lensFacing == CameraSelector.LENS_FACING_FRONT) ids.add("1")
        }
        return ids.toList()
    }

    private fun cameraCharacteristicsForFacing(lensFacing: Int): List<CameraCharacteristics> {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return emptyList()
        return cameraIdsForFacing(lensFacing).mapNotNull { id ->
            runCatching { manager.getCameraCharacteristics(id) }.getOrNull()
        }
    }

    private fun supportsOis(lensFacing: Int): Boolean =
        cameraCharacteristicsForFacing(lensFacing).any { chars ->
            chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                ?.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON) == true
        }

    private fun supportsEis(lensFacing: Int): Boolean =
        cameraCharacteristicsForFacing(lensFacing).any { chars ->
            chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                ?.contains(CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true
        }

    private fun fpsRanges(lensFacing: Int): List<Range<Int>> = runCatching {
        cameraCharacteristicsForFacing(lensFacing).flatMap { chars ->
            chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.toList().orEmpty()
        }.distinct()
    }.getOrNull().orEmpty()

    private fun streamMapSupports1080p60(lensFacing: Int): Boolean {
        for (chars in cameraCharacteristicsForFacing(lensFacing)) {
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: continue
            val minDurationNs = runCatching {
                map.getOutputMinFrameDuration(android.graphics.SurfaceTexture::class.java, android.util.Size(1920, 1080))
            }.getOrDefault(0L)
            if (minDurationNs > 0L && 1_000_000_000L / minDurationNs >= 59) return true
        }
        return false
    }

    private fun highSpeedSupports1080p60(lensFacing: Int): Boolean {
        for (chars in cameraCharacteristicsForFacing(lensFacing)) {
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: continue
            val sizes = runCatching { map.highSpeedVideoSizes?.toList().orEmpty() }.getOrDefault(emptyList())
            for (size in sizes) {
                if (!isFullHdSize(size.width, size.height)) continue
                val fpsRanges = runCatching {
                    map.getHighSpeedVideoFpsRangesFor(size)?.toList().orEmpty()
                }.getOrDefault(emptyList())
                if (fpsRanges.any { it.contains(60) }) return true
            }
        }
        return false
    }

    private fun isFullHdSize(width: Int, height: Int): Boolean =
        maxOf(width, height) >= 1920 && minOf(width, height) >= 1080

    private fun camcorderSupports1080p60(lensFacing: Int): Boolean {
        val ids = cameraIdsForFacing(lensFacing)
        val qualities = listOf(
            CamcorderProfile.QUALITY_HIGH_SPEED_1080P,
            CamcorderProfile.QUALITY_1080P
        )
        return ids.any { cameraId ->
            val numericId = cameraId.toIntOrNull()
            val legacy = numericId != null && qualities.any { q ->
                runCatching {
                    CamcorderProfile.hasProfile(numericId, q) &&
                        CamcorderProfile.get(numericId, q).videoFrameRate >= 59
                }.getOrDefault(false)
            }
            val encoderProfiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    CamcorderProfile.getAll(cameraId, CamcorderProfile.QUALITY_1080P)
                        ?.videoProfiles
                        ?.any { profile ->
                            isFullHdSize(profile.width, profile.height) && profile.frameRate >= 59
                        } == true
                }.getOrDefault(false)
            } else {
                false
            }
            legacy || encoderProfiles
        }
    }

    fun getSupportedVideoFps(lensFacing: Int): List<Int> {
        val ranges = fpsRanges(lensFacing)
        val list = mutableListOf<Int>()
        if (ranges.any { it.lower <= 24 && it.upper >= 24 }) list.add(24)
        if (ranges.any { it.lower <= 30 && it.upper >= 30 }) list.add(30)
        if (ranges.any { it.contains(60) }) list.add(60)
        val model = "${Build.MANUFACTURER} ${Build.MODEL} ${Build.DEVICE}".uppercase()
        val knownRedmi60 = lensFacing == CameraSelector.LENS_FACING_BACK &&
            (model.contains("23117RA68") || model.contains("NOTE 13 PRO") || model.contains("EMERALD"))
        val cameraEvidence60 = streamMapSupports1080p60(lensFacing) ||
            highSpeedSupports1080p60(lensFacing) ||
            camcorderSupports1080p60(lensFacing)
        val hasFullHd = getSupportedVideoQualities(lensFacing).contains(VideoQuality.FHD)
        // Some MediaTek HALs hide [60,60] from AE ranges and/or expose an incomplete
        // encoder capability list. Trust Camera2 high-speed/CamcorderProfile evidence,
        // and keep an explicit device fallback for the Redmi Note 13 Pro 4G.
        val canOffer60 = hasFullHd && (cameraEvidence60 || knownRedmi60)
        if (canOffer60 && !list.contains(60)) list.add(60)
        if (!list.contains(30)) list.add(30)
        return list.sorted()
    }

    private fun resolveFpsRange(lensFacing: Int, fps: Int): Range<Int>? {
        val ranges = fpsRanges(lensFacing)
        if (ranges.isEmpty()) return if (fps >= 60) Range(fps, fps) else null
        val candidates = ranges.filter { it.lower <= fps && it.upper >= fps }
        if (candidates.isNotEmpty()) {
            return candidates.minWithOrNull(
                compareBy<Range<Int>> { if (it.lower == fps && it.upper == fps) 0 else 1 }
                    .thenBy { abs(it.upper - fps) * 10 + (it.upper - it.lower) }
            )
        }
        if (fps >= 60) return Range(fps, fps)
        return ranges.filter { it.upper >= fps }.minByOrNull { it.upper - fps }
            ?: ranges.maxByOrNull { it.upper }
    }
    fun isHevcEncoderAvailable(): Boolean = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            info.isEncoder && info.supportedTypes.any {
                it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true)
            }
        }
    }.getOrDefault(false)

    fun getSupportedVideoQualities(lensFacing: Int): List<VideoQuality> {
        val provider = cameraProvider ?: return listOf(VideoQuality.FHD)
        val infos = provider.availableCameraInfos.filter { it.lensFacing == lensFacing }
        if (infos.isEmpty()) return listOf(VideoQuality.FHD)
        val supported = infos.flatMap { info ->
            runCatching {
                Recorder.getVideoCapabilities(info).getSupportedQualities(DynamicRange.SDR).toList()
            }.getOrNull().orEmpty()
        }.toSet()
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
        pendingSnapshot.set(PendingSnapshot(outputFile, onComplete))
    }

    @SuppressLint("RestrictedApi")
    private fun captureSnapshotFromImage(image: androidx.camera.core.ImageProxy, pending: PendingSnapshot) {
        val ok = runCatching {
            val bitmap = ImageProcessingUtil.convertYUVToBitmap(image)
            val rotation = image.imageInfo.rotationDegrees
            val oriented = if (rotation != 0) {
                val m = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true).also {
                    if (it !== bitmap) bitmap.recycle()
                }
            } else bitmap
            FileOutputStream(pending.file).use { out ->
                oriented.compress(Bitmap.CompressFormat.JPEG, 94, out)
            }
            oriented.recycle()
            true
        }.getOrDefault(false)
        mainExecutor.execute { pending.callback(ok) }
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

    fun release() {
        runCatching { activeRecording?.stop() }
        activeRecording = null
        cameraProvider?.unbindAll()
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
