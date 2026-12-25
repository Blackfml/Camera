package br.com.camera.app.ui

import android.Manifest
import android.app.Application
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaActionSound
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import br.com.camera.app.processing.ThermalGuard
import br.com.camera.app.processing.TimelapseEncoder
import br.com.camera.app.processing.HevcTranscoder
import br.com.camera.app.model.TimelapseInterval
import br.com.camera.app.camera.CameraController
import br.com.camera.app.camera.LevelSensor
import br.com.camera.app.camera.LevelState
import br.com.camera.app.camera.SmartCoach
import br.com.camera.app.data.SettingsStore
import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.LongExposureMode
import br.com.camera.app.model.CameraSettings
import br.com.camera.app.model.CaptureAspectRatio
import br.com.camera.app.model.CoachingTip
import br.com.camera.app.model.DeviceDiagnostics
import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.FlashOption
import br.com.camera.app.model.GridOverlayType
import br.com.camera.app.model.LiveAnalysis
import br.com.camera.app.model.ManualSettings
import br.com.camera.app.model.PhotoEvaluation
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.model.ProTipItem
import br.com.camera.app.model.SceneType
import br.com.camera.app.model.StudioVariation
import br.com.camera.app.model.TimerOption
import br.com.camera.app.model.TipSeverity
import br.com.camera.app.model.VideoCodec
import br.com.camera.app.model.VideoQuality
import br.com.camera.app.model.VideoStabilizationMode
import br.com.camera.app.model.WhiteBalanceMode
import br.com.camera.app.processing.ImageEnhancer
import br.com.camera.app.processing.GpsExifWriter
import br.com.camera.app.processing.GeometryEditor
import br.com.camera.app.processing.GeometrySpec
import br.com.camera.app.processing.CollageExporter
import br.com.camera.app.processing.CubeLut
import br.com.camera.app.processing.CubeLutParser
import br.com.camera.app.processing.CubeLutProcessor
import br.com.camera.app.processing.StudioInspector
import br.com.camera.app.processing.RgbHistogram
import br.com.camera.app.processing.HandsFreeClapDetector
import br.com.camera.app.processing.VoiceCommandListener
import br.com.camera.app.processing.MultiFrameProcessor
import br.com.camera.app.processing.RecipeHistory
import br.com.camera.app.processing.MediaStoreHelper
import br.com.camera.app.processing.PhotoEvaluator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt

enum class AppScreen {
    CAMERA,
    STUDIO,
    GALLERY,
    TIPS_LIBRARY
}

data class CameraUiState(
    val screen: AppScreen = AppScreen.CAMERA,
    val isCameraReady: Boolean = false,
    val isCapturing: Boolean = false,
    val isProcessing: Boolean = false,
    val pendingCaptures: Int = 0,
    val captureFlashTrigger: Int = 0,
    val mode: CameraMode = CameraMode.AUTO_PRO,
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val currentZoom: Float = 1f,
    val usingUltraWide: Boolean = false,
    val minZoom: Float = 1f,
    val maxZoom: Float = 8f,
    val flash: FlashOption = FlashOption.OFF,
    val timer: TimerOption = TimerOption.OFF,
    val videoQuality: VideoQuality = VideoQuality.FHD,
    val videoQualities: List<VideoQuality> = emptyList(),
    val videoFps: Int = 30,
    val supportedVideoFps: List<Int> = listOf(30),
    val videoStabilization: VideoStabilizationMode = VideoStabilizationMode.OIS_EIS,
    val videoCodec: VideoCodec = VideoCodec.H264,
    val supportsHevc: Boolean = false,
    val supportedVideoCodecs: List<VideoCodec> = listOf(VideoCodec.H264),
    val videoAudioDb: Float = -90f,
    val videoAudioActive: Boolean = false,
    val isVideoMuted: Boolean = false,
    val externalMicName: String? = null,
    val torchStrengthLevel: Int = 2,
    val aeAfLocked: Boolean = false,
    val thermalWarning: String? = null,
    val isRecording: Boolean = false,
    val isRecordingPaused: Boolean = false,
    val recordingDurationMs: Long = 0L,
    val countdownRemaining: Int = 0,
    val selectedPreset: PhotoPreset = PhotoPreset.AUTO_AI,
    val manual: ManualSettings = ManualSettings(),
    val showProSliders: Boolean = false,
    val showPresetStrip: Boolean = false,
    val showCoachExpanded: Boolean = false,
    val showSettingsSheet: Boolean = false,
    val isoRange: IntRange = 100..3200,
    val shutterRangeNs: LongRange = 1_000_000L..250_000_000L,
    val supportsManualSensor: Boolean = false,
    val analysis: LiveAnalysis = LiveAnalysis(),
    val autoAiPreviewRecipe: EnhancementRecipe = PhotoPreset.AUTO_AI.baseRecipe,
    val level: LevelState = LevelState(),
    val currentTip: CoachingTip = CoachingTip(
        id = "init",
        headline = "Analisando luz e cores...",
        detail = "Aponte para o assunto que eu te aviso a melhor luz e ajuste.",
        severity = TipSeverity.GOOD
    ),
    val settings: CameraSettings = CameraSettings(),
    val diagnostics: DeviceDiagnostics = DeviceDiagnostics(),
    val lastThumbUri: Uri? = null,
    val lastThumbBitmap: Bitmap? = null,
    val lastThumbIsVideo: Boolean = false,
    val toastMessage: String? = null,
    // Studio state
    val studioOriginalBitmap: Bitmap? = null,
    val studioEditedBitmap: Bitmap? = null,
    val studioRecipe: EnhancementRecipe = EnhancementRecipe(),
    val studioPreset: PhotoPreset? = PhotoPreset.AUTO_AI,
    val studioEvaluation: PhotoEvaluation? = null,
    val studioVariations: List<StudioVariation> = emptyList(),
    val studioVariationThumbs: Map<String, Bitmap> = emptyMap(),
    val studioSourceUri: Uri? = null,
    val studioOriginalPath: String? = null,
    val studioAutoSaveUri: Uri? = null,
    val isStudioWorking: Boolean = false,
    val studioSavedFeedback: String? = null,
    val studioSceneLabel: String = "Cena",
    val studioScore: Int = 0,
    val studioFaceCount: Int = 0,
    val studioCanUndo: Boolean = false,
    val studioCanRedo: Boolean = false,
    val studioClipboardAvailable: Boolean = false,
    val studioLutName: String? = null,
    val studioCropRatio: Float? = null,
    val studioKeystone: Float = 0f,
    val studioMirror: Boolean = false,
    val studioHistogram: RgbHistogram? = null,
    val studioExif: List<Pair<String, String>> = emptyList(),
    val longExposureMode: LongExposureMode = LongExposureMode.OFF,
    val deviceOrientationDegrees: Int = 0,
    val timelapseInterval: TimelapseInterval = TimelapseInterval.OFF,
    val isTimelapseActive: Boolean = false,
    val isTimelapseEncoding: Boolean = false
)

