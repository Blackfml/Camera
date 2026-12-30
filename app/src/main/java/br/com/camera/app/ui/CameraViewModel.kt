package br.com.camera.app.ui

import android.Manifest
import android.app.Application
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.graphics.Color
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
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
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import br.com.camera.app.processing.ThermalGuard
import br.com.camera.app.processing.ThermalGuardHysteresis
import br.com.camera.app.processing.TimelapseEncoder
import br.com.camera.app.processing.HevcTranscoder
import br.com.camera.app.model.TimelapseInterval
import br.com.camera.app.camera.CameraController
import br.com.camera.app.camera.LevelSensor
import br.com.camera.app.camera.LevelState
import br.com.camera.app.camera.SmartCoach
import br.com.camera.app.data.PresetRepository
import br.com.camera.app.data.SettingsStore
import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.LongExposureMode
import br.com.camera.app.model.CameraSettings
import br.com.camera.app.model.CaptureAspectRatio
import br.com.camera.app.model.CoachingTip
import br.com.camera.app.model.DeviceDiagnostics
import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.FipStyle
import br.com.camera.app.model.FlashOption
import br.com.camera.app.model.GridOverlayType
import br.com.camera.app.model.LiveAnalysis
import br.com.camera.app.model.ManualSettings
import br.com.camera.app.model.PhotoEvaluation
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.model.ProTipItem
import br.com.camera.app.model.SavedPreset
import br.com.camera.app.model.SceneType
import br.com.camera.app.model.StudioVariation
import br.com.camera.app.model.TimerOption
import br.com.camera.app.model.TipSeverity
import br.com.camera.app.model.TrackedFace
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
import br.com.camera.app.processing.StudioHistory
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

@Immutable
data class CameraUiState(
    val screen: AppScreen = AppScreen.CAMERA,
    val isCameraReady: Boolean = false,
    val isCapturing: Boolean = false,
    val isProcessing: Boolean = false,
    val pendingCaptures: Int = 0,
    val pendingFipCaptures: Int = 0,
    val captureFlashTrigger: Int = 0,
    val mode: CameraMode = CameraMode.NORMAL,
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
    val externalMicName: String? = null,
    val torchStrengthLevel: Int = 2,
    val aeAfLocked: Boolean = false,
    val thermalWarning: String? = null,
    val isRecording: Boolean = false,
    val isRecordingPaused: Boolean = false,
    val cleanMode: Boolean = false,
    val fallbackStandardResolution: Boolean = false,
    val recordingDurationMs: Long = 0L,
    val countdownRemaining: Int = 0,
    val selectedPreset: PhotoPreset = PhotoPreset.AUTO_AI,
    val manual: ManualSettings = ManualSettings(),
    val faces: List<TrackedFace> = emptyList(),
    val manualEvOverride: Boolean = false,
    val showProSliders: Boolean = false,
    val showPresetStrip: Boolean = false,
    val showCoachExpanded: Boolean = false,
    val coachHudDismissed: Boolean = false,
    val showSettingsSheet: Boolean = false,
    val isoRange: IntRange = 100..3200,
    val shutterRangeNs: LongRange = 1_000_000L..250_000_000L,
    val supportsManualSensor: Boolean = false,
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
    val isStudioWorking: Boolean = false,
    val studioSavedFeedback: String? = null,
    val studioSceneLabel: String = "Cena",
    val studioResolution: String = "-",
    val studioScore: Int = 0,
    val studioBeforeScore: Int = 0,
    val studioLiveScore: Int = 0,
    val studioAutoBaseRecipe: EnhancementRecipe? = null,
    val studioAutoIntensity: Float = 1f,
    val studioWbPicking: Boolean = false,
    val studioFaceCount: Int = 0,
    val studioCanUndo: Boolean = false,
    val studioCanRedo: Boolean = false,
    val studioClipboardAvailable: Boolean = false,
    val studioLookId: String? = null,
    val studioLookBaseRecipe: EnhancementRecipe? = null,
    val studioLookIntensity: Float = 1f,
    val studioLookThumbs: Map<String, Bitmap> = emptyMap(),
    val studioLutName: String? = null,
    val studioLutIntensity: Float = 1f,
    val studioSavedPresetId: String? = null,
    val presetLibrary: List<SavedPreset> = emptyList(),
    val presetThumbs: Map<String, Bitmap> = emptyMap(),
    val studioCropRatio: Float? = null,
    val studioKeystone: Float = 0f,
    val studioMirror: Boolean = false,
    val studioQuarterTurns: Int = 0,
    val studioStraightenDegrees: Float = 0f,
    val studioHistogram: RgbHistogram? = null,
    val studioExif: List<Pair<String, String>> = emptyList(),
    val longExposureMode: LongExposureMode = LongExposureMode.OFF,
    val deviceOrientationDegrees: Int = 0,
    val timelapseInterval: TimelapseInterval = TimelapseInterval.OFF,
    val isTimelapseActive: Boolean = false,
    val isTimelapseEncoding: Boolean = false,
    val isHevcEncoding: Boolean = false
)

