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

    private val settingsStore = SettingsStore(application)
    private val _state = MutableStateFlow(CameraUiState())
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    private val cameraController = CameraController(application) { analysis ->
        handleLiveAnalysis(analysis)
    }

    private val levelSensor = LevelSensor(application) { levelState ->
        _state.update { current ->
            current.copy(level = levelState)
        }
    }

    private var lastAutoEvMs = 0L
    private var lastTipUpdateMs = 0L
    private var stableEvTarget = 0
    private var evStableCount = 0
    private var activeLifecycleOwner: LifecycleOwner? = null
    private var autoCaptureStableStartMs = 0L
    private var autoCaptureTriggeredForGesture = false
    private var activePreviewView: PreviewView? = null
    private var studioRenderJob: Job? = null
    private var countdownJob: Job? = null
    private var lastSpokenTipId: String? = null
    private var lastSpokenMs = 0L
    private var tts: TextToSpeech? = null
    private var lastAutoPreviewMs = 0L
    private var lastAutoPreviewScene: SceneType? = null
    private var lastOriginalPath: String? = null
    private var lastOriginalForUri: Uri? = null
    private var lastCaptureRecipe: EnhancementRecipe? = null
    private var lastCapturePreset: PhotoPreset? = null
    private data class PendingCapture(val file: File, val snapshot: CameraUiState, val extraFiles: List<File> = emptyList())
    private val captureQueue = Channel<PendingCapture>(Channel.UNLIMITED)
    private val maxPendingCaptures = 12

    private var studioAutoSaveJob: Job? = null
    private val studioHistory = RecipeHistory()
    private var recipeClipboard: EnhancementRecipe? = null
    private var studioLut: CubeLut? = null
    private var smoothedEvStops = 0f
    private var clapDetector: HandsFreeClapDetector? = null
    private var voiceListener: VoiceCommandListener? = null
    private var orientationListener: android.view.OrientationEventListener? = null
    private var timelapseJob: Job? = null
    private var bindRetryJob: Job? = null
    private var bindRetryCount: Int = 0
    private var timelapseActive = false
    @Volatile private var timelapseFramesDir: File? = null
    private var studioLeveledPath: String? = null
    private val studioSaveMutex = Mutex()
    private var shutterSoundPlayer: MediaActionSound? = null
    private var lastPortraitWarnMs = 0L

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

        _state.update { it.copy(analysis = analysis, currentTip = newTip, autoAiPreviewRecipe = autoPreview) }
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

    // === VIDEO RECORDING ===

    fun cycleVideoQuality() {
        val cur = _state.value
        if (cur.mode != CameraMode.VIDEO) return
        if (cur.isRecording) {
            showToast("Pare a gravação para mudar a qualidade")
            return
        }
        val list = cur.videoQualities.ifEmpty { VideoQuality.entries }
        if (list.size <= 1) {
            showToast("Qualidade máxima suportada: ${cur.videoQuality.label}")
            return
        }
        val idx = list.indexOf(cur.videoQuality).let { if (it < 0) 0 else (it + 1) % list.size }
        setVideoQuality(list[idx])
    }

    fun setVideoQuality(quality: VideoQuality) {
        val cur = _state.value
        if (cur.isRecording) {
            showToast("Pare a gravação para mudar a qualidade")
            return
        }
        if (cur.videoQuality == quality) return
        _state.update { it.copy(videoQuality = quality) }
        showToast("Qualidade do vídeo: ${quality.label}")
        hapticTick()
        if (cur.mode == CameraMode.VIDEO) rebindCamera()
    }

    fun cycleVideoFps() {
        val cur = _state.value
        if (cur.mode != CameraMode.VIDEO) return
        if (cur.isRecording) {
            showToast("Pare a gravação para mudar os FPS")
            return
        }
        val list = cur.supportedVideoFps.ifEmpty { listOf(30) }
        if (list.size <= 1) {
            showToast("Somente ${list.first()} fps disponível neste sensor")
            return
        }
        val idx = list.indexOf(cur.videoFps).let { if (it < 0) 0 else (it + 1) % list.size }
        setVideoFps(list[idx])
    }

    fun setVideoFps(fps: Int) {
        val cur = _state.value
        if (cur.isRecording) {
            showToast("Pare a gravação para mudar os FPS")
            return
        }
        val supported = cur.supportedVideoFps.ifEmpty { listOf(30) }
        val chosen = if (supported.contains(fps)) fps else 30
        _state.update { it.copy(videoFps = chosen) }
        updateSettings(cur.settings.copy(videoFps = chosen))
        if (cur.mode == CameraMode.VIDEO) rebindCamera()
        showToast("Vídeo: ${_state.value.videoQuality.shortLabel} @ ${chosen} fps")
    }

    fun cycleVideoStabilization() {
        val cur = _state.value
        if (cur.isRecording) {
            showToast("Pare a gravação para alterar a estabilização")
            return
        }
        val modes = VideoStabilizationMode.entries
        val next = modes[(modes.indexOf(cur.settings.videoStabilization) + 1) % modes.size]
        updateSettings(cur.settings.copy(videoStabilization = next))
        _state.update { it.copy(videoStabilization = next) }
        if (cur.mode == CameraMode.VIDEO) rebindCamera()
        showToast("Estabilização: ${next.label}")
    }

    fun toggleVideoMute() {
        val cur = _state.value
        if (cur.isRecording) {
            showToast("Pare a gravação para alterar o áudio")
            return
        }
        val next = !cur.settings.videoMuted
        updateSettings(cur.settings.copy(videoMuted = next))
        _state.update { it.copy(isVideoMuted = next) }
        showToast(if (next) "Vídeo sem áudio (mudo)" else "Vídeo com áudio")
    }

    fun cycleTorchStrength() {
        val cur = _state.value
        val next = if (cur.settings.torchStrengthLevel >= 3) 1 else cur.settings.torchStrengthLevel + 1
        updateSettings(cur.settings.copy(torchStrengthLevel = next))
        _state.update { it.copy(torchStrengthLevel = next) }
        cameraController.setTorchStrength(next)
        val label = when (next) { 1 -> "Baixa"; 2 -> "Média"; else -> "Alta" }
        showToast("Intensidade da tocha: $label")
    }

    fun toggleAeAfLock() {
        val cur = _state.value
        val lock = !cur.aeAfLocked
        if (lock) {
            cameraController.cancelFocusLock()
        }
        _state.update { it.copy(aeAfLocked = lock, manual = it.manual.copy(focusLocked = lock)) }
        showToast(if (lock) "AE/AF travados" else "AE/AF automáticos")
    }

    fun captureVideoSnapshot() {
        val cur = _state.value
        if (!cur.isRecording || cur.isRecordingPaused) {
            showToast("Inicie a gravação para capturar foto")
            return
        }
        val ctx = getApplication<Application>()
        val file = File(ctx.cacheDir, "snapshot_${System.currentTimeMillis()}.jpg")
        cameraController.takeVideoSnapshot(file) { ok ->
            if (!ok) {
                file.delete()
                showToast("Não foi possível capturar a foto")
                return@takeVideoSnapshot
            }
            viewModelScope.launch(Dispatchers.IO) {
                val saved = runCatching {
                    val mirror = cur.lensFacing == CameraSelector.LENS_FACING_FRONT && cur.settings.mirrorFront
                    val uri = if (mirror) {
                        val bmp = MediaStoreHelper.loadSampledBitmapFromFile(file.absolutePath, maxDim = 4096)
                        if (bmp != null) {
                            val mirrored = ImageEnhancer.mirrorHorizontal(bmp)
                            if (mirrored !== bmp) bmp.recycle()
                            val u = MediaStoreHelper.saveBitmapToGallery(
                                context = ctx,
                                bitmap = mirrored,
                                displayName = MediaStoreHelper.generateFileName("VIDEO_SNAP"),
                                quality = cur.settings.jpegQuality,
                                exifSourcePath = null,
                                description = "camera | Vídeo | Snapshot"
                            )
                            mirrored.recycle()
                            u
                        } else MediaStoreHelper.saveJpegFileToGallery(ctx, file, MediaStoreHelper.generateFileName("VIDEO_SNAP"))
                    } else {
                        MediaStoreHelper.saveJpegFileToGallery(ctx, file, MediaStoreHelper.generateFileName("VIDEO_SNAP"))
                    }
                    file.delete()
                    uri
                }.getOrNull()
                withContext(Dispatchers.Main) {
                    if (saved != null) {
                        showToast("Foto rápida salva em Pictures/camera")
                        hapticTick()
                    } else showToast("Falha ao salvar foto do vídeo")
                }
            }
        }
    }

    private fun detectExternalMic() {
        runCatching {
            val am = getApplication<Application>().getSystemService(AudioManager::class.java)
            val external = am?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.firstOrNull { d ->
                d.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    d.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    d.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    d.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && d.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
            _state.update { it.copy(externalMicName = external?.productName?.toString()?.takeIf { n -> n.isNotBlank() }) }
        }
    }

    fun setVideoCodec(codec: VideoCodec) {
        val cur = _state.value
        if (cur.isRecording) {
            showToast("Pare a gravação para mudar o codec")
            return
        }
        if (codec == VideoCodec.HEVC && !cur.supportsHevc) {
            showToast("H.265/HEVC não suportado neste aparelho")
            return
        }
        updateSettings(cur.settings.copy(videoHevc = codec == VideoCodec.HEVC))
        _state.update { it.copy(videoCodec = codec) }
        if (cur.mode == CameraMode.VIDEO) rebindCamera()
        showToast("Codec: ${codec.label}")
    }

    fun cycleTimelapseInterval() {
        val cur = _state.value
        if (cur.isRecording || cur.isTimelapseEncoding) { showToast("Pare a gravação primeiro"); return }
        val entries = TimelapseInterval.entries
        val next = entries[(entries.indexOf(cur.timelapseInterval) + 1) % entries.size]
        _state.update { it.copy(timelapseInterval = next) }
        showToast(if (next == TimelapseInterval.OFF) "Timelapse desligado" else "Timelapse: 1 foto a cada ${next.seconds}s")
    }

    private fun startTimelapseRecording() {
        val st = _state.value
        if (st.isRecording || st.isTimelapseEncoding || st.timelapseInterval == TimelapseInterval.OFF) return
        val ctx = getApplication<Application>()
        val dir = File(ctx.cacheDir, "timelapse_${System.currentTimeMillis()}").apply { mkdirs() }
        timelapseFramesDir = dir
        timelapseActive = true
        _state.update { it.copy(isRecording = true, isRecordingPaused = false, recordingDurationMs = 0L, isTimelapseActive = true, thermalWarning = null) }
        val start = System.currentTimeMillis()
        val intervalMs = st.timelapseInterval.seconds * 1000L
        timelapseJob = viewModelScope.launch(Dispatchers.IO) {
            var idx = 0
            while (isActive && timelapseActive) {
                val raw = File(dir, "raw_${idx}_${System.currentTimeMillis()}.jpg")
                val got = kotlinx.coroutines.CompletableDeferred<Boolean>()
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    cameraController.takePhotoToFile(raw, { got.complete(true) }, { got.complete(false) })
                }
                val ok = runCatching { got.await() }.getOrDefault(false)
                if (ok) {
                    runCatching {
                        val bmp = android.graphics.BitmapFactory.decodeFile(raw.absolutePath)
                        if (bmp != null) {
                            val w = 1280; val h = 720
                            val scaled = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            val c = android.graphics.Canvas(scaled)
                            c.drawColor(android.graphics.Color.BLACK)
                            val sc = maxOf(w.toFloat() / bmp.width, h.toFloat() / bmp.height)
                            val dw = (bmp.width * sc).toInt(); val dh = (bmp.height * sc).toInt()
                            c.drawBitmap(bmp, null, android.graphics.Rect((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                            java.io.FileOutputStream(File(dir, "frame_${idx.toString().padStart(5, '0')}.jpg")).use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, 90, out) }
                            bmp.recycle(); scaled.recycle()
                        }
                    }
                    raw.delete()
                    idx++
                    val elapsed = System.currentTimeMillis() - start
                    _state.update { it.copy(recordingDurationMs = elapsed) }
                }
                val spent = System.currentTimeMillis() - (start + idx * intervalMs)
                if (spent < intervalMs) delay(intervalMs - spent)
            }
        }
        showToast("Timelapse iniciado (${st.timelapseInterval.label}) — toque para parar")
        hapticTick()
    }

    private fun stopTimelapseRecording() {
        if (!timelapseActive) return
        voiceListener?.stop()
        clapDetector?.stop()
        timelapseActive = false
        timelapseJob?.cancel(); timelapseJob = null
        _state.update { it.copy(isRecording = false, isTimelapseActive = false, isRecordingPaused = false) }
        val dir = timelapseFramesDir
        val ctx = getApplication<Application>()
        if (dir == null) return
        val frames = dir.listFiles { f -> f.name.startsWith("frame_") && f.name.endsWith(".jpg") }?.sortedBy { it.name }.orEmpty()
        if (frames.size < 2) {
            showToast("Grave pelo menos 2 quadros para gerar o timelapse")
            dir.deleteRecursively(); timelapseFramesDir = null
            return
        }
        _state.update { it.copy(isTimelapseEncoding = true) }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                val tmp = File(ctx.cacheDir, "timelapse_${System.currentTimeMillis()}.mp4")
                val encoded = TimelapseEncoder.encode(frames, tmp)
                if (!encoded) { tmp.delete(); return@withContext false }
                runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, "TIMELAPSE_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4")
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/camera")
                    }
                    val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
                    ctx.contentResolver.openOutputStream(uri)?.use { out -> tmp.inputStream().use { it.copyTo(out) } }
                    _state.update { it.copy(lastThumbUri = uri, lastThumbIsVideo = true) }
                    true
                }.getOrDefault(false).also { tmp.delete() }
            }
            dir.deleteRecursively(); timelapseFramesDir = null
            withContext(Dispatchers.Main) {
                _state.update { it.copy(isTimelapseEncoding = false, recordingDurationMs = 0L) }
                showToast(if (ok) "Timelapse salvo em Movies/camera ✓ (${frames.size} quadros)" else "Falha ao codificar timelapse")
                if (ok) hapticTick()
            }
        }
    }

    private fun startVideoRecording() {
        val ctx = getApplication<Application>()
        val st = _state.value
        if (st.mode != CameraMode.VIDEO || st.isRecording) return

        // Refuse to start when storage is nearly full (avoids a truncated MP4).
        val freeBytes = runCatching {
            StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
        }.getOrDefault(Long.MAX_VALUE)
        if (freeBytes < 250L * 1024L * 1024L) {
            showToast("Espaço insuficiente para gravar (mínimo 250 MB livres)")
            return
        }

        val micPermission = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val withAudio = micPermission && !st.settings.videoMuted

        // Thermal guard: when the SoC is already warm, do not start a 60fps encode.
        val thermal = ThermalGuard.status(runCatching { ctx.getSystemService(PowerManager::class.java) }.getOrNull())
        if (!ThermalGuard.allowsHighLoad(thermal)) {
            _state.update { it.copy(thermalWarning = ThermalGuard.message(thermal) ?: "Aparelho aquecido: prefira 30fps") }
            if (st.videoFps >= 60) {
                showToast("Aparelho aquecido: mude para 30fps antes de gravar")
                return
            }
        } else {
            _state.update { it.copy(thermalWarning = null) }
        }
        detectExternalMic()

        val contentValues = ContentValues().apply {
            val name = "VID_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/camera")
            }
        }
        val outputOptions = MediaStoreOutputOptions.Builder(
            ctx.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(contentValues).build()

        val started = cameraController.startRecording(
            context = ctx.applicationContext,
            outputOptions = outputOptions,
            withAudio = withAudio
        ) { event ->
            handleVideoEvent(event)
        }

        if (started) {
            _state.update {
                it.copy(
                    isRecording = true,
                    isRecordingPaused = false,
                    recordingDurationMs = 0L
                )
            }
            hapticClick()
            if (!withAudio && !st.settings.videoMuted) {
                showToast("Gravando sem áudio (permissão de microfone negada)")
            } else if (withAudio && _state.value.externalMicName != null) {
                showToast("Microfone externo: ${_state.value.externalMicName}")
            }
        } else {
            showToast("Não foi possível iniciar a gravação")
        }
    }

    private fun handleVideoEvent(event: VideoRecordEvent) {
        when (event) {
            is VideoRecordEvent.Start -> {
                _state.update {
                    it.copy(isRecording = true, isRecordingPaused = false, recordingDurationMs = 0L)
                }
            }
            is VideoRecordEvent.Status -> {
                val stats = event.recordingStats
                val ms = stats.recordedDurationNanos / 1_000_000L
                val audioStats = stats.audioStats
                val hasAudio = audioStats.hasAudio()
                val amplitude = if (hasAudio) audioStats.audioAmplitude else 0.0
                val db = if (hasAudio && amplitude > 0.0) {
                    (20.0 * log10(amplitude)).toFloat().coerceIn(-60f, 0f)
                } else -90f
                _state.update {
                    it.copy(
                        isRecording = true,
                        recordingDurationMs = ms,
                        videoAudioActive = hasAudio,
                        videoAudioDb = db
                    )
                }
            }
            is VideoRecordEvent.Pause -> {
                _state.update { it.copy(isRecordingPaused = true) }
            }
            is VideoRecordEvent.Resume -> {
                _state.update { it.copy(isRecordingPaused = false) }
            }
            is VideoRecordEvent.Finalize -> {
                _state.update {
                    it.copy(
                        isRecording = false,
                        isRecordingPaused = false,
                        recordingDurationMs = 0L,
                        videoAudioActive = false,
                        videoAudioDb = -90f
                    )
                }
                if (event.hasError()) {
                    val msg = when (event.error) {
                        VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE -> "Sem espaço para gravar o vídeo"
                        VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED -> "Limite de tamanho do vídeo atingido"
                        VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA -> "Gravação cancelada"
                        VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE -> "Gravação interrompida"
                        else -> "Erro ao gravar vídeo (${event.error})"
                    }
                    showToast(msg)
                } else {
                    val uri = event.outputResults.outputUri
                    if (uri != Uri.EMPTY) {
                        val useHevc = _state.value.videoCodec == VideoCodec.HEVC && cameraController.isHevcEncoderAvailable()
                        if (useHevc) showToast("Convertendo vídeo para H.265/HEVC…") else showToast("Vídeo salvo em Movies/camera (Filmes)")
                        hapticTick()
                        viewModelScope.launch(Dispatchers.IO) {
                            val finalUri = if (useHevc) {
                                val converted = runCatching {
                                    HevcTranscoder.transcodeToGallery(
                                        getApplication(),
                                        uri,
                                        "VID_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}_HEVC.mp4"
                                    )
                                }.getOrNull()
                                if (converted != null) {
                                    // Re-run encoding off the main thread is unnecessary: method does the heavy work.
                                    runCatching { getApplication<Application>().contentResolver.delete(uri, null, null) }
                                    withContext(Dispatchers.Main) { showToast("Vídeo HEVC salvo em Movies/camera ✓") }
                                    converted
                                } else {
                                    withContext(Dispatchers.Main) { showToast("Conversão HEVC falhou; mantido H.264") }
                                    null
                                }
                            } else null
                            val display = finalUri ?: uri
                            val thumb = MediaStoreHelper.loadVideoThumbnail(getApplication(), display, 180)
                            withContext(Dispatchers.Main) {
                                _state.update {
                                    it.copy(
                                        lastThumbUri = display,
                                        lastThumbBitmap = thumb ?: it.lastThumbBitmap,
                                        lastThumbIsVideo = true
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    fun toggleVideoPause() {
        val cur = _state.value
        if (!cur.isRecording || cur.mode != CameraMode.VIDEO) return
        if (cur.isRecordingPaused) {
            cameraController.resumeRecording()
        } else {
            cameraController.pauseRecording()
        }
        hapticTick()
    }

    private fun enqueueCapturedFile(savedFile: File, snapshot: CameraUiState, extraFiles: List<File> = emptyList()) {
        val cur = _state.value
        if (cur.pendingCaptures >= maxPendingCaptures) {
            savedFile.delete(); extraFiles.forEach { it.delete() }
            _state.update { it.copy(isCapturing = false) }
            showToast("Aguarde as fotos da fila serem otimizadas")
            return
        }
        val sent = captureQueue.trySend(PendingCapture(savedFile, snapshot, extraFiles))
        if (sent.isFailure) {
            savedFile.delete(); extraFiles.forEach { it.delete() }
            _state.update { it.copy(isCapturing = false) }
            showToast("Não foi possível enfileirar a foto")
            return
        }
        _state.update {
            it.copy(
                isCapturing = false,
                isProcessing = true,
                pendingCaptures = it.pendingCaptures + 1
            )
        }
    }

    private fun finishPendingCapture() {
        _state.update { s ->
            val remaining = (s.pendingCaptures - 1).coerceAtLeast(0)
            s.copy(pendingCaptures = remaining, isProcessing = remaining > 0)
        }
    }

    private fun executeCapture() {
        val ctx = getApplication<Application>()
        val st = _state.value
        val tempFile = File(ctx.cacheDir, "raw_capture_${System.currentTimeMillis()}.jpg")

        _state.update {
            it.copy(
                isCapturing = true,
                captureFlashTrigger = it.captureFlashTrigger + 1
            )
        }
        hapticClick()
        if (st.settings.shutterSound) {
            runCatching {
                val player = shutterSoundPlayer ?: MediaActionSound().also {
                    it.load(MediaActionSound.SHUTTER_CLICK)
                    shutterSoundPlayer = it
                }
                player.play(MediaActionSound.SHUTTER_CLICK)
            }
        }

        val wantNight = st.settings.nightMultiFrameEnabled &&
            (st.selectedPreset == PhotoPreset.CLEAN_NIGHT || st.analysis.scene == SceneType.LOW_LIGHT)
        val wantHdr = st.settings.hdrPlusEnabled && st.analysis.scene == SceneType.BACKLIGHT
        val rawRequested = st.settings.rawDngEnabled && st.diagnostics.supportsRawDng && st.mode != CameraMode.VIDEO
        val extraCount = if ((wantNight || wantHdr) && !st.settings.saveOriginalToo && !rawRequested) 2 else 0
        if (rawRequested) {
            val rawFile = File(ctx.cacheDir, "raw_${System.currentTimeMillis()}.dng")
            cameraController.takePhotoWithRawToFiles(
                jpegFile = tempFile,
                rawFile = rawFile,
                onSaved = { savedFile ->
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching {
                            val savedRaw = MediaStoreHelper.saveRawFileToGallery(
                                ctx,
                                rawFile,
                                "RAW_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.dng"
                            )
                            rawFile.delete()
                            if (savedRaw != null) withContext(Dispatchers.Main) { showToast("RAW/DNG salvo em Pictures/camera/RAW ✓") }
                        }
                    }
                    enqueueCapturedFile(savedFile, st)
                },
                onError = { err ->
                    rawFile.delete()
                    _state.update { it.copy(isCapturing = false, isProcessing = it.pendingCaptures > 0) }
                    showToast("Falha no RAW/DNG: ${err.localizedMessage ?: "erro"}")
                }
            )
            return
        }
        cameraController.takePhotoToFile(
            outputFile = tempFile,
            onSaved = { savedFile ->
                if (extraCount == 0) {
                    enqueueCapturedFile(savedFile, st)
                } else {
                    val extras = mutableListOf<File>()
                    fun captureExtra(remaining: Int) {
                        if (remaining <= 0) {
                            enqueueCapturedFile(savedFile, st, extras.toList())
                            return
                        }
                        val f = File(ctx.cacheDir, "raw_bracket_${System.currentTimeMillis()}_$remaining.jpg")
                        cameraController.takePhotoToFile(
                            outputFile = f,
                            onSaved = { extras += f; captureExtra(remaining - 1) },
                            onError = { enqueueCapturedFile(savedFile, st, extras.toList()) }
                        )
                    }
                    captureExtra(extraCount)
                }
            },
            onError = { err ->
                tempFile.delete()
                _state.update { it.copy(isCapturing = false, isProcessing = it.pendingCaptures > 0) }
                showToast("Falha ao capturar: ${err.localizedMessage ?: "erro"}")
            }
        )
    }

    private suspend fun processCapturedFile(tempFile: File, snapshot: CameraUiState, extraFiles: List<File> = emptyList()) {
            val ctx = getApplication<Application>()
            try {
                if (snapshot.settings.saveLocationExif &&
                    androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    val lm = ctx.getSystemService(android.location.LocationManager::class.java)
                    val loc = runCatching { lm?.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER) ?: lm?.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER) }.getOrNull()
                    if (loc != null) GpsExifWriter.write(tempFile, loc.latitude, loc.longitude)
                }
                // Save untouched original if user enabled it
                var originalUri: Uri? = null
                if (snapshot.settings.saveOriginalToo) {
                    val origName = MediaStoreHelper.generateFileName("ORIG")
                    originalUri = MediaStoreHelper.saveJpegFileToGallery(ctx, tempFile, origName)
                }

                val finalUri: Uri?
                val finalThumb: Bitmap?
                var portraitFallbackNoFace = false
                var appliedPortraitFx = 0

                if (snapshot.settings.smartPostProcess) {
                    // Decode safely (caps huge unexpected bitmaps to keep Helio G99 super fast & OOM-free)
                    val decoded = decodeSafeForProcessing(tempFile)
                    if (decoded != null) {
                        var oriented = ImageEnhancer.applyExifOrientation(decoded, tempFile.absolutePath)
                        if (oriented !== decoded) decoded.recycle()

                        // Mirror front camera selfies (spyglass look, like the stock camera app)
                        if (snapshot.lensFacing == CameraSelector.LENS_FACING_FRONT && snapshot.settings.mirrorFront) {
                            oriented = ImageEnhancer.mirrorHorizontal(oriented)
                        }

                        // Auto-Level: straighten horizon at capture using accelerometer roll
                        if (snapshot.settings.autoLevelCapture && abs(snapshot.level.rollDegrees) >= 2.2f) {
                            val roll = snapshot.level.rollDegrees.coerceIn(-30f, 30f)
                            oriented = ImageEnhancer.rotateDegrees(oriented, -roll)
                        }

                        // Sensor always captures 4:3 high-res; crop to the chosen output frame.
                        // Front 0.6x wide selfie keeps the full 4:3 sensor width (software wide).
                        val frontSoftwareWide = snapshot.lensFacing == CameraSelector.LENS_FACING_FRONT &&
                            snapshot.currentZoom < 0.88f
                        val skipAspectCrop = frontSoftwareWide &&
                            snapshot.settings.aspectRatio == CaptureAspectRatio.RATIO_16_9
                        if (!skipAspectCrop) {
                            oriented = ImageEnhancer.cropToAspectRatio(oriented, snapshot.settings.aspectRatio)
                        }

                        if (extraFiles.isNotEmpty()) {
                            val frames = mutableListOf(oriented)
                            for (ef in extraFiles) {
                                runCatching {
                                    val d = decodeSafeForProcessing(ef) ?: return@runCatching
                                    var e = ImageEnhancer.applyExifOrientation(d, ef.absolutePath)
                                    if (e !== d) d.recycle()
                                    if (snapshot.lensFacing == CameraSelector.LENS_FACING_FRONT && snapshot.settings.mirrorFront) e = ImageEnhancer.mirrorHorizontal(e)
                                    if (!skipAspectCrop) e = ImageEnhancer.cropToAspectRatio(e, snapshot.settings.aspectRatio)
                                    if (e.width == oriented.width && e.height == oriented.height) frames += e else e.recycle()
                                }
                            }
                            if (frames.size > 1) {
                                val nightMode = snapshot.settings.nightMultiFrameEnabled &&
                                    (snapshot.selectedPreset == PhotoPreset.CLEAN_NIGHT || snapshot.analysis.scene == SceneType.LOW_LIGHT)
                                val fused = MultiFrameProcessor.fuse(frames, if (nightMode) MultiFrameProcessor.Mode.NIGHT else MultiFrameProcessor.Mode.HDR_PLUS)
                                if (fused !== oriented) oriented.recycle()
                                oriented = fused
                                frames.drop(1).forEach { it.recycle() }
                            }
                        }

                        val smartTuning = snapshot.selectedPreset == PhotoPreset.AUTO_AI ||
                            snapshot.mode != CameraMode.MANUAL
                        // Analyze the actual captured frame (not the preview stream) so Auto IA
                        // reacts to the real exposure, colour cast and scene of the saved photo.
                        val captureAnalysis = if (smartTuning) {
                            runCatching { ImageEnhancer.analyzeBitmap(oriented) }.getOrNull() ?: snapshot.analysis
                        } else {
                            snapshot.analysis
                        }
                        val baseRecipe = ImageEnhancer.buildSmartRecipe(
                            preset = snapshot.selectedPreset,
                            analysis = captureAnalysis,
                            enableSmartSceneTuning = smartTuning
                        )
                        // Portrait mode: bake adjustable DSLR-like background blur (FX 0..16)
                        val recipe = if (snapshot.mode == CameraMode.PORTRAIT && snapshot.settings.portraitFx > 0) {
                            baseRecipe.copy(portraitFx = snapshot.settings.portraitFx)
                        } else {
                            baseRecipe
                        }
                        portraitFallbackNoFace = false
                        appliedPortraitFx = recipe.portraitFx
                        val captureEval = PhotoEvaluator.evaluate(oriented, captureAnalysis)
                        var enhanced = ImageEnhancer.applyRecipe(
                            source = oriented,
                            recipe = recipe,
                            faceCount = captureAnalysis.faceCount,
                            onPortraitFallback = { portraitFallbackNoFace = true }
                        )

                        // Optional Leica/Xiaomi-style signature footer
                        if (snapshot.settings.signatureStamp) {
                            enhanced = ImageEnhancer.applySignatureStamp(
                                bitmap = enhanced,
                                sourcePath = tempFile.absolutePath,
                                sceneLabel = captureAnalysis.scene.label
                            )
                        }

                        val fileName = MediaStoreHelper.generateFileName(snapshot.selectedPreset.id.uppercase())

                        finalUri = MediaStoreHelper.saveBitmapToGallery(
                            context = ctx,
                            bitmap = enhanced,
                            displayName = fileName,
                            quality = snapshot.settings.jpegQuality,
                            exifSourcePath = tempFile.absolutePath,
                            description = "camera | ${snapshot.selectedPreset.label} | ${captureAnalysis.scene.label} | score:${captureEval.score}"
                        )

                        finalThumb = Bitmap.createScaledBitmap(
                            enhanced,
                            180,
                            ((enhanced.height * 180f) / enhanced.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1),
                            true
                        )

                        // Keep an unprocessed full-res copy so Studio can show an honest
                        // "Antes" and re-render edits from the real original.
                        runCatching {
                            val rawKeep = File(ctx.cacheDir, "last_capture_original.jpg")
                            FileOutputStream(rawKeep).use { out ->
                                oriented.compress(Bitmap.CompressFormat.JPEG, 100, out)
                            }
                            lastOriginalPath = rawKeep.absolutePath
                            lastOriginalForUri = finalUri
                            lastCaptureRecipe = recipe
                            lastCapturePreset = snapshot.selectedPreset
                        }

                        if (snapshot.settings.autoOpenStudio && finalUri != null &&
                            _state.value.pendingCaptures <= 1
                        ) {
                            val eval = captureEval
                            val variations = ImageEnhancer.buildAutoVariations(captureAnalysis, recipe.portraitFx)
                            val variationThumbs = buildVariationThumbs(oriented, variations, captureAnalysis.faceCount)
                            _state.update {
                                it.copy(
                                    screen = AppScreen.STUDIO,
                                    studioOriginalBitmap = downscaleForStudio(oriented),
                                    studioEditedBitmap = downscaleForStudio(enhanced),
                                    studioRecipe = recipe,
                                    studioPreset = snapshot.selectedPreset,
                                    studioEvaluation = eval,
                                    studioVariations = variations,
                                    studioVariationThumbs = variationThumbs,
                                    studioSourceUri = finalUri,
                                    studioOriginalPath = lastOriginalPath,
                                    studioAutoSaveUri = finalUri,
                                    studioSavedFeedback = "Foto salva em Pictures/camera",
                                    studioSceneLabel = captureAnalysis.scene.label,
                                    studioScore = eval.score,
                                    studioFaceCount = captureAnalysis.faceCount
                                )
                            }
                        }
                        oriented.recycle()
                        enhanced.recycle()
                    } else {
                        finalUri = MediaStoreHelper.saveJpegFileToGallery(ctx, tempFile, MediaStoreHelper.generateFileName())
                        finalThumb = null
                        lastOriginalPath = null
                        lastOriginalForUri = null
                        lastCaptureRecipe = EnhancementRecipe()
                        lastCapturePreset = null
                    }
                } else {
                    finalUri = originalUri ?: MediaStoreHelper.saveJpegFileToGallery(
                        ctx, tempFile, MediaStoreHelper.generateFileName()
                    )
                    finalThumb = finalUri?.let { MediaStoreHelper.loadSampledBitmap(ctx, it, 180) }
                    lastOriginalPath = null
                    lastOriginalForUri = null
                    lastCaptureRecipe = EnhancementRecipe()
                    lastCapturePreset = null
                }

                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            lastThumbUri = finalUri ?: it.lastThumbUri,
                            lastThumbBitmap = finalThumb ?: it.lastThumbBitmap,
                            lastThumbIsVideo = false
                        )
                    }
                    if (!snapshot.settings.autoOpenStudio && _state.value.pendingCaptures <= 1) {
                        if (snapshot.mode == CameraMode.PORTRAIT && appliedPortraitFx > 0 && portraitFallbackNoFace) {
                            showToast("Retrato salvo, mas sem rosto detectado — fundo não desfocado")
                        } else {
                            val extra = if (snapshot.settings.smartPostProcess) " • ${snapshot.selectedPreset.label}" else ""
                            showToast("Salva em Pictures/camera$extra")
                        }
                    }
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    showToast("Erro no processamento: ${t.localizedMessage ?: "tente novamente"}")
                }
            } finally {
                tempFile.delete()
                finishPendingCapture()
            }
    }

    private fun decodeSafeForProcessing(file: File, maxDimension: Int = 4200): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun downscaleForStudio(source: Bitmap, maxDim: Int = 1440): Bitmap {
        val w = source.width
        val h = source.height
        val longest = maxOf(w, h)
        if (longest <= maxDim) return source.copy(Bitmap.Config.ARGB_8888, false)
        val scale = maxDim.toFloat() / longest
        return Bitmap.createScaledBitmap(
            source,
            (w * scale).roundToInt().coerceAtLeast(1),
            (h * scale).roundToInt().coerceAtLeast(1),
            true
        )
    }

    // === NAVIGATION ===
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

    fun openStudioForLastPhoto() {
        if (_state.value.isRecording) {
            showToast("Pare a gravação para abrir o Estúdio")
            return
        }
        val st = _state.value
        val uri = st.lastThumbUri
        if (uri == null) {
            showToast("Tire uma foto primeiro ou importe da galeria")
            return
        }
        if (st.lastThumbIsVideo) {
            val ctx = getApplication<Application>()
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "video/mp4")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(intent)
            }.onFailure { showToast("Não foi possível abrir o vídeo") }
            return
        }
        val rawPath = lastOriginalPath
        if (rawPath != null && lastOriginalForUri == uri && File(rawPath).exists()) {
            openStudioFromRaw(rawPath, uri, lastCaptureRecipe ?: EnhancementRecipe(), lastCapturePreset)
        } else {
            openStudioForUri(uri)
        }
    }

    /**
     * Opens the Studio with the real unprocessed capture as "Antes" and the saved enhanced
     * photo (re-rendered from the original with [recipeUsed]) as "Depois".
     */
    private fun buildVariationThumbs(source: Bitmap, variations: List<StudioVariation>, faceCount: Int = 0): Map<String, Bitmap> {
        if (variations.isEmpty()) return emptyMap()
        val maxDim = maxOf(source.width, source.height).coerceAtLeast(1)
        val scale = 256f / maxDim
        val small = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                source,
                (source.width * scale).roundToInt().coerceAtLeast(1),
                (source.height * scale).roundToInt().coerceAtLeast(1),
                true
            )
        } else {
            source
        }
        val out = HashMap<String, Bitmap>(variations.size)
        for (v in variations) {
            runCatching { out[v.id] = ImageEnhancer.applyRecipe(small, v.recipe, faceCount = faceCount) }
        }
        if (small !== source) small.recycle()
        return out
    }

    fun applyStudioVariation(variation: StudioVariation) {
        _state.update {
            it.copy(
                studioRecipe = variation.recipe,
                studioPreset = PhotoPreset.AUTO_AI,
                studioSavedFeedback = null
            )
        }
        renderStudioPreview(variation.recipe)
        showToast("Versão aplicada: ${variation.label}")
        hapticTick()
    }

    private fun openStudioFromRaw(rawPath: String, processedUri: Uri, recipeUsed: EnhancementRecipe, presetUsed: PhotoPreset?) {
        studioRenderJob?.cancel()
        studioAutoSaveJob?.cancel()
        clearLeveledFile()
        _state.update {
            it.copy(
                screen = AppScreen.STUDIO,
                isStudioWorking = true,
                studioSavedFeedback = null,
                studioAutoSaveUri = processedUri,
                studioOriginalPath = rawPath,
                studioVariations = emptyList(),
                studioVariationThumbs = emptyMap()
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val rawPreview = MediaStoreHelper.loadSampledBitmapFromFile(rawPath, maxDim = 1440)
            if (rawPreview == null) {
                withContext(Dispatchers.Main) { openStudioForUri(processedUri) }
                return@launch
            }
            val analysis = ImageEnhancer.analyzeBitmap(rawPreview)
            val evaluation = PhotoEvaluator.evaluate(rawPreview, analysis)
            val variations = ImageEnhancer.buildAutoVariations(analysis, recipeUsed.portraitFx)
            val faceCount = _state.value.analysis.faceCount
            val variationThumbs = buildVariationThumbs(rawPreview, variations, faceCount)
            val edited = ImageEnhancer.applyRecipe(rawPreview, recipeUsed, faceCount = faceCount)
            withContext(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        isStudioWorking = false,
                        studioOriginalBitmap = rawPreview,
                        studioEditedBitmap = edited,
                        studioRecipe = recipeUsed,
                        studioPreset = presetUsed,
                        studioEvaluation = evaluation,
                        studioVariations = variations,
                        studioVariationThumbs = variationThumbs,
                        studioSourceUri = processedUri,
                        studioOriginalPath = rawPath,
                        studioAutoSaveUri = processedUri,
                        studioSceneLabel = analysis.scene.label,
                        studioScore = evaluation.score,
                        studioFaceCount = faceCount
                    )
                }
            }
        }
    }

    fun openStudioForUri(uri: Uri) {
        studioRenderJob?.cancel()
        studioAutoSaveJob?.cancel()
        clearLeveledFile()
        _state.update {
            it.copy(
                screen = AppScreen.STUDIO,
                isStudioWorking = true,
                studioSavedFeedback = null,
                studioAutoSaveUri = null,
                studioOriginalPath = null,
                studioVariations = emptyList(),
                studioVariationThumbs = emptyMap()
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = MediaStoreHelper.loadSampledBitmap(getApplication(), uri, maxDim = 1440)
            if (loaded == null) {
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(isStudioWorking = false, screen = AppScreen.CAMERA) }
                    showToast("Não foi possível abrir esta foto")
                }
                return@launch
            }
            val analysis = ImageEnhancer.analyzeBitmap(loaded)
            val evaluation = PhotoEvaluator.evaluate(loaded, analysis)
            val variations = ImageEnhancer.buildAutoVariations(analysis)
            val variationThumbs = buildVariationThumbs(loaded, variations)
            val initialRecipe = EnhancementRecipe()
            withContext(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        isStudioWorking = false,
                        studioOriginalBitmap = loaded,
                        studioEditedBitmap = loaded.copy(Bitmap.Config.ARGB_8888, false),
                        studioRecipe = initialRecipe,
                        studioPreset = null,
                        studioEvaluation = evaluation,
                        studioVariations = variations,
                        studioVariationThumbs = variationThumbs,
                        studioSourceUri = uri,
                        studioAutoSaveUri = null,
                        studioOriginalPath = null,
                        studioSceneLabel = analysis.scene.label,
                        studioScore = evaluation.score,
                        studioFaceCount = 0
                    )
                }
            }
        }
    }

    fun applyStudioAutoEnhance() {
        val cur = _state.value
        val eval = cur.studioEvaluation ?: return
        val suggested = eval.suggestedRecipe.copy(portraitFx = cur.studioRecipe.portraitFx)
        if (cur.studioPreset == PhotoPreset.AUTO_AI) {
            _state.update {
                it.copy(
                    studioRecipe = EnhancementRecipe(),
                    studioPreset = null,
                    studioSavedFeedback = "Auto IA desligado — mostrando a foto original"
                )
            }
            renderStudioPreview(EnhancementRecipe())
            showToast("Auto IA desligado")
            hapticTick()
            return
        }
        _state.update {
            it.copy(
                studioRecipe = suggested,
                studioPreset = PhotoPreset.AUTO_AI,
                studioSavedFeedback = null
            )
        }
        renderStudioPreview(suggested)
        hapticTick()
    }

    fun applyStudioPreset(preset: PhotoPreset) {
        val cur = _state.value
        val base = if (preset == PhotoPreset.AUTO_AI) {
            cur.studioEvaluation?.suggestedRecipe ?: preset.baseRecipe
        } else {
            preset.baseRecipe
        }
        val recipe = base.copy(portraitFx = cur.studioRecipe.portraitFx)
        _state.update { it.copy(studioRecipe = recipe, studioPreset = preset, studioSavedFeedback = null) }
        studioHistory.push(recipe)
        syncHistoryFlags()
        renderStudioPreview(recipe)
        hapticTick()
    }

    private fun syncHistoryFlags() {
        _state.update {
            it.copy(
                studioCanUndo = studioHistory.canUndo,
                studioCanRedo = studioHistory.canRedo,
                studioClipboardAvailable = recipeClipboard != null
            )
        }
    }

    private fun commitStudioRecipe(recipe: EnhancementRecipe, pushHistory: Boolean = true) {
        if (pushHistory) studioHistory.push(recipe)
        _state.update { it.copy(studioRecipe = recipe, studioPreset = null, studioSavedFeedback = null) }
        syncHistoryFlags()
    }

    fun updateStudioRecipe(recipe: EnhancementRecipe) {
        commitStudioRecipe(recipe)
        renderStudioPreview(recipe)
    }

    fun undoStudioRecipe() {
        val prev = studioHistory.undo() ?: return
        _state.update { it.copy(studioRecipe = prev, studioPreset = null, studioSavedFeedback = null) }
        syncHistoryFlags()
        renderStudioPreview(prev)
    }

    fun redoStudioRecipe() {
        val next = studioHistory.redo() ?: return
        _state.update { it.copy(studioRecipe = next, studioPreset = null, studioSavedFeedback = null) }
        syncHistoryFlags()
        renderStudioPreview(next)
    }

    fun copyStudioRecipe() {
        recipeClipboard = _state.value.studioRecipe
        val ctx = getApplication<Application>()
        ctx.getSystemService(android.content.ClipboardManager::class.java)
            ?.setPrimaryClip(android.content.ClipData.newPlainText("Receita camera", "Receita camera (${_state.value.studioRecipe})"))
        syncHistoryFlags()
        hapticTick()
        showToast("Receita copiada")
    }

    fun pasteStudioRecipe() {
        val r = recipeClipboard ?: run { showToast("Copie uma receita primeiro"); return }
        commitStudioRecipe(r)
        renderStudioPreview(r)
        hapticTick()
        showToast("Receita colada")
    }

    fun rotateStudioOriginalClockwise() {
        val cur = _state.value
        val orig = cur.studioOriginalBitmap ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val rotated = runCatching { GeometryEditor.apply(orig, GeometrySpec(quarterTurns = 1)) }.getOrNull() ?: return@launch
            withContext(Dispatchers.Main) {
                _state.update { it.copy(studioOriginalBitmap = rotated, studioEditedBitmap = rotated.copy(Bitmap.Config.ARGB_8888, false)) }
                renderStudioPreview(cur.studioRecipe)
                hapticTick()
            }
        }
    }

    fun loadStudioLut(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val text = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            val parsed = text?.let { runCatching { CubeLutParser.parse(it) }.getOrNull() }
            withContext(Dispatchers.Main) {
                if (parsed == null) { showToast("LUT .cube inválido"); return@withContext }
                studioLut = parsed
                _state.update { it.copy(studioLutName = parsed.title.take(18)) }
                renderStudioPreview(_state.value.studioRecipe)
                showToast("LUT ${parsed.title} aplicada")
            }
        }
    }

    fun clearStudioLut() {
        studioLut = null
        _state.update { it.copy(studioLutName = null) }
        renderStudioPreview(_state.value.studioRecipe)
    }

    fun setStudioKeystone(value: Float) {
        val v = value.coerceIn(-0.4f, 0.4f)
        _state.update { it.copy(studioKeystone = v) }
        renderStudioPreview(_state.value.studioRecipe)
    }

    fun setStudioCropRatio(ratio: Float?) {
        _state.update { it.copy(studioCropRatio = ratio) }
        renderStudioPreview(_state.value.studioRecipe)
    }

    fun toggleStudioMirror() {
        _state.update { it.copy(studioMirror = !it.studioMirror) }
        renderStudioPreview(_state.value.studioRecipe)
    }

    fun exportStudioSocial(ratio: Float) {
        val cur = _state.value
        val src = cur.studioEditedBitmap ?: return
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val cropped = runCatching { GeometryEditor.apply(src, GeometrySpec(cropRatio = ratio)) }.getOrNull() ?: return@launch
            val uri = MediaStoreHelper.saveBitmapToGallery(ctx, cropped, MediaStoreHelper.generateFileName("SOCIAL_${ratio}"), cur.settings.jpegQuality)
            cropped.recycle()
            withContext(Dispatchers.Main) {
                if (uri != null) showToast("Exportado em ${"%.2f".format(ratio)}:1 ✓") else showToast("Falha ao exportar")
            }
        }
    }

    fun shareStudioCollage() {
        val cur = _state.value
        val before = cur.studioOriginalBitmap ?: return
        val after = cur.studioEditedBitmap ?: return
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val collage = runCatching { CollageExporter.beforeAfter(before, after) }.getOrNull() ?: return@launch
            val uri = MediaStoreHelper.createShareUri(ctx, collage)
            withContext(Dispatchers.Main) {
                if (uri != null) {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "image/jpeg"; putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { ctx.startActivity(Intent.createChooser(send, "Compartilhar antes e depois").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                } else showToast("Não foi possível gerar a colagem")
            }
        }
    }

    fun resetStudioRecipe() {
        val orig = _state.value.studioOriginalBitmap ?: return
        _state.update {
            it.copy(
                studioRecipe = EnhancementRecipe(),
                studioPreset = null,
                studioEditedBitmap = orig.copy(Bitmap.Config.ARGB_8888, false),
                studioSavedFeedback = null
            )
        }
        studioHistory.reset()
        syncHistoryFlags()
        scheduleStudioAutoSave()
    }

    // === QUICK COMMANDS (100% offline, Editaí-style) ===
    fun applyStudioQuickCommand(command: String) {
        val cur = _state.value
        val r = cur.studioRecipe
        val next: EnhancementRecipe = when (command) {
            "Salvar céu" -> r.copy(highlights = (r.highlights - 0.20f).coerceIn(-0.5f, 0.5f), clarity = (r.clarity + 0.12f).coerceIn(-0.5f, 0.5f), temperature = (r.temperature - 0.05f).coerceIn(-0.45f, 0.45f))
            "Pele mais natural" -> r.copy(saturation = (r.saturation - 0.08f).coerceIn(-1f, 0.45f), vibrance = (r.vibrance - 0.12f).coerceIn(-0.4f, 0.45f), clarity = (r.clarity - 0.10f).coerceIn(-0.5f, 0.5f), hueTarget = -0.86f, hueSat = -0.10f)
            "Mais cara de cinema" -> r.copy(contrast = (r.contrast + 0.12f).coerceIn(-0.45f, 0.45f), grain = (r.grain + 0.14f).coerceIn(0f, 0.45f), vignette = (r.vignette + 0.12f).coerceIn(0f, 0.55f), temperature = (r.temperature + 0.06f).coerceIn(-0.45f, 0.45f), hueTarget = -0.84f, hueLum = (r.hueLum - 0.08f).coerceIn(-0.5f, 0.5f))
            "Comida apetitosa" -> r.copy(exposureEv = (r.exposureEv + 0.08f).coerceIn(-1f, 1f), vibrance = (r.vibrance + 0.14f).coerceIn(-0.4f, 0.45f), temperature = (r.temperature + 0.12f).coerceIn(-0.45f, 0.45f), clarity = (r.clarity + 0.10f).coerceIn(-0.5f, 0.5f), hueTarget = -0.84f, hueSat = 0.10f)
            "Corrigir foto amarelada" -> r.copy(temperature = (r.temperature - 0.22f).coerceIn(-0.45f, 0.45f), tint = (r.tint + 0.04f).coerceIn(-0.45f, 0.45f))
            "Céu mais azul" -> r.copy(hueTarget = 0.20f, hueSat = (r.hueSat + 0.18f).coerceIn(-0.5f, 0.5f), temperature = (r.temperature - 0.04f).coerceIn(-0.45f, 0.45f))
            "Verde mais vivo" -> r.copy(hueTarget = -0.38f, hueSat = (r.hueSat + 0.20f).coerceIn(-0.5f, 0.5f), vibrance = (r.vibrance + 0.08f).coerceIn(-0.4f, 0.45f))
            else -> r
        }
        commitStudioRecipe(next)
        renderStudioPreview(next)
        hapticTick()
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

    private val favoriteRecipesFlow = MutableStateFlow<List<Pair<String, EnhancementRecipe>>>(emptyList())
    val favoriteRecipes: StateFlow<List<Pair<String, EnhancementRecipe>>> = favoriteRecipesFlow.asStateFlow()

    private fun loadFavoriteRecipes() {
        viewModelScope.launch {
            favoriteRecipesFlow.value = settingsStore.loadFavoriteRecipes()
        }
    }

    fun refreshFavoriteRecipes() = loadFavoriteRecipes()

    // === AUTO-LEVEL (straighten horizon) ===
    fun autoLevelStudioPhoto() {
        val orig = _state.value.studioOriginalBitmap ?: return
        _state.update { it.copy(isStudioWorking = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val st = _state.value
            val angle = estimateTiltAngle(orig)
            val rotate = abs(angle) > 0.5f
            val straightened = if (rotate) ImageEnhancer.rotateDegrees(orig, -angle) else orig.copy(Bitmap.Config.ARGB_8888, false)
            var newPath = st.studioOriginalPath
            if (rotate) {
                // Rotate the full-res working copy too so auto-save/export match the preview
                val full = when {
                    st.studioOriginalPath != null -> MediaStoreHelper.loadSampledBitmapFromFile(st.studioOriginalPath, 4096)
                    st.studioSourceUri != null -> MediaStoreHelper.loadSampledBitmap(ctx, st.studioSourceUri, 4096)
                    else -> null
                }
                if (full != null) {
                    val rotatedFull = ImageEnhancer.rotateDegrees(full, -angle)
                    if (full !== st.studioOriginalBitmap) full.recycle()
                    runCatching {
                        val leveled = File(ctx.cacheDir, "studio_leveled_${System.currentTimeMillis()}.jpg")
                        FileOutputStream(leveled).use { out ->
                            rotatedFull.compress(Bitmap.CompressFormat.JPEG, 100, out)
                        }
                        studioLeveledPath?.let { old -> if (old != leveled.absolutePath) File(old).delete() }
                        studioLeveledPath = leveled.absolutePath
                        newPath = leveled.absolutePath
                    }
                    rotatedFull.recycle()
                }
            }
            val currentEdited = _state.value.studioEditedBitmap
            val edited = ImageEnhancer.applyRecipe(straightened, _state.value.studioRecipe)
            withContext(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        isStudioWorking = false,
                        studioOriginalBitmap = straightened,
                        studioEditedBitmap = edited,
                        studioOriginalPath = newPath,
                        studioSavedFeedback = if (rotate)
                            "Endireitado em %.1f°".format(angle) else "Horizonte já estava reto"
                    )
                }
            }
            if (currentEdited !== orig && currentEdited != null) currentEdited.recycle()
            if (rotate) scheduleStudioAutoSave()
        }
    }

    private fun clearLeveledFile() {
        studioLeveledPath?.let { old -> runCatching { File(old).delete() } }
        studioLeveledPath = null
    }

    private fun estimateTiltAngle(bitmap: Bitmap): Float {
        // Lightweight horizon estimation via weighted edge direction on a downscaled buffer.
        val scale = minOf(1f, 220f / maxOf(bitmap.width, bitmap.height))
        val w = (bitmap.width * scale).toInt().coerceAtLeast(32)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(32)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val step = 3
        val grads = mutableListOf<Pair<Float, Float>>()
        for (y in step until h - step step step) {
            for (x in step until w - step step step) {
                val gx = (lumaAt(small, x + step, y) - lumaAt(small, x - step, y)).toDouble()
                val gy = (lumaAt(small, x, y + step) - lumaAt(small, x, y - step)).toDouble()
                val mag = kotlin.math.sqrt(gx * gx + gy * gy)
                if (mag > 18.0) {
                    grads.add(mag.toFloat() to kotlin.math.atan2(gy, gx).toFloat())
                }
            }
        }
        small.recycle()
        if (grads.size < 40) return 0f
        // Average of gradient directions closest to horizontal (reject vertical edges)
        val horizontal = grads.filter { abs(kotlin.math.sin(it.second.toDouble())) > 0.82 }.take(600)
        if (horizontal.size < 10) return 0f
        val meanAngle = horizontal.map { it.second.toDouble() }.average()
        val meanRoll = java.lang.Math.toDegrees(meanAngle).toFloat()
        return (meanRoll % 180f).let { if (it > 90f) it - 180f else if (it < -90f) it + 180f else it }
    }

    private fun lumaAt(b: Bitmap, x: Int, y: Int): Float {
        if (x < 0 || y < 0 || x >= b.width || y >= b.height) return 128f
        val c = b.getPixel(x, y)
        return 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
    }

    private fun renderStudioPreview(recipe: EnhancementRecipe) {
        studioRenderJob?.cancel()
        val orig = _state.value.studioOriginalBitmap ?: return
        studioRenderJob = viewModelScope.launch(Dispatchers.IO) {
            delay(35L) // small debounce for buttery smooth sliders on Helio G99
            val snap = _state.value
            var src = orig
            if (snap.studioMirror || abs(snap.studioKeystone) > 0.001f || snap.studioCropRatio != null) {
                src = runCatching { GeometryEditor.apply(orig, GeometrySpec(quarterTurns = 0, flipHorizontal = snap.studioMirror, verticalKeystone = snap.studioKeystone, cropRatio = snap.studioCropRatio)) }.getOrDefault(orig)
            }
            var rendered = ImageEnhancer.applyRecipe(
                source = src,
                recipe = recipe,
                faceCount = snap.studioFaceCount,
                onPortraitFallback = {
                    val now = System.currentTimeMillis()
                    if (now - lastPortraitWarnMs > 8000L) {
                        lastPortraitWarnMs = now
                        showToast("Sem rosto detectado — desfoque de retrato não aplicado")
                    }
                }
            )
            studioLut?.let { lut ->
                val withLut = runCatching { CubeLutProcessor.apply(rendered, lut) }.getOrNull()
                if (withLut != null) { if (withLut !== rendered) rendered.recycle(); rendered = withLut }
            }
            val hist = runCatching { StudioInspector.histogram(rendered) }.getOrNull()
            withContext(Dispatchers.Main) {
                _state.update { it.copy(studioEditedBitmap = rendered, studioHistogram = hist, studioExif = if (it.studioExif.isEmpty()) StudioInspector.exifSummary(it.studioOriginalPath) else it.studioExif) }
                scheduleStudioAutoSave()
            }
        }
    }

    /**
     * Debounced auto-save: after the user stops adjusting, the edited photo is written
     * automatically to the gallery (overwriting the capture's own file when available,
     * or updating the single auto-saved "IA" file on later edits).
     */
    private fun scheduleStudioAutoSave() {
        studioAutoSaveJob?.cancel()
        studioAutoSaveJob = viewModelScope.launch {
            delay(2500L)
            performStudioAutoSave()
        }
    }

    private suspend fun performStudioAutoSave() {
        val cur = _state.value
        val recipe = cur.studioRecipe
        val targetUri = cur.studioAutoSaveUri
        if (recipe == EnhancementRecipe() && targetUri == null) return
        val ctx = getApplication<Application>()
        val metaScene = cur.studioSceneLabel.ifBlank { "Cena" }
        val metaStyle = cur.studioPreset?.label ?: "Personalizado"
        val metaScore = cur.studioEvaluation?.score ?: cur.studioScore
        val metaDescription = "camera | $metaStyle | $metaScene | score:$metaScore"
        val originalPath = cur.studioOriginalPath

        val result = withContext(Dispatchers.IO) {
            studioSaveMutex.withLock {
                runCatching {
                    val fullSource = when {
                        originalPath != null -> MediaStoreHelper.loadSampledBitmapFromFile(originalPath, maxDim = 4096)
                        cur.studioSourceUri != null -> MediaStoreHelper.loadSampledBitmap(ctx, cur.studioSourceUri, maxDim = 4096)
                        else -> cur.studioOriginalBitmap
                    } ?: return@runCatching null
                    val geomSource = GeometryEditor.apply(fullSource, GeometrySpec(flipHorizontal = cur.studioMirror, verticalKeystone = cur.studioKeystone, cropRatio = cur.studioCropRatio))
                    val re = ImageEnhancer.applyRecipe(
                        geomSource,
                        recipe,
                        faceCount = cur.studioFaceCount
                    )
                    val processed = studioLut?.let { l -> runCatching { CubeLutProcessor.apply(re, l) }.getOrDefault(re) } ?: re
                    val savedUri: Uri? = if (targetUri != null) {
                        if (MediaStoreHelper.overwriteJpegInGallery(
                                context = ctx,
                                uri = targetUri,
                                bitmap = processed,
                                quality = cur.settings.jpegQuality,
                                exifSourcePath = originalPath,
                                description = metaDescription
                            )
                        ) targetUri else null
                    } else {
                        MediaStoreHelper.saveBitmapToGallery(
                            context = ctx,
                            bitmap = processed,
                            displayName = MediaStoreHelper.generateFileName("IA"),
                            quality = cur.settings.jpegQuality,
                            exifSourcePath = originalPath,
                            exifSourceUri = cur.studioSourceUri,
                            description = metaDescription
                        )
                    }
                    val thumb = if (savedUri != null) {
                        Bitmap.createScaledBitmap(
                            processed,
                            180,
                            ((processed.height * 180f) / processed.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1),
                            true
                        )
                    } else null
                    if (fullSource !== cur.studioOriginalBitmap) fullSource.recycle()
                    processed.recycle()
                    savedUri to thumb
                }.getOrNull()
            }
        }
        val savedUri = result?.first ?: return
        if (lastOriginalForUri == savedUri) {
            lastCaptureRecipe = _state.value.studioRecipe
        }
        _state.update {
            it.copy(
                studioAutoSaveUri = savedUri,
                lastThumbUri = savedUri,
                lastThumbBitmap = result.second ?: it.lastThumbBitmap,
                lastThumbIsVideo = false,
                studioSavedFeedback = "Salvo automaticamente em Pictures/camera ✓"
            )
        }
    }

    fun saveStudioPhoto() {
        studioAutoSaveJob?.cancel()
        val cur = _state.value
        val uri = cur.studioSourceUri
        val rawPath = cur.studioOriginalPath
        val recipe = cur.studioRecipe
        val ctx = getApplication<Application>()
        val metaScene = cur.studioSceneLabel.ifBlank { "Cena" }
        val metaStyle = cur.studioPreset?.label ?: "Personalizado"
        val metaScore = cur.studioEvaluation?.score ?: cur.studioScore
        val metaDescription = "camera | $metaStyle | $metaScene | score:$metaScore"
        _state.update { it.copy(isStudioWorking = true) }

        viewModelScope.launch(Dispatchers.IO) {
            val outcome = studioSaveMutex.withLock {
                runCatching {
                    val fullRes = when {
                        rawPath != null -> MediaStoreHelper.loadSampledBitmapFromFile(rawPath, maxDim = 4096)
                        uri != null -> MediaStoreHelper.loadSampledBitmap(ctx, uri, maxDim = 4096)
                        else -> _state.value.studioOriginalBitmap
                    } ?: return@runCatching null
                    val processed = ImageEnhancer.applyRecipe(
                        fullRes,
                        recipe,
                        faceCount = cur.studioFaceCount
                    )
                    val name = MediaStoreHelper.generateFileName("EDIT")
                    val savedUri = MediaStoreHelper.saveBitmapToGallery(
                        context = ctx,
                        bitmap = processed,
                        displayName = name,
                        quality = cur.settings.jpegQuality,
                        exifSourcePath = rawPath,
                        exifSourceUri = uri,
                        description = metaDescription
                    )
                    val thumb = Bitmap.createScaledBitmap(
                        processed,
                        180,
                        ((processed.height * 180f) / processed.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1),
                        true
                    )
                    if (fullRes !== _state.value.studioOriginalBitmap) fullRes.recycle()
                    processed.recycle()
                    savedUri to thumb
                }.getOrNull()
            }

            withContext(Dispatchers.Main) {
                if (outcome != null) {
                    _state.update {
                        it.copy(
                            isStudioWorking = false,
                            lastThumbUri = outcome.first ?: it.lastThumbUri,
                            lastThumbBitmap = outcome.second,
                            lastThumbIsVideo = false,
                            studioSavedFeedback = if (outcome.first != null) "Cópia salva em Pictures/camera ✓" else "Falha ao salvar"
                        )
                    }
                } else {
                    _state.update { it.copy(isStudioWorking = false, studioSavedFeedback = "Falha ao exportar") }
                }
                hapticClick()
            }
        }
    }

    fun shareStudioPhoto() {
        val bmp = _state.value.studioEditedBitmap ?: return
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val shareUri = MediaStoreHelper.createShareUri(ctx, bmp) ?: return@launch
            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val chooser = Intent.createChooser(intent, "Compartilhar foto").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(chooser)
            }
        }
    }

    fun consumeToast() {
        _state.update { it.copy(toastMessage = null) }
    }

    private fun showToast(msg: String) {
        _state.update { it.copy(toastMessage = msg) }
    }

    private fun hapticTick() {
        if (!_state.value.settings.hapticFeedback) return
        vibrate(14L, 90)
    }

    private fun hapticClick() {
        if (!_state.value.settings.hapticFeedback) return
        vibrate(28L, 180)
    }

    private fun vibrate(durationMs: Long, amplitude: Int) {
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