@OptIn(ExperimentalCamera2Interop::class)
class CameraViewModel(application: Application) : AndroidViewModel(application) {

    internal val settingsStore = SettingsStore(application)
    internal val _state = MutableStateFlow(CameraUiState())
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    internal val cameraController = CameraController(application) { analysis ->
        handleLiveAnalysis(analysis)
    }

    internal val levelSensor = LevelSensor(application) { levelState ->
        _state.update { current ->
            current.copy(level = levelState)
        }
    }

    internal val _liveAnalysis = MutableStateFlow(LiveAnalysis())
    val liveAnalysis: StateFlow<LiveAnalysis> = _liveAnalysis.asStateFlow()
    internal var lastStateAnalysisMs = 0L
    internal var lastAutoEvMs = 0L
    internal var lastTipUpdateMs = 0L
    internal var stableEvTarget = 0
    internal var evStableCount = 0
    internal var activeLifecycleOwner: LifecycleOwner? = null
    internal var autoCaptureStableStartMs = 0L
    internal var autoCaptureTriggeredForGesture = false
    internal var activePreviewView: PreviewView? = null
    internal var studioRenderJob: Job? = null
    internal var countdownJob: Job? = null
    internal var lastSpokenTipId: String? = null
    internal var lastSpokenMs = 0L
    internal var tts: TextToSpeech? = null
    internal var lastAutoPreviewMs = 0L
    internal var lastAutoPreviewScene: SceneType? = null
    internal var lastOriginalPath: String? = null
    internal var lastOriginalForUri: Uri? = null
    internal var lastCaptureRecipe: EnhancementRecipe? = null
    internal var lastCapturePreset: PhotoPreset? = null
    internal data class PendingCapture(val file: File, val snapshot: CameraUiState, val extraFiles: List<File> = emptyList())
    internal val captureQueue = Channel<PendingCapture>(Channel.UNLIMITED)
    internal val maxPendingCaptures = 12

    internal var studioAutoSaveJob: Job? = null
    internal val studioHistory = RecipeHistory()
    internal var recipeClipboard: EnhancementRecipe? = null
    internal var studioLut: CubeLut? = null
    internal var smoothedEvStops = 0f
    internal var clapDetector: HandsFreeClapDetector? = null
    internal var voiceListener: VoiceCommandListener? = null
    internal var orientationListener: android.view.OrientationEventListener? = null
    internal var timelapseJob: Job? = null
    internal var bindRetryJob: Job? = null
    internal var bindRetryCount: Int = 0
    internal var timelapseActive = false
    @Volatile internal var timelapseFramesDir: File? = null
    internal var studioLeveledPath: String? = null
    internal val studioSaveMutex = Mutex()
    internal var shutterSoundPlayer: MediaActionSound? = null
    internal var lastPortraitWarnMs = 0L

