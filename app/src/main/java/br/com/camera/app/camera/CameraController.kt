package br.com.camera.app.camera

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.util.Range
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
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
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.CaptureAspectRatio
import br.com.camera.app.model.DeviceDiagnostics
import br.com.camera.app.model.FlashOption
import br.com.camera.app.model.LiveAnalysis
import br.com.camera.app.model.ManualSettings
import br.com.camera.app.model.WhiteBalanceMode
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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
    private var currentManualRanges: Triple<Range<Int>?, Range<Long>?, Range<Int>?> = Triple(null, null, null)

    suspend fun initialize(): DeviceDiagnostics {
        val provider = getCameraProvider()
        cameraProvider = provider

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
    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: Int,
        mode: CameraMode,
        aspectRatio: CaptureAspectRatio,
        jpegQuality: Int,
        flash: FlashOption,
        onBound: (minZoom: Float, maxZoom: Float, evMin: Int, evMax: Int, evStep: Float, isoRange: IntRange?, shutterRangeNs: LongRange?) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        val provider = cameraProvider ?: return
        currentLensFacing = lensFacing

        val baseSelector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()

        // Use OEM CameraX Extensions where appropriate & available on Redmi/HyperOS
        val selector = resolveSelectorForMode(baseSelector, mode, lensFacing)

        val targetAspect = when (aspectRatio) {
            CaptureAspectRatio.RATIO_16_9 -> AspectRatio.RATIO_16_9
            CaptureAspectRatio.RATIO_4_3, CaptureAspectRatio.RATIO_1_1 -> AspectRatio.RATIO_4_3
        }

        val aspectStrategy = AspectRatioStrategy(
            targetAspect,
            AspectRatioStrategy.FALLBACK_RULE_AUTO
        )

        val previewSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(aspectStrategy)
            .build()

        val captureSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(aspectStrategy)
            .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
            .build()

        val analysisSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(aspectStrategy)
            .build()

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(previewSelector)

        val captureBuilder = ImageCapture.Builder()
            .setResolutionSelector(captureSelector)
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setJpegQuality(jpegQuality.coerceIn(85, 100))
            .setFlashMode(
                when (flash) {
                    FlashOption.OFF -> ImageCapture.FLASH_MODE_OFF
                    FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
                    FlashOption.ON -> ImageCapture.FLASH_MODE_ON
                }
            )

        // Apply Camera2 high-quality ISP hints for MediaTek Helio G99-Ultra
        val previewInterop = Camera2Interop.Extender(previewBuilder)
        previewInterop.setCaptureRequestOption(
            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
        )
        previewInterop.setCaptureRequestOption(
            CaptureRequest.CONTROL_AF_MODE,
            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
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

        val captureInterop = Camera2Interop.Extender(captureBuilder)
        captureInterop.setCaptureRequestOption(
            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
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

        val preview = previewBuilder.build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        val capture = captureBuilder.build()

        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(analysisSelector)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also {
                it.setAnalyzer(
                    analysisExecutor,
                    FrameAnalyzer(
                        faceCountProvider = { detectedFaceCount.get() },
                        onAnalysis = onAnalysis
                    )
                )
            }

        try {
            provider.unbindAll()
            val camera = try {
                provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, analysis)
            } catch (_: Throwable) {
                // Fallback without extensions if OEM rejects ImageAnalysis combined with ExtensionMode
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, baseSelector, preview, capture, analysis)
            }

            activeCamera = camera
            previewUseCase = preview
            imageCapture = capture
            analysisUseCase = analysis

            val zoomState = camera.cameraInfo.zoomState.value
            minZoomRatio = zoomState?.minZoomRatio ?: 1f
            maxZoomRatio = (zoomState?.maxZoomRatio ?: 8f).coerceAtMost(10f)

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
            CameraMode.PORTRAIT -> if (isBokehExtensionAvailable) ExtensionMode.BOKEH else null
            CameraMode.AUTO_PRO -> if (isHdrExtensionAvailable) ExtensionMode.HDR else null
            CameraMode.MANUAL -> null
        } ?: return baseSelector
        return runCatching {
            ext.getExtensionEnabledCameraSelector(baseSelector, desiredExtension)
        }.getOrDefault(baseSelector)
    }

    fun setZoomRatio(ratio: Float) {
        val clamped = ratio.coerceIn(minZoomRatio, maxZoomRatio)
        activeCamera?.cameraControl?.setZoomRatio(clamped)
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

        c2Control.setCaptureRequestOptions(optionsBuilder.build())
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

    fun release() {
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