@OptIn(ExperimentalCamera2Interop::class)
class CameraViewModel(application: Application) : AndroidViewModel(application) {

    internal val settingsStore = SettingsStore(application)
    internal val presetRepository = PresetRepository(application, settingsStore)
    internal val _state = MutableStateFlow(CameraUiState())
    val state: StateFlow<CameraUiState> = _state.asStateFlow()

    internal val cameraController = CameraController(
        context = application,
        onAnalysis = { analysis -> handleLiveAnalysis(analysis) },
        onFaces = { faces -> handleTrackedFaces(faces) }
    )

    internal val levelSensor = LevelSensor(
        application,
        isRecording = { _state.value.isRecording }
    ) { levelState ->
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
    private var smoothedAnalysis: LiveAnalysis? = null
    private var smoothedFaces: Map<Int, RectF> = emptyMap()
    private var lastFaceFocusMs = 0L
    private var lastFaceFocusId = -1
    private var lastFaceFocusX = 0f
    private var lastFaceFocusY = 0f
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
    internal data class PendingCapture(
        val file: File,
        val snapshot: CameraUiState,
        val extraFiles: List<File> = emptyList(),
        val liveAnalysis: LiveAnalysis = LiveAnalysis()
    )
    internal val captureQueue = Channel<PendingCapture>(Channel.UNLIMITED)
    internal val maxPendingCaptures = 12

    internal var studioHistoryCommitJob: Job? = null
    internal var pendingStudioHistoryRecipe: EnhancementRecipe? = null
    internal val studioHistory = StudioHistory()
    internal var recipeClipboard: EnhancementRecipe? = null
    @Volatile
    internal var studioLut: CubeLut? = null

    @Volatile
    internal var studioLutCubeText: String? = null
    internal var studioThumbJob: Job? = null
    internal var presetThumbJob: Job? = null
    internal var refreshPresetJob: Job? = null
    internal var smoothedEvStops = 0f
    internal var clapDetector: HandsFreeClapDetector? = null
    internal var voiceListener: VoiceCommandListener? = null
    internal var orientationListener: android.view.OrientationEventListener? = null
    internal var timelapseJob: Job? = null
    internal var bindRetryJob: Job? = null
    internal var bindRetryCount: Int = 0
    private var pendingRebind = false
    private var pendingUnbind = false
    internal var pendingRawRetryAfterBind = false
    internal val unsupported60Lenses = mutableSetOf<Int>()
    internal var timelapseActive = false
    @Volatile internal var timelapseFramesDir: File? = null
    internal var externalMicDevice: AudioDeviceInfo? = null
    internal var externalMicCallback: AudioDeviceCallback? = null
    @Volatile internal var externalMicIsBluetooth = false
    @Volatile internal var externalMicRouteActive = false
    internal var thermalMonitorJob: Job? = null
    internal var videoRetryJob: Job? = null
    internal var videoRetryAttempt = 0
    internal var videoStopRequested = false
    internal var pendingThermalDowngrade = false
    internal var lastThermalWarning: String? = null
    internal var thermalHysteresis = ThermalGuardHysteresis()
    internal val studioSaveMutex = Mutex()
    internal var shutterSoundPlayer: MediaActionSound? = null
    internal var lastPortraitWarnMs = 0L
    internal val videoStatusUiGate = br.com.camera.app.processing.VideoStatusUiGate()
    private var lastAppliedEvIndex: Int? = null

    init {
        // Sequential background processor: camera stays free for rapid-fire shots
        viewModelScope.launch(Dispatchers.IO) {
            for (job in captureQueue) {
                try {
                    processCapturedFile(job.file, job.snapshot, job.extraFiles, job.liveAnalysis)
                } catch (t: Throwable) {
                    runCatching {
                        withContext(Dispatchers.Main) {
                            showToast("Erro no processamento: ${t.localizedMessage ?: "tente novamente"}")
                        }
                    }
                } finally {
                    job.file.delete()
                    job.extraFiles.forEach { it.delete() }
                    finishPendingCapture(job.snapshot.mode == CameraMode.FIP)
                }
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
                updateHandsFree()
            }
        }
        viewModelScope.launch {
            var previousScreen = _state.value.screen
            state.collect { st ->
                if (st.screen != previousScreen) {
                    val leftCamera = previousScreen == AppScreen.CAMERA
                    previousScreen = st.screen
                    if (leftCamera) {
                        cancelCountdown()
                        releaseCamera()
                    }
                    updateHandsFree()
                }
                if (st.screen == AppScreen.CAMERA) {
                    if (pendingRebind && activePreviewView != null && !st.isCapturing && st.pendingCaptures == 0) {
                        pendingRebind = false
                        rebindCamera()
                    }
                } else {
                    pendingRebind = false
                    if (pendingUnbind && !st.isCapturing && st.pendingCaptures == 0) {
                        performUnbind()
                    }
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val thumb = MediaStoreHelper.loadLatestGalleryThumbnail(getApplication())
            if (thumb != null) {
                _state.update { it.copy(lastThumbUri = thumb.first, lastThumbBitmap = thumb.second) }
            }
        }
        registerAudioDeviceMonitor()
        detectExternalMic()
    }






    fun initAndBind(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        activeLifecycleOwner = lifecycleOwner
        activePreviewView = previewView

        viewModelScope.launch {
            val diag = runCatching { cameraController.initialize() }.getOrElse { DeviceDiagnostics() }
                .copy(supportsHevc = cameraController.isHevcEncoderAvailable())
            val diagWide = diag.availableLenses
                .filter { !it.isFront && it.label == "Ultra-Wide" && it.focalLengthMm > 0f }
                .minByOrNull { it.focalLengthMm }
            if (diagWide != null) cameraController.registerUltraWideLens(CameraSelector.LENS_FACING_BACK, diagWide.id)
            val diagFinal = diag.copy(wideDiagnostic = cameraController.describeUltraWideStatus())
            _state.update { it.copy(diagnostics = diagFinal) }
            rebindCamera()
        }
    }

    fun releaseCamera() {
        pendingRebind = false
        activeLifecycleOwner = null
        activePreviewView = null
        if (_state.value.isCameraReady || _state.value.faces.isNotEmpty()) {
            _state.update { it.copy(isCameraReady = false, faces = emptyList()) }
        }
        if (_state.value.isCapturing || _state.value.pendingCaptures > 0) {
            pendingUnbind = true
            return
        }
        performUnbind()
    }

    private fun performUnbind() {
        pendingUnbind = false
        bindRetryJob?.cancel()
        bindRetryJob = null
        bindRetryCount = 0
        activeLifecycleOwner = null
        activePreviewView = null
        cameraController.unbind()
        if (_state.value.isCameraReady || _state.value.faces.isNotEmpty()) {
            _state.update { it.copy(isCameraReady = false, faces = emptyList()) }
        }
    }

    fun rebindCamera() {
        val owner = activeLifecycleOwner ?: return
        val pv = activePreviewView ?: return
        val st = _state.value
        if (st.screen != AppScreen.CAMERA) return
        if (st.isCapturing || st.pendingCaptures > 0) {
            pendingRebind = true
            return
        }
        pendingRebind = false
        pendingUnbind = false
        if (st.mode == CameraMode.VIDEO) {
            smoothedAnalysis = null
            smoothedFaces = emptyMap()
            _liveAnalysis.value = LiveAnalysis()
            if (st.faces.isNotEmpty()) _state.update { it.copy(faces = emptyList()) }
        }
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
        // FPS capability belongs to the lens, not to the current mode. Settings can be
        // opened while taking photos, so always expose the real list for the active lens.
        val rawSupportedFps = cameraController.getSupportedVideoFps(st.lensFacing, effectiveVq)
        val supportedFps = if (st.lensFacing in unsupported60Lenses) {
            rawSupportedFps.filter { it < 60 }.ifEmpty { listOf(30) }
        } else {
            rawSupportedFps
        }
        val effectiveFps = if (supportedFps.contains(st.settings.videoFps)) st.settings.videoFps
            else if (supportedFps.contains(30)) 30
            else supportedFps.firstOrNull() ?: 30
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
            audioSource = if (externalMicIsBluetooth) {
                MediaRecorder.AudioSource.VOICE_COMMUNICATION
            } else {
                MediaRecorder.AudioSource.CAMCORDER
            },
            preferHevc = effectiveCodec == VideoCodec.HEVC,
            useUltraWide = useWideLens,
            rawDngEnabled = st.settings.rawDngEnabled && st.diagnostics.supportsRawDng && st.mode != CameraMode.VIDEO && st.mode != CameraMode.FIP,
            preferHighResolution = !st.fallbackStandardResolution,
            onBound = { minZ, maxZ, evMin, evMax, evStep, isoRange, shutterRange ->
                bindRetryCount = 0
                val currentSettings = _state.value.settings
                val photoMode = _state.value.mode != CameraMode.VIDEO && _state.value.mode != CameraMode.FIP
                val clearRaw = currentSettings.rawDngEnabled && photoMode &&
                    !cameraController.activeLensSupportsRaw
                val clearedSettings = if (clearRaw) currentSettings.copy(rawDngEnabled = false) else currentSettings
                _state.update { cur ->
                    val safeZoom = cur.currentZoom.coerceIn(minZ, maxZ)
                    cur.copy(
                        isCameraReady = true,
                        minZoom = minZ,
                        maxZoom = maxZ,
                        currentZoom = safeZoom,
                        usingUltraWide = useWideLens,
                        settings = if (clearRaw) clearedSettings else cur.settings,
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
                        torchStrengthLevel = cur.settings.torchStrengthLevel,
                        manual = cur.manual.copy(
                            evMinIndex = evMin,
                            evMaxIndex = evMax,
                            evStep = evStep,
                            evIndex = cur.manual.evIndex.coerceIn(evMin, evMax),
                            manualFocusMax = cameraController.manualFocusMaxDiopters
                        )
                    )
                }
                cameraController.syncPreviewRotation()
                cameraController.setZoomRatio(_state.value.currentZoom)
                lastAppliedEvIndex = null
                if (_state.value.mode != CameraMode.VIDEO) {
                    cameraController.applyManualSettings(_state.value.manual, _state.value.mode == CameraMode.MANUAL)
                }
                cameraController.setAnalysisMaskFlags(
                    _state.value.settings.showZebraStripes,
                    _state.value.settings.showFocusPeaking
                )
                cameraController.setTorchStrength(_state.value.settings.torchStrengthLevel)
                cameraController.setTargetRotation(surfaceRotationForOrientationDegrees(_state.value.deviceOrientationDegrees))
                updateHandsFree()
                if (clearRaw) {
                    viewModelScope.launch { settingsStore.update(clearedSettings) }
                    showToast("RAW/DNG indisponível nesta lente; usando JPEG")
                }
                if (pendingRawRetryAfterBind) {
                    pendingRawRetryAfterBind = false
                    viewModelScope.launch {
                        if (_state.value.screen == AppScreen.CAMERA &&
                            _state.value.isCameraReady &&
                            !_state.value.isCapturing &&
                            _state.value.pendingCaptures == 0
                        ) {
                            executeCapture()
                        }
                    }
                }
            },
            onError = { err ->
                if (cameraController.lastBindUsedRaw) {
                    val cleared = _state.value.settings.copy(rawDngEnabled = false)
                    _state.update { it.copy(settings = cleared, isCameraReady = false) }
                    viewModelScope.launch { settingsStore.update(cleared) }
                    showToast("RAW/DNG indisponível nesta câmera; usando JPEG")
                    rebindCamera()
                } else if (useWideLens) {
                    _state.update { it.copy(currentZoom = 1f, usingUltraWide = false) }
                    showToast("Ultra-wide indisponível; voltando para 1×")
                    rebindCamera()
                } else if (!st.fallbackStandardResolution && st.mode != CameraMode.VIDEO) {
                    _state.update { it.copy(fallbackStandardResolution = true, isCameraReady = false) }
                    showToast("Resolução máxima recusada pelo HAL; usando resolução padrão")
                    rebindCamera()
                } else if (st.mode == CameraMode.VIDEO && effectiveFps >= 60) {
                    unsupported60Lenses.add(st.lensFacing)
                    val fallbackSettings = _state.value.settings.copy(videoFps = 30)
                    _state.update {
                        it.copy(
                            videoFps = 30,
                            supportedVideoFps = it.supportedVideoFps.filter { fps -> fps < 60 }.ifEmpty { listOf(30) },
                            settings = fallbackSettings
                        )
                    }
                    viewModelScope.launch { settingsStore.update(fallbackSettings) }
                    showToast("60fps indisponível nesta câmera; voltando para 30fps")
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

    private fun handleTrackedFaces(faces: List<TrackedFace>) {
        val cur = _state.value
        if (cur.mode == CameraMode.VIDEO) {
            smoothedFaces = emptyMap()
            if (cur.faces.isNotEmpty()) _state.update { it.copy(faces = emptyList()) }
            return
        }
        if (!cur.settings.faceTrackingEnabled) {
            smoothedFaces = emptyMap()
            if (cur.faces.isNotEmpty()) _state.update { it.copy(faces = emptyList()) }
            return
        }
        val activeIds = faces.map { it.id }.toSet()
        val next = smoothedFaces.filterKeys { it in activeIds }.toMutableMap()
        val alpha = 0.36f
        val smoothed = faces.map { face ->
            val old = next[face.id]
            val b = face.bounds
            val nb = if (old != null) RectF(
                old.left + (b.left - old.left) * alpha,
                old.top + (b.top - old.top) * alpha,
                old.right + (b.right - old.right) * alpha,
                old.bottom + (b.bottom - old.bottom) * alpha
            ) else RectF(b)
            next[face.id] = nb
            face.copy(bounds = nb)
        }.sortedByDescending { it.bounds.width() * it.bounds.height() * 1000f + it.score }
        smoothedFaces = next
        if (smoothed != cur.faces) _state.update { it.copy(faces = smoothed) }
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun smoothedSceneAnalysis(raw: LiveAnalysis): LiveAnalysis {
        val prev = smoothedAnalysis
        val out = if (prev == null) raw else raw.copy(
            meanLuma = lerp(prev.meanLuma, raw.meanLuma, 0.24f),
            stdLuma = lerp(prev.stdLuma, raw.stdLuma, 0.24f),
            centerLuma = lerp(prev.centerLuma, raw.centerLuma, 0.28f),
            borderLuma = lerp(prev.borderLuma, raw.borderLuma, 0.24f),
            clippedHighlightsPct = lerp(prev.clippedHighlightsPct, raw.clippedHighlightsPct, 0.24f),
            crushedShadowsPct = lerp(prev.crushedShadowsPct, raw.crushedShadowsPct, 0.24f),
            avgR = lerp(prev.avgR, raw.avgR, 0.24f),
            avgG = lerp(prev.avgG, raw.avgG, 0.24f),
            avgB = lerp(prev.avgB, raw.avgB, 0.24f),
            warmthScore = lerp(prev.warmthScore, raw.warmthScore, 0.24f),
            saturationMean = lerp(prev.saturationMean, raw.saturationMean, 0.24f),
            upperBlueScore = lerp(prev.upperBlueScore, raw.upperBlueScore, 0.24f),
            sharpnessMetric = lerp(prev.sharpnessMetric, raw.sharpnessMetric, 0.24f),
            balanceX = lerp(prev.balanceX, raw.balanceX, 0.24f),
            balanceY = lerp(prev.balanceY, raw.balanceY, 0.24f)
        )
        smoothedAnalysis = out
        return out
    }

    private fun handleLiveAnalysis(rawAnalysis: LiveAnalysis) {
        if (_state.value.mode == CameraMode.VIDEO) {
            _liveAnalysis.value = rawAnalysis
            return
        }
        val analysis = smoothedSceneAnalysis(rawAnalysis)
        val previous = _liveAnalysis.value
        _liveAnalysis.value = analysis
        val cur = _state.value
        val now = System.currentTimeMillis()

        val canAdjustExposure = canAutoAdjustExposure(
            mode = cur.mode,
            isCapturing = cur.isCapturing,
            hasPendingCaptures = cur.pendingCaptures > 0,
            aeAfLocked = cur.aeAfLocked,
            focusLocked = cur.manual.focusLocked
        )
        // User EV override wins over Smart Auto EV until double-tapped/reset/mode change.
        val autoEvAllowed = canAdjustExposure && cur.mode != CameraMode.NORMAL && !cur.isRecording
        if (autoEvAllowed && cur.manualEvOverride) {
            if (now - lastAutoEvMs >= 650L) {
                lastAutoEvMs = now
                applyEvIfChanged(cur.manual.evIndex)
            }
        } else if (autoEvAllowed && cur.settings.smartAutoEv && !cur.manual.focusLocked) {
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

                applyEvIfChanged(target)
                if (target != cur.manual.evIndex) {
                    _state.update { it.copy(manual = it.manual.copy(evIndex = target)) }
                }
            }
        }

        val primaryFace = cur.faces.firstOrNull()
        if (primaryFace != null && cur.settings.faceTrackingEnabled && cur.settings.faceAutoFocus &&
            cur.mode != CameraMode.MANUAL && cur.mode != CameraMode.VIDEO &&
            !cur.aeAfLocked && !cur.manual.focusLocked && !cur.isCapturing && !cur.isRecording
        ) {
            val cx = primaryFace.bounds.centerX()
            val cy = primaryFace.bounds.centerY()
            val moved = abs(cx - lastFaceFocusX) > 0.06f || abs(cy - lastFaceFocusY) > 0.06f
            if ((primaryFace.id != lastFaceFocusId || moved) && now - lastFaceFocusMs >= 1600L) {
                lastFaceFocusMs = now
                lastFaceFocusId = primaryFace.id
                lastFaceFocusX = cx
                lastFaceFocusY = cy
                cameraController.focusOnFace(cx, cy)
            }
        }

        // Update coaching tip gently (~every 900ms) so text never flickers nervously
        val newTip = if (now - lastTipUpdateMs >= 900L || analysis.scene != previous.scene) {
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
                smartAutoEvEnabled = cur.settings.smartAutoEv && cur.mode != CameraMode.NORMAL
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
            cur.mode != CameraMode.NORMAL &&
            !cur.isRecording && !cur.isTimelapseEncoding && !cur.isHevcEncoding &&
            cur.countdownRemaining == 0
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
        val autoPreview = if (cur.mode == CameraMode.VIDEO || cur.mode == CameraMode.NORMAL ||
            cur.isCapturing || cur.isProcessing
        ) {
            cur.autoAiPreviewRecipe
        } else if (now - lastAutoPreviewMs >= 700L || analysis.scene != lastAutoPreviewScene) {
            lastAutoPreviewMs = now
            lastAutoPreviewScene = analysis.scene
            val hardwareEv = cur.manual.evIndex * cur.manual.evStep
            ImageEnhancer.buildSmartRecipe(
                preset = PhotoPreset.AUTO_AI,
                analysis = analysis,
                enableSmartSceneTuning = true,
                appliedHardwareEv = hardwareEv
            )
        } else {
            cur.autoAiPreviewRecipe
        }

        val pushAnalysis = now - lastStateAnalysisMs >= 250L || analysis.scene != previous.scene
        if (pushAnalysis) lastStateAnalysisMs = now
        if (newTip != cur.currentTip || autoPreview != cur.autoAiPreviewRecipe) {
            _state.update {
                it.copy(
                    currentTip = newTip,
                    autoAiPreviewRecipe = autoPreview
                )
            }
        }
    }



    fun setMode(mode: CameraMode) {
        val cur = _state.value
        if (cur.mode == mode) return
        if (cur.isRecording) {
            showToast("Pare a gravação antes de trocar de modo")
            return
        }
        if (cur.isCapturing) {
            showToast("Aguarde a captura terminar")
            return
        }
        if (cur.isTimelapseEncoding || cur.isHevcEncoding) {
            showToast("Aguarde o processamento terminar")
            return
        }
        countdownJob?.cancel()
        val resetManual = cur.manual.withAutoControls()
        val autoPreset = autoPresetForMode(mode, cur.selectedPreset)
        val autoZoom = when {
            mode == CameraMode.FIP -> 1f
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
                fallbackStandardResolution = false,
                countdownRemaining = 0,
                longExposureMode = LongExposureMode.OFF,
                coachHudDismissed = false,
                showCoachExpanded = false,
                faces = emptyList(),
                aeAfLocked = false,
                manualEvOverride = false,
                manual = resetManual,
                showProSliders = mode == CameraMode.MANUAL,
                showPresetStrip = if (mode == CameraMode.MANUAL || mode == CameraMode.VIDEO ||
                    mode == CameraMode.FIP || mode == CameraMode.NORMAL
                ) false else it.showPresetStrip
            )
        }
        lastAppliedEvIndex = null
        cameraController.cancelFocusLock(reapply = false)
        cameraController.applyManualSettings(resetManual, mode == CameraMode.MANUAL)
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
        val resetManual = _state.value.manual.withAutoControls()
        _state.update {
            it.copy(
                lensFacing = next,
                currentZoom = 1f,
                usingUltraWide = false,
                fallbackStandardResolution = false,
                faces = emptyList(),
                aeAfLocked = false,
                manualEvOverride = false,
                longExposureMode = LongExposureMode.OFF,
                manual = resetManual
            )
        }
        lastAppliedEvIndex = null
        cameraController.cancelFocusLock(reapply = false)
        cameraController.applyManualSettings(resetManual, _state.value.mode == CameraMode.MANUAL)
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
            val resetManual = st.manual.withAutoControls()
            _state.update {
                it.copy(
                    currentZoom = targetZoom,
                    usingUltraWide = wantWide,
                    manual = resetManual,
                    manualEvOverride = false,
                    aeAfLocked = false,
                    longExposureMode = LongExposureMode.OFF
                )
            }
            lastAppliedEvIndex = null
            cameraController.cancelFocusLock(reapply = false)
            cameraController.applyManualSettings(resetManual, st.mode == CameraMode.MANUAL)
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
        val cur = _state.value
        if (cur.mode == CameraMode.VIDEO || cur.mode == CameraMode.FIP ||
            cur.mode == CameraMode.NORMAL
        ) return
        val resetManual = cur.manual.withAutoControls()
        _state.update {
            it.copy(
                selectedPreset = preset,
                manual = resetManual,
                manualEvOverride = false,
                aeAfLocked = false,
                longExposureMode = LongExposureMode.OFF
            )
        }
        lastAppliedEvIndex = 0
        cameraController.cancelFocusLock(reapply = false)
        cameraController.applyManualSettings(resetManual, cur.mode == CameraMode.MANUAL)
        hapticTick()
    }

    fun setFipStyle(style: FipStyle) {
        val cur = _state.value
        if (cur.mode != CameraMode.FIP || cur.settings.fipStyle == style) return
        updateSettings(cur.settings.copy(fipStyle = style))
        hapticTick()
    }

    fun togglePresetStrip() {
        if (_state.value.mode == CameraMode.VIDEO || _state.value.mode == CameraMode.FIP ||
            _state.value.mode == CameraMode.NORMAL
        ) return
        _state.update { it.copy(showPresetStrip = !it.showPresetStrip, showProSliders = false) }
    }

    fun toggleProSliders() {
        if (_state.value.mode == CameraMode.VIDEO || _state.value.mode == CameraMode.FIP ||
            _state.value.mode == CameraMode.NORMAL
        ) return
        _state.update { it.copy(showProSliders = !it.showProSliders, showPresetStrip = false) }
    }

    fun collapseControlPanels() {
        val cur = _state.value
        if (cur.showPresetStrip || cur.showProSliders) {
            _state.update { it.copy(showPresetStrip = false, showProSliders = false) }
        }
    }

    fun toggleCleanMode() {
        val next = !_state.value.cleanMode
        _state.update {
            it.copy(
                cleanMode = next,
                showPresetStrip = false,
                showProSliders = false,
                showCoachExpanded = false
            )
        }
        hapticTick()
    }

    fun toggleCoachExpanded() {
        _state.update { it.copy(showCoachExpanded = !it.showCoachExpanded) }
    }

    fun dismissCoachHud() {
        _state.update { it.copy(showCoachExpanded = false, coachHudDismissed = true) }
        hapticTick()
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
        _state.update {
            it.copy(
                settings = newSettings,
                faces = if (newSettings.faceTrackingEnabled) it.faces else emptyList()
            )
        }
        if (!newSettings.faceTrackingEnabled) smoothedFaces = emptyMap()
        viewModelScope.launch { settingsStore.update(newSettings) }
        updateHandsFree()
        cameraController.setAnalysisMaskFlags(
            newSettings.showZebraStripes,
            newSettings.showFocusPeaking
        )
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
        tip.suggestedPreset?.let { selectPreset(it) }
        val cur = _state.value
        tip.suggestedEvOffset?.let { offsetStops ->
            val idx = (offsetStops / cur.manual.evStep.coerceAtLeast(0.1f)).roundToInt()
                .coerceIn(cur.manual.evMinIndex, cur.manual.evMaxIndex)
            setEvIndex(idx)
        }
        tip.suggestedGrid?.let { updateSettings(cur.settings.copy(gridOverlay = it)) }
        _state.update { it.copy(showCoachExpanded = false) }
        showToast("Ajuste aplicado")
        hapticTick()
    }

    fun applyProTipToCamera(tip: ProTipItem) {
        val cur = _state.value
        val nextMode = tip.tryMode ?: cur.mode
        val modeChanged = nextMode != cur.mode
        val nextPreset = tip.tryPreset ?: if (modeChanged) autoPresetForMode(nextMode, cur.selectedPreset) else cur.selectedPreset
        val rawZoom = tip.tryZoom ?: cur.currentZoom
        val nextZoom = if (modeChanged && nextMode == CameraMode.VIDEO && rawZoom < 0.88f) 1f else rawZoom
        val nextSettings = if (tip.tryGrid != null) cur.settings.copy(gridOverlay = tip.tryGrid) else cur.settings
        val nextManual = cur.manual.withAutoControls()
        cancelCountdown()
        _state.update {
            it.copy(
                screen = AppScreen.CAMERA,
                mode = nextMode,
                selectedPreset = nextPreset,
                currentZoom = nextZoom,
                usingUltraWide = cameraController.hasUltraWideLens(cur.lensFacing) && nextZoom < 0.88f,
                settings = nextSettings,
                manual = nextManual,
                manualEvOverride = false,
                aeAfLocked = false,
                longExposureMode = LongExposureMode.OFF,
                faces = emptyList(),
                coachHudDismissed = false,
                showCoachExpanded = false,
                showProSliders = nextMode == CameraMode.MANUAL,
                showPresetStrip = if (nextMode == CameraMode.MANUAL || nextMode == CameraMode.VIDEO ||
                    nextMode == CameraMode.FIP || nextMode == CameraMode.NORMAL
                ) false else it.showPresetStrip
            )
        }
        lastAppliedEvIndex = null
        cameraController.cancelFocusLock(reapply = false)
        cameraController.applyManualSettings(nextManual, nextMode == CameraMode.MANUAL)
        viewModelScope.launch { settingsStore.update(nextSettings) }
        rebindCamera()
        updateHandsFree()
        showToast("Configurado para: ${tip.title}")
    }

    fun tapToFocus(
        x: Float,
        y: Float,
        lock: Boolean = false
    ) {
        val pv = activePreviewView ?: return
        if (pv.width <= 0 || pv.height <= 0) return
        val localX = x.coerceIn(0f, pv.width.toFloat())
        val localY = y.coerceIn(0f, pv.height.toFloat())
        cameraController.tapToFocus(pv, localX, localY, lock)
        _state.update { it.copy(aeAfLocked = lock, manual = it.manual.copy(focusLocked = lock)) }
        hapticTick()
    }

    private fun applyEvIfChanged(index: Int) {
        if (lastAppliedEvIndex == index) return
        lastAppliedEvIndex = index
        cameraController.setExposureCompensationIndex(index)
    }

    fun unlockFocus() {
        cameraController.cancelFocusLock()
        _state.update { it.copy(aeAfLocked = false, manual = it.manual.copy(focusLocked = false)) }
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
        _state.update { it.copy(manual = updated, manualEvOverride = clamped != 0 || it.manualEvOverride) }
        applyEvIfChanged(clamped)
    }

    fun resetAutoExposure() {
        val reset = _state.value.manual.copy(evIndex = 0)
        stableEvTarget = 0
        evStableCount = 0
        _state.update { it.copy(manual = reset, manualEvOverride = false) }
        applyEvIfChanged(0)
        hapticTick()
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
        val updated = _state.value.manual.copy(wbMode = wb, kelvin = null)
        _state.update { it.copy(manual = updated) }
        cameraController.applyManualSettings(updated, _state.value.mode == CameraMode.MANUAL)
    }

    fun setKelvin(kelvin: Int?) {
        val updated = _state.value.manual.copy(kelvin = kelvin?.coerceIn(2000, 8000))
        _state.update { it.copy(manual = updated) }
        cameraController.applyManualSettings(updated, _state.value.mode == CameraMode.MANUAL)
    }

    fun setManualFocus(diopters: Float?) {
        val cur = _state.value
        val updated = cur.manual.copy(
            manualFocus = diopters?.coerceIn(0f, cur.manual.manualFocusMax.coerceAtLeast(0f))
        )
        _state.update { it.copy(manual = updated) }
        cameraController.applyManualSettings(updated, cur.mode == CameraMode.MANUAL)
    }

    fun resetManualSettings() {
        val cur = _state.value
        if (cur.isCapturing) return
        val reset = cur.manual.withAutoControls()
        _state.update {
            it.copy(
                manual = reset,
                manualEvOverride = false,
                aeAfLocked = false,
                longExposureMode = LongExposureMode.OFF
            )
        }
        lastAppliedEvIndex = 0
        cameraController.cancelFocusLock(reapply = false)
        cameraController.applyManualSettings(reset, false)
        showToast("Exposição e cores em Auto")
    }

    fun onShutterClicked() {
        val st = _state.value
        if (st.isCapturing || !st.isCameraReady) return
        if (st.isTimelapseEncoding || st.isHevcEncoding) {
            showToast("Aguarde o processamento terminar")
            return
        }

        if (st.mode == CameraMode.VIDEO) {
            if (st.isTimelapseActive) {
                stopTimelapseRecording()
            } else if (st.isRecording) {
                stopVideoRecording()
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





    // === AUTO-LEVEL (straighten horizon) ===





    fun onHostResume() {
        startSensors()
    }

    fun onHostPause() {
        stopHandsFreeListeners()
        cancelCountdown()
        videoRetryJob?.cancel()
        videoRetryJob = null
        videoRetryAttempt = 0
        videoStopRequested = false
        thermalMonitorJob?.cancel()
        thermalMonitorJob = null
        releaseExternalMicRoute()
        if (_state.value.isTimelapseActive) {
            // Finish and encode captured timelapse frames instead of leaving the job orphaned.
            stopTimelapseRecording()
        }
        if (_state.value.isRecording) {
            stopVideoRecording()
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
    }

    override fun onCleared() {
        stopHandsFreeListeners()
        unregisterAudioDeviceMonitor()
        releaseExternalMicRoute()
        thermalMonitorJob?.cancel()
        videoRetryJob?.cancel()
        timelapseActive = false
        timelapseJob?.cancel()
        timelapseFramesDir?.deleteRecursively()
        super.onCleared()
        levelSensor.stop()
        cameraController.stopRecording()
        cameraController.release()
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        runCatching { shutterSoundPlayer?.release() }
        shutterSoundPlayer = null
    }
}