    init {
        // Sequential background processor: camera stays free for rapid-fire shots
        viewModelScope.launch(Dispatchers.IO) {
            for (job in captureQueue) {
                processCapturedFile(job.file, job.snapshot, job.extraFiles)
            }
        }
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { saved ->
                _state.update { it.copy(settings = saved) }
                if (saved.voiceCoaching) {
                    ensureTts()
                } else {
                    lastSpokenTipId = null
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val thumb = MediaStoreHelper.loadLatestGalleryThumbnail(getApplication())
            if (thumb != null) {
                _state.update { it.copy(lastThumbUri = thumb.first, lastThumbBitmap = thumb.second) }
            }
        }
        detectExternalMic()
    }

    fun startSensors() {
        levelSensor.start()
        ensureOrientationListener()?.enable()
        updateHandsFree()
    }

    fun stopSensors() {
        levelSensor.stop()
        orientationListener?.disable()
        clapDetector?.stop()
    }

    private fun ensureOrientationListener(): android.view.OrientationEventListener? {
        if (orientationListener != null) return orientationListener
        val ctx = getApplication<Application>()
        orientationListener = object : android.view.OrientationEventListener(ctx) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val deg = ((orientation + 45) / 90 * 90) % 360
                if (deg == _state.value.deviceOrientationDegrees) return
                val surfaceRotation = when (deg) {
                    90 -> android.view.Surface.ROTATION_270
                    180 -> android.view.Surface.ROTATION_180
                    270 -> android.view.Surface.ROTATION_90
                    else -> android.view.Surface.ROTATION_0
                }
                _state.update { it.copy(deviceOrientationDegrees = deg) }
                cameraController.setTargetRotation(surfaceRotation)
            }
        }
        return orientationListener
    }

    private fun updateHandsFree() {
        val st = _state.value
        val onCamera = st.screen == AppScreen.CAMERA
        val voiceActive = onCamera && st.settings.voiceCommands && !st.isRecording
        if (voiceActive) {
            if (voiceListener == null) voiceListener = VoiceCommandListener(getApplication()) { cmd ->
                val cur = _state.value
                if (cur.screen != AppScreen.CAMERA || !cur.isCameraReady || cur.isRecording || cur.isCapturing) return@VoiceCommandListener
                when (cmd) {
                    "photo" -> if (cur.mode == CameraMode.VIDEO) showToast("Diga \"vídeo\" para gravar") else onShutterClicked()
                    "flip" -> switchLens()
                    "video" -> {
                        if (cur.mode != CameraMode.VIDEO) setMode(CameraMode.VIDEO)
                        showToast("Modo vídeo ativado — diga \"parar\" para encerrar")
                    }
                    "stop" -> if (cur.isTimelapseActive) stopTimelapseRecording()
                }
            }
            voiceListener?.start()
            clapDetector?.stop()
        } else {
            voiceListener?.stop()
            val clapActive = onCamera && st.settings.handFreeCapture && !st.settings.voiceCommands
            if (clapActive) {
                if (clapDetector == null) clapDetector = HandsFreeClapDetector(getApplication(), viewModelScope) {
                    val s = _state.value
                    if (s.screen == AppScreen.CAMERA && s.isCameraReady && !s.isRecording && !s.isCapturing && s.countdownRemaining == 0) {
                        onShutterClicked()
                    }
                }
                clapDetector?.start()
            } else clapDetector?.stop()
        }
    }

    fun cycleLongExposure() {
        val cur = _state.value
        if (cur.isRecording) { showToast("Pare a gravação primeiro"); return }
        val modes = LongExposureMode.entries
        val next = modes[(modes.indexOf(cur.longExposureMode) + 1) % modes.size]
        if (next == LongExposureMode.OFF) {
            _state.update { it.copy(longExposureMode = next) }
            if (cur.mode == CameraMode.MANUAL) resetManualSettings()
            showToast("Longa exposição desligada")
            return
        }
        if (cur.mode != CameraMode.MANUAL) setMode(CameraMode.MANUAL)
        val shutterNs = (next.durationSec * 1_000_000_000L).coerceIn(cur.shutterRangeNs.first, cur.shutterRangeNs.last)
        val supportedFull = shutterNs >= next.durationSec * 1_000_000_000L
        val manual = _state.value.manual.copy(iso = cur.isoRange.first, shutterSpeedNs = shutterNs)
        _state.update { it.copy(longExposureMode = next, manual = manual) }
        cameraController.applyManualSettings(manual, true)
        showToast(if (supportedFull) "Longa exposição: ${next.label} — use tripé" else "Sensor limita a ${shutterNs / 1_000_000} ms; use tripé")
    }

    fun initAndBind(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        activeLifecycleOwner = lifecycleOwner
        activePreviewView = previewView

        viewModelScope.launch {
            val diag = runCatching { cameraController.initialize() }.getOrElse { DeviceDiagnostics() }
                .copy(supportsHevc = cameraController.isHevcEncoderAvailable())
            _state.update { it.copy(diagnostics = diag) }
            rebindCamera()
        }
    }

    fun rebindCamera() {
        val owner = activeLifecycleOwner ?: return
        val pv = activePreviewView ?: return
        val st = _state.value
        val supportedVq = if (st.mode == CameraMode.VIDEO) {
            cameraController.getSupportedVideoQualities(st.lensFacing)
        } else {
            emptyList()
        }
        val effectiveVq = when {
            st.mode != CameraMode.VIDEO -> st.videoQuality
            supportedVq.contains(st.videoQuality) -> st.videoQuality
            supportedVq.isNotEmpty() -> supportedVq.first()
            else -> st.videoQuality
        }
        val supportedFps = if (st.mode == CameraMode.VIDEO) {
            cameraController.getSupportedVideoFps(st.lensFacing)
        } else { listOf(30) }
        val effectiveFps = if (supportedFps.contains(st.settings.videoFps)) st.settings.videoFps else 30
        val hevcAvailable = cameraController.isHevcEncoderAvailable()
        val supportedCodecs = if (hevcAvailable) listOf(VideoCodec.H264, VideoCodec.HEVC) else listOf(VideoCodec.H264)
        val effectiveCodec = if (st.settings.videoHevc && hevcAvailable) VideoCodec.HEVC else VideoCodec.H264
        val wideAvailable = cameraController.hasUltraWideLens(st.lensFacing)
        val useWideLens = wideAvailable && st.currentZoom < 0.88f

        bindRetryJob?.cancel()
        cameraController.bindCamera(
            lifecycleOwner = owner,
            previewView = pv,
            lensFacing = st.lensFacing,
            mode = st.mode,
            aspectRatio = st.settings.aspectRatio,
            jpegQuality = st.settings.jpegQuality,
            flash = st.flash,
            videoQuality = effectiveVq,
            videoFps = effectiveFps,
            stabilizationMode = st.settings.videoStabilization,
            preferHevc = effectiveCodec == VideoCodec.HEVC,
            useUltraWide = useWideLens,
            rawDngEnabled = st.settings.rawDngEnabled && st.diagnostics.supportsRawDng && st.mode != CameraMode.VIDEO,
            onBound = { minZ, maxZ, evMin, evMax, evStep, isoRange, shutterRange ->
                bindRetryCount = 0
                _state.update { cur ->
                    val safeZoom = cur.currentZoom.coerceIn(minZ, maxZ)
                    cur.copy(
                        isCameraReady = true,
                        minZoom = minZ,
                        maxZoom = maxZ,
                        currentZoom = safeZoom,
                        usingUltraWide = useWideLens,
                        supportsManualSensor = cameraController.supportsManualSensor,
                        isoRange = isoRange ?: (100..3200),
                        shutterRangeNs = shutterRange ?: (1_000_000L..250_000_000L),
                        videoQuality = if (cur.mode == CameraMode.VIDEO) effectiveVq else cur.videoQuality,
                        videoQualities = if (cur.mode == CameraMode.VIDEO) supportedVq else cur.videoQualities,
                        supportedVideoFps = supportedFps,
                        videoFps = effectiveFps,
                        videoStabilization = cur.settings.videoStabilization,
                        supportedVideoCodecs = supportedCodecs,
                        supportsHevc = hevcAvailable,
                        videoCodec = effectiveCodec,
                        isVideoMuted = cur.settings.videoMuted,
                        torchStrengthLevel = cur.settings.torchStrengthLevel,
                        manual = cur.manual.copy(
                            evMinIndex = evMin,
                            evMaxIndex = evMax,
                            evStep = evStep,
                            evIndex = cur.manual.evIndex.coerceIn(evMin, evMax)
                        )
                    )
                }
                cameraController.setZoomRatio(_state.value.currentZoom)
                cameraController.applyManualSettings(_state.value.manual, _state.value.mode == CameraMode.MANUAL)
                cameraController.setTorchStrength(_state.value.settings.torchStrengthLevel)
                cameraController.setTargetRotation(when (_state.value.deviceOrientationDegrees) {
                    90 -> android.view.Surface.ROTATION_270
                    180 -> android.view.Surface.ROTATION_180
                    270 -> android.view.Surface.ROTATION_90
                    else -> android.view.Surface.ROTATION_0
                })
            },
            onError = { err ->
                if (useWideLens) {
                    _state.update { it.copy(currentZoom = 1f, usingUltraWide = false) }
                    showToast("Ultra-wide indisponível; voltando para 1×")
                    rebindCamera()
                } else if (bindRetryCount < 3) {
                    val attempt = bindRetryCount++
                    _state.update { it.copy(isCameraReady = false) }
                    showToast("Câmera ocupada — reconectando (${attempt + 1}/3)…")
                    bindRetryJob = viewModelScope.launch {
                        delay(600L * (1L shl attempt))
                        rebindCamera()
                    }
                } else {
                    bindRetryCount = 0
                    showToast("Não foi possível iniciar a câmera: ${err.localizedMessage ?: "feche outros apps e tente novamente"}")
                }
            }
        )
    }

    private fun handleLiveAnalysis(analysis: LiveAnalysis) {
        _liveAnalysis.value = analysis
        val cur = _state.value
        val now = System.currentTimeMillis()

        // Smart Auto EV (only when user isn't in Manual mode and smartAutoEv is active)
        if (cur.mode != CameraMode.MANUAL && cur.mode != CameraMode.VIDEO && cur.settings.smartAutoEv && !cur.manual.focusLocked) {
            if (now - lastAutoEvMs >= 650L) {
                lastAutoEvMs = now
                val targetStops = SmartCoach.computeAutoEvStops(analysis)
                smoothedEvStops = SmartCoach.smoothAutoEv(targetStops, smoothedEvStops)
                val desiredStops = smoothedEvStops
                val step = cur.manual.evStep.coerceAtLeast(0.1f)
                val desiredIdx = (desiredStops / step).roundToInt()
                    .coerceIn(cur.manual.evMinIndex, cur.manual.evMaxIndex)

                // Hysteresis: only adopt a new target once it has been stable for a few frames,
                // so flickering scene classifications don't bounce the exposure on/off.
                val target: Int
                if (desiredIdx == stableEvTarget) {
                    evStableCount++
                    if (evStableCount >= 3) {
                        evStableCount = 0
                        target = desiredIdx
                    } else {
                        target = cur.manual.evIndex
                    }
                } else {
                    stableEvTarget = desiredIdx
                    evStableCount = 0
                    target = cur.manual.evIndex
                }

                // Always re-assert the exposure compensation (even if unchanged) so a capture,
                // focus re-metering, or extension session can never silently drop it.
                cameraController.setExposureCompensationIndex(target)
                if (target != cur.manual.evIndex) {
                    _state.update { it.copy(manual = it.manual.copy(evIndex = target)) }
                }
            }
        }

        // Update coaching tip gently (~every 900ms) so text never flickers nervously
        val newTip = if (now - lastTipUpdateMs >= 900L || analysis.scene != cur.analysis.scene) {
            lastTipUpdateMs = now
            if (cur.mode == CameraMode.VIDEO && !cur.isRecording) {
                SmartCoach.generateVideoTip(analysis, cur.currentZoom, cur.videoFps)
            } else SmartCoach.generateTip(
                analysis = analysis,
                level = cur.level,
                mode = cur.mode,
                currentZoom = cur.currentZoom,
                currentPreset = cur.selectedPreset,
                currentGrid = cur.settings.gridOverlay,
                smartAutoEvEnabled = cur.settings.smartAutoEv
            )
        } else {
            cur.currentTip
        }

        if (cur.settings.voiceCoaching && !cur.isRecording && newTip.id != lastSpokenTipId && now - lastSpokenMs >= 6000L) {
            lastSpokenTipId = newTip.id
            lastSpokenMs = now
            speak(newTip.headline)
        }

        // Smart Auto-Capture: face framed + steady hand + level for ~1 second -> shoot alone
        if (cur.settings.smartAutoCapture && cur.screen == AppScreen.CAMERA &&
            !cur.isCapturing && !cur.isProcessing && cur.isCameraReady &&
            cur.mode != CameraMode.MANUAL && cur.mode != CameraMode.VIDEO &&
            !cur.isRecording && cur.countdownRemaining == 0
        ) {
            val ready = analysis.faceCount > 0 && cur.level.isSteady && cur.level.isLevel &&
                (abs(analysis.centerLuma - analysis.borderLuma) < 55f)
            if (ready) {
                if (autoCaptureStableStartMs == 0L) {
                    autoCaptureStableStartMs = now
                    autoCaptureTriggeredForGesture = false
                } else if (now - autoCaptureStableStartMs >= 1100L) {
                    if (!autoCaptureTriggeredForGesture) {
                        autoCaptureTriggeredForGesture = true
                        speak("Pronto, sorria!")
                        onShutterClicked()
                    }
                }
            } else {
                autoCaptureStableStartMs = 0L
                autoCaptureTriggeredForGesture = false
            }
        } else {
            autoCaptureStableStartMs = 0L
        }

        // Preview of the Auto IA recipe (refresh ~700ms or when the scene changes) for live tint/HUD
        val autoPreview = if (cur.mode == CameraMode.VIDEO) {
            cur.autoAiPreviewRecipe
        } else if (now - lastAutoPreviewMs >= 700L || analysis.scene != lastAutoPreviewScene) {
            lastAutoPreviewMs = now
            lastAutoPreviewScene = analysis.scene
            ImageEnhancer.buildSmartRecipe(PhotoPreset.AUTO_AI, analysis, enableSmartSceneTuning = true)
        } else {
            cur.autoAiPreviewRecipe
        }

        val pushAnalysis = now - lastStateAnalysisMs >= 250L || analysis.scene != cur.analysis.scene
        if (pushAnalysis) lastStateAnalysisMs = now
        if (pushAnalysis || newTip != cur.currentTip || autoPreview != cur.autoAiPreviewRecipe) {
            _state.update {
                it.copy(
                    analysis = if (pushAnalysis) analysis else it.analysis,
                    currentTip = newTip,
                    autoAiPreviewRecipe = autoPreview
                )
            }
        }
    }

    private fun ensureTts() {
        if (tts != null) return
        tts = TextToSpeech(getApplication()) { status ->
            if (status == TextToSpeech.SUCCESS) {
                runCatching {
                    val brVoice = tts?.voices?.firstOrNull { v ->
                        v.locale.language == "pt" && (v.locale.country == "BR" || v.locale.country == "")
                    }
                    if (brVoice != null) {
                        @Suppress("DEPRECATION")
                        tts?.voice = brVoice
                    } else {
                        @Suppress("DEPRECATION")
                        tts?.setLanguage(java.util.Locale("pt", "BR"))
                    }
                }
            }
        }
    }

    private fun speak(text: String) {
        runCatching {
            ensureTts()
            val t = tts ?: return
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "coach_${System.currentTimeMillis()}")
        }
    }

    fun setMode(mode: CameraMode) {
        val cur = _state.value
        if (cur.mode == mode) return
        if (cur.isRecording) {
            showToast("Pare a gravação antes de trocar de modo")
            return
        }
        countdownJob?.cancel()
        val autoPreset = when (mode) {
            CameraMode.AUTO_PRO -> PhotoPreset.AUTO_AI
            CameraMode.PORTRAIT -> PhotoPreset.PORTRAIT_WARM
            CameraMode.NIGHT -> PhotoPreset.CLEAN_NIGHT
            CameraMode.MANUAL -> PhotoPreset.NATURAL_PRO
            CameraMode.VIDEO -> cur.selectedPreset
        }
        val autoZoom = when {
            mode == CameraMode.PORTRAIT && cur.lensFacing == CameraSelector.LENS_FACING_BACK &&
                cur.maxZoom >= 2f -> 2f
            // Ultra-wide auxiliary has no OIS and limited video modes: start video on 1x main
            mode == CameraMode.VIDEO && cur.currentZoom < 0.88f -> 1f
            else -> cur.currentZoom
        }
        _state.update {
            it.copy(
                mode = mode,
                selectedPreset = autoPreset,
                currentZoom = autoZoom,
                usingUltraWide = cameraController.hasUltraWideLens(cur.lensFacing) && autoZoom < 0.88f,
                countdownRemaining = 0,
                showProSliders = mode == CameraMode.MANUAL,
                showPresetStrip = if (mode == CameraMode.MANUAL || mode == CameraMode.VIDEO) false else it.showPresetStrip
            )
        }
        hapticTick()
        rebindCamera()
    }

    fun switchLens() {
        if (_state.value.isRecording) {
            showToast("Pare a gravação para trocar de câmera")
            return
        }
        if (_state.value.isCapturing) return
        val next = if (_state.value.lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        _state.update { it.copy(lensFacing = next, currentZoom = 1f, usingUltraWide = false) }
        hapticTick()
        rebindCamera()
    }

    fun setZoom(ratio: Float) {
        val st = _state.value
        val clamped = ratio.coerceIn(st.minZoom, st.maxZoom)
        val wideAvailable = cameraController.hasUltraWideLens(st.lensFacing)
        val wantWide = wideAvailable && clamped < 0.88f
        if (wantWide != st.usingUltraWide) {
            if (st.isRecording) return
            val targetZoom = if (wantWide) clamped else maxOf(clamped, 1f)
            _state.update { it.copy(currentZoom = targetZoom, usingUltraWide = wantWide) }
            hapticTick()
            rebindCamera()
            return
        }
        _state.update { it.copy(currentZoom = clamped) }
        cameraController.setZoomRatio(clamped)
    }

    fun cycleFlash() {
        val cur = _state.value
        val next = if (cur.mode == CameraMode.VIDEO) {
            if (cur.flash == FlashOption.OFF) FlashOption.ON else FlashOption.OFF
        } else {
            when (cur.flash) {
                FlashOption.OFF -> FlashOption.AUTO
                FlashOption.AUTO -> FlashOption.ON
                FlashOption.ON -> FlashOption.OFF
            }
        }
        _state.update { it.copy(flash = next) }
        if (cur.mode == CameraMode.VIDEO) {
            cameraController.setTorch(next == FlashOption.ON && cur.lensFacing == CameraSelector.LENS_FACING_BACK)
        } else {
            cameraController.setFlashMode(next)
        }
        hapticTick()
    }

    fun cycleTimer() {
        val next = when (_state.value.timer) {
            TimerOption.OFF -> TimerOption.THREE
            TimerOption.THREE -> TimerOption.TEN
            TimerOption.TEN -> TimerOption.OFF
        }
        _state.update { it.copy(timer = next) }
        hapticTick()
    }

    fun selectPreset(preset: PhotoPreset) {
        if (_state.value.mode == CameraMode.VIDEO) return
        _state.update { it.copy(selectedPreset = preset) }
        hapticTick()
    }

    fun togglePresetStrip() {
        if (_state.value.mode == CameraMode.VIDEO) return
        _state.update { it.copy(showPresetStrip = !it.showPresetStrip, showProSliders = false) }
    }

    fun toggleProSliders() {
        if (_state.value.mode == CameraMode.VIDEO) return
        _state.update { it.copy(showProSliders = !it.showProSliders, showPresetStrip = false) }
    }

    fun toggleCoachExpanded() {
        _state.update { it.copy(showCoachExpanded = !it.showCoachExpanded) }
    }

    fun setSettingsSheetVisible(visible: Boolean) {
        if (visible && _state.value.isRecording) {
            showToast("Pare a gravação para abrir os ajustes")
            return
        }
        _state.update { it.copy(showSettingsSheet = visible) }
    }

    fun updateSettings(newSettings: CameraSettings, needsRebind: Boolean = false) {
        if (_state.value.isRecording && needsRebind) {
            showToast("Pare a gravação para alterar ajustes da câmera")
            return
        }
        _state.update { it.copy(settings = newSettings) }
        viewModelScope.launch { settingsStore.update(newSettings) }
        updateHandsFree()
        if (needsRebind) rebindCamera()
    }

    fun cycleGridOverlay() {
        val entries = GridOverlayType.entries
        val curIdx = entries.indexOf(_state.value.settings.gridOverlay)
        val next = entries[(curIdx + 1) % entries.size]
        updateSettings(_state.value.settings.copy(gridOverlay = next))
        showToast("Grade: ${next.label}")
    }

    fun applyCoachingTipAction(tip: CoachingTip) {
        val cur = _state.value
        tip.suggestedEvOffset?.let { offsetStops ->
            val idx = (offsetStops / cur.manual.evStep.coerceAtLeast(0.1f)).roundToInt()
                .coerceIn(cur.manual.evMinIndex, cur.manual.evMaxIndex)
            setEvIndex(idx)
        }
        tip.suggestedPreset?.let { selectPreset(it) }
        tip.suggestedGrid?.let { updateSettings(cur.settings.copy(gridOverlay = it)) }
        _state.update { it.copy(showCoachExpanded = false) }
        showToast("Ajuste aplicado ✨")
        hapticTick()
    }

    fun applyProTipToCamera(tip: ProTipItem) {
        val cur = _state.value
        val nextMode = tip.tryMode ?: cur.mode
        val nextPreset = tip.tryPreset ?: cur.selectedPreset
        val nextZoom = tip.tryZoom ?: cur.currentZoom
        val nextSettings = if (tip.tryGrid != null) cur.settings.copy(gridOverlay = tip.tryGrid) else cur.settings
        _state.update {
            it.copy(
                screen = AppScreen.CAMERA,
                mode = nextMode,
                selectedPreset = nextPreset,
                currentZoom = nextZoom,
                settings = nextSettings,
                showProSliders = nextMode == CameraMode.MANUAL
            )
        }
        viewModelScope.launch { settingsStore.update(nextSettings) }
        rebindCamera()
        showToast("Configurado para: ${tip.title}")
    }

    fun tapToFocus(x: Float, y: Float, lock: Boolean = false) {
        val pv = activePreviewView ?: return
        cameraController.tapToFocus(pv, x, y, lock)
        _state.update { it.copy(manual = it.manual.copy(focusLocked = lock)) }
        hapticTick()
    }

    fun unlockFocus() {
        cameraController.cancelFocusLock()
        _state.update { it.copy(manual = it.manual.copy(focusLocked = false)) }
    }

    fun setPortraitFx(fx: Int) {
        val cur = _state.value
        val v = fx.coerceIn(0, 16)
        if (cur.settings.portraitFx == v) return
        updateSettings(cur.settings.copy(portraitFx = v))
        hapticTick()
    }

    fun setEvIndex(index: Int) {
        val cur = _state.value
        val clamped = index.coerceIn(cur.manual.evMinIndex, cur.manual.evMaxIndex)
        val updated = cur.manual.copy(evIndex = clamped)
        _state.update { it.copy(manual = updated) }
        cameraController.setExposureCompensationIndex(clamped)
    }

    fun setManualIso(iso: Int?) {
        val updated = _state.value.manual.copy(iso = iso)
        _state.update { it.copy(manual = updated) }
        cameraController.applyManualSettings(updated, _state.value.mode == CameraMode.MANUAL)
    }

    fun setManualShutter(ns: Long?) {
        val updated = _state.value.manual.copy(shutterSpeedNs = ns)
        _state.update { it.copy(manual = updated) }
        cameraController.applyManualSettings(updated, _state.value.mode == CameraMode.MANUAL)
    }

    fun setWbMode(wb: WhiteBalanceMode) {
        val updated = _state.value.manual.copy(wbMode = wb)
        _state.update { it.copy(manual = updated) }
        cameraController.applyManualSettings(updated, _state.value.mode == CameraMode.MANUAL)
    }

    fun resetManualSettings() {
        val cur = _state.value
        val reset = cur.manual.copy(evIndex = 0, iso = null, shutterSpeedNs = null, wbMode = WhiteBalanceMode.AUTO, focusLocked = false)
        _state.update { it.copy(manual = reset) }
        cameraController.cancelFocusLock()
        cameraController.applyManualSettings(reset, false)
        showToast("Exposição e cores em Auto")
    }

    fun onShutterClicked() {
        val st = _state.value
        if (st.isCapturing || !st.isCameraReady) return

        if (st.mode == CameraMode.VIDEO) {
            if (st.isTimelapseActive) {
                stopTimelapseRecording()
            } else if (st.isRecording) {
                cameraController.stopRecording()
            } else if (st.timelapseInterval != TimelapseInterval.OFF) {
                startTimelapseRecording()
            } else {
                startVideoRecording()
            }
            return
        }

        if (st.countdownRemaining > 0) {
            countdownJob?.cancel()
            _state.update { it.copy(countdownRemaining = 0) }
            return
        }

        val seconds = st.timer.seconds
        if (seconds <= 0) {
            executeCapture()
        } else {
            countdownJob = viewModelScope.launch {
                for (s in seconds downTo 1) {
                    _state.update { it.copy(countdownRemaining = s) }
                    hapticTick()
                    delay(1000L)
                }
                _state.update { it.copy(countdownRemaining = 0) }
                executeCapture()
            }
        }
    }

    fun openTipsLibrary() {
        if (_state.value.isRecording) {
            showToast("Pare a gravação antes de abrir as dicas")
            return
        }
        _state.update { it.copy(screen = AppScreen.TIPS_LIBRARY, showCoachExpanded = false) }
    }

    fun openCameraScreen() {
        _state.update { it.copy(screen = AppScreen.CAMERA) }
        updateHandsFree()
    }

    suspend fun exportFavoritesBackup(): String = settingsStore.exportFavoritesJson()
    suspend fun importFavoritesBackup(json: String): Int = settingsStore.importFavoritesJson(json)

    fun openGallery() {
        if (_state.value.isRecording) {
            showToast("Pare a gravação antes de abrir a galeria")
            return
        }
        _state.update { it.copy(screen = AppScreen.GALLERY, showCoachExpanded = false) }
    }

    // === FAVORITE RECIPES ===
    fun saveCurrentRecipeAsFavorite() {
        val r = _state.value.studioRecipe
        if (r == EnhancementRecipe()) {
            showToast("Ajuste algo primeiro para salvar uma receita")
            return
        }
        viewModelScope.launch {
            val name = "Receita ${System.currentTimeMillis().toString().takeLast(4)}"
            settingsStore.saveFavoriteRecipe(name, r)
            loadFavoriteRecipes()
            showToast("Receita salva: $name ✨")
        }
    }

    fun applyFavoriteRecipe(name: String, recipe: EnhancementRecipe) {
        _state.update { it.copy(studioRecipe = recipe, studioPreset = null, studioSavedFeedback = null) }
        renderStudioPreview(recipe)
        showToast("Aplicado: $name")
        hapticTick()
    }

    fun deleteFavoriteRecipe(name: String) {
        viewModelScope.launch {
            settingsStore.deleteFavoriteRecipe(name)
            loadFavoriteRecipes()
            showToast("Receita removida")
        }
    }

    internal val favoriteRecipesFlow = MutableStateFlow<List<Pair<String, EnhancementRecipe>>>(emptyList())
    val favoriteRecipes: StateFlow<List<Pair<String, EnhancementRecipe>>> = favoriteRecipesFlow.asStateFlow()

    private fun loadFavoriteRecipes() {
        viewModelScope.launch {
            favoriteRecipesFlow.value = settingsStore.loadFavoriteRecipes()
        }
    }

    fun refreshFavoriteRecipes() = loadFavoriteRecipes()

    // === AUTO-LEVEL (straighten horizon) ===
    fun consumeToast() {
        _state.update { it.copy(toastMessage = null) }
    }

    internal fun showToast(msg: String) {
        _state.update { it.copy(toastMessage = msg) }
    }

    internal fun hapticTick() {
        if (!_state.value.settings.hapticFeedback) return
        vibrate(14L, 90)
    }

    internal fun hapticClick() {
        if (!_state.value.settings.hapticFeedback) return
        vibrate(28L, 180)
    }

    internal fun vibrate(durationMs: Long, amplitude: Int) {
        runCatching {
            val ctx = getApplication<Application>()
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = ctx.getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Application.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            }
        }
    }

    fun onHostPause() {
        clapDetector?.stop()
        if (_state.value.isRecording) {
            cameraController.stopRecording()
            _state.update {
                it.copy(
                    isRecording = false,
                    isRecordingPaused = false,
                    recordingDurationMs = 0L,
                    videoAudioActive = false,
                    videoAudioDb = -90f
                )
            }
        }
        countdownJob?.cancel()
        _state.update { it.copy(countdownRemaining = 0) }
    }

    override fun onCleared() {
        voiceListener?.stop()
        clapDetector?.stop()
        timelapseActive = false
        timelapseJob?.cancel()
        timelapseFramesDir?.deleteRecursively()
        super.onCleared()
        clearLeveledFile()
        levelSensor.stop()
        cameraController.stopRecording()
        cameraController.release()
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        runCatching { shutterSoundPlayer?.release() }
        shutterSoundPlayer = null
    }
}
