package br.com.camera.app.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import br.com.camera.app.camera.CameraController
import br.com.camera.app.camera.LevelSensor
import br.com.camera.app.camera.LevelState
import br.com.camera.app.camera.SmartCoach
import br.com.camera.app.data.SettingsStore
import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.CameraSettings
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
import br.com.camera.app.model.TimerOption
import br.com.camera.app.model.TipSeverity
import br.com.camera.app.model.WhiteBalanceMode
import br.com.camera.app.processing.ImageEnhancer
import br.com.camera.app.processing.MediaStoreHelper
import br.com.camera.app.processing.PhotoEvaluator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

enum class AppScreen {
    CAMERA,
    STUDIO,
    TIPS_LIBRARY
}

data class CameraUiState(
    val screen: AppScreen = AppScreen.CAMERA,
    val isCameraReady: Boolean = false,
    val isCapturing: Boolean = false,
    val isProcessing: Boolean = false,
    val captureFlashTrigger: Int = 0,
    val mode: CameraMode = CameraMode.AUTO_PRO,
    val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
    val currentZoom: Float = 1f,
    val minZoom: Float = 1f,
    val maxZoom: Float = 8f,
    val flash: FlashOption = FlashOption.OFF,
    val timer: TimerOption = TimerOption.OFF,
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
    val toastMessage: String? = null,
    // Studio state
    val studioOriginalBitmap: Bitmap? = null,
    val studioEditedBitmap: Bitmap? = null,
    val studioRecipe: EnhancementRecipe = EnhancementRecipe(),
    val studioPreset: PhotoPreset? = PhotoPreset.AUTO_AI,
    val studioEvaluation: PhotoEvaluation? = null,
    val studioSourceUri: Uri? = null,
    val isStudioWorking: Boolean = false,
    val studioSavedFeedback: String? = null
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
    private var activeLifecycleOwner: LifecycleOwner? = null
    private var activePreviewView: PreviewView? = null
    private var studioRenderJob: Job? = null
    private var countdownJob: Job? = null

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { saved ->
                _state.update { it.copy(settings = saved) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val thumb = MediaStoreHelper.loadLatestGalleryThumbnail(getApplication())
            if (thumb != null) {
                _state.update { it.copy(lastThumbUri = thumb.first, lastThumbBitmap = thumb.second) }
            }
        }
    }

    fun startSensors() = levelSensor.start()
    fun stopSensors() = levelSensor.stop()

    fun initAndBind(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        activeLifecycleOwner = lifecycleOwner
        activePreviewView = previewView

        viewModelScope.launch {
            val diag = runCatching { cameraController.initialize() }.getOrElse { DeviceDiagnostics() }
            _state.update { it.copy(diagnostics = diag) }
            rebindCamera()
        }
    }

    fun rebindCamera() {
        val owner = activeLifecycleOwner ?: return
        val pv = activePreviewView ?: return
        val st = _state.value

        cameraController.bindCamera(
            lifecycleOwner = owner,
            previewView = pv,
            lensFacing = st.lensFacing,
            mode = st.mode,
            aspectRatio = st.settings.aspectRatio,
            jpegQuality = st.settings.jpegQuality,
            flash = st.flash,
            onBound = { minZ, maxZ, evMin, evMax, evStep, isoRange, shutterRange ->
                _state.update { cur ->
                    val safeZoom = cur.currentZoom.coerceIn(minZ, maxZ)
                    cur.copy(
                        isCameraReady = true,
                        minZoom = minZ,
                        maxZoom = maxZ,
                        currentZoom = safeZoom,
                        supportsManualSensor = cameraController.supportsManualSensor,
                        isoRange = isoRange ?: (100..3200),
                        shutterRangeNs = shutterRange ?: (1_000_000L..250_000_000L),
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
            },
            onError = { err ->
                showToast("Erro ao iniciar câmera: ${err.localizedMessage ?: "tente novamente"}")
            }
        )
    }

    private fun handleLiveAnalysis(analysis: LiveAnalysis) {
        val cur = _state.value
        val now = System.currentTimeMillis()

        // Smart Auto EV (only when user isn't in Manual mode and smartAutoEv is active)
        if (cur.mode != CameraMode.MANUAL && cur.settings.smartAutoEv && !cur.manual.focusLocked) {
            if (now - lastAutoEvMs >= 1100L) {
                lastAutoEvMs = now
                val desiredStops = SmartCoach.computeAutoEvStops(analysis)
                val step = cur.manual.evStep.coerceAtLeast(0.1f)
                val desiredIdx = (desiredStops / step).roundToInt()
                    .coerceIn(cur.manual.evMinIndex, cur.manual.evMaxIndex)
                if (abs(desiredIdx - cur.manual.evIndex) >= 1) {
                    cameraController.setExposureCompensationIndex(desiredIdx)
                    _state.update { it.copy(manual = it.manual.copy(evIndex = desiredIdx)) }
                }
            }
        }

        // Update coaching tip gently (~every 900ms) so text never flickers nervously
        val newTip = if (now - lastTipUpdateMs >= 900L || analysis.scene != cur.analysis.scene) {
            lastTipUpdateMs = now
            SmartCoach.generateTip(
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

        _state.update { it.copy(analysis = analysis, currentTip = newTip) }
    }

    fun setMode(mode: CameraMode) {
        if (_state.value.mode == mode) return
        val autoPreset = when (mode) {
            CameraMode.AUTO_PRO -> PhotoPreset.AUTO_AI
            CameraMode.PORTRAIT -> PhotoPreset.PORTRAIT_WARM
            CameraMode.NIGHT -> PhotoPreset.CLEAN_NIGHT
            CameraMode.MANUAL -> PhotoPreset.NATURAL_PRO
        }
        val autoZoom = if (mode == CameraMode.PORTRAIT && _state.value.lensFacing == CameraSelector.LENS_FACING_BACK && _state.value.maxZoom >= 2f) {
            2f
        } else {
            _state.value.currentZoom
        }
        _state.update {
            it.copy(
                mode = mode,
                selectedPreset = autoPreset,
                currentZoom = autoZoom,
                showProSliders = mode == CameraMode.MANUAL,
                showPresetStrip = if (mode == CameraMode.MANUAL) false else it.showPresetStrip
            )
        }
        hapticTick()
        rebindCamera()
    }

    fun switchLens() {
        val next = if (_state.value.lensFacing == CameraSelector.LENS_FACING_BACK) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        _state.update { it.copy(lensFacing = next, currentZoom = 1f) }
        hapticTick()
        rebindCamera()
    }

    fun setZoom(ratio: Float) {
        val st = _state.value
        val clamped = ratio.coerceIn(st.minZoom, st.maxZoom)
        _state.update { it.copy(currentZoom = clamped) }
        cameraController.setZoomRatio(clamped)
    }

    fun cycleFlash() {
        val next = when (_state.value.flash) {
            FlashOption.OFF -> FlashOption.AUTO
            FlashOption.AUTO -> FlashOption.ON
            FlashOption.ON -> FlashOption.OFF
        }
        _state.update { it.copy(flash = next) }
        cameraController.setFlashMode(next)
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
        _state.update { it.copy(selectedPreset = preset) }
        hapticTick()
    }

    fun togglePresetStrip() {
        _state.update { it.copy(showPresetStrip = !it.showPresetStrip, showProSliders = false) }
    }

    fun toggleProSliders() {
        _state.update { it.copy(showProSliders = !it.showProSliders, showPresetStrip = false) }
    }

    fun toggleCoachExpanded() {
        _state.update { it.copy(showCoachExpanded = !it.showCoachExpanded) }
    }

    fun setSettingsSheetVisible(visible: Boolean) {
        _state.update { it.copy(showSettingsSheet = visible) }
    }

    fun updateSettings(newSettings: CameraSettings, needsRebind: Boolean = false) {
        _state.update { it.copy(settings = newSettings) }
        viewModelScope.launch { settingsStore.update(newSettings) }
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
        if (st.isCapturing || st.isProcessing || !st.isCameraReady) return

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

        cameraController.takePhotoToFile(
            outputFile = tempFile,
            onSaved = { savedFile ->
                _state.update { it.copy(isCapturing = false, isProcessing = true) }
                processCapturedFile(savedFile, st)
            },
            onError = { err ->
                tempFile.delete()
                _state.update { it.copy(isCapturing = false, isProcessing = false) }
                showToast("Falha ao capturar: ${err.localizedMessage ?: "erro"}")
            }
        )
    }

    private fun processCapturedFile(tempFile: File, snapshot: CameraUiState) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            try {
                // Save untouched original if user enabled it
                var originalUri: Uri? = null
                if (snapshot.settings.saveOriginalToo) {
                    val origName = MediaStoreHelper.generateFileName("ORIG")
                    originalUri = MediaStoreHelper.saveJpegFileToGallery(ctx, tempFile, origName)
                }

                val finalUri: Uri?
                val finalThumb: Bitmap?

                if (snapshot.settings.smartPostProcess) {
                    // Decode safely (caps huge unexpected bitmaps to keep Helio G99 super fast & OOM-free)
                    val decoded = decodeSafeForProcessing(tempFile)
                    if (decoded != null) {
                        val oriented = ImageEnhancer.applyExifOrientation(decoded, tempFile.absolutePath)
                        if (oriented !== decoded) decoded.recycle()

                        val recipe = ImageEnhancer.buildSmartRecipe(
                            preset = snapshot.selectedPreset,
                            analysis = snapshot.analysis,
                            enableSmartSceneTuning = snapshot.selectedPreset == PhotoPreset.AUTO_AI ||
                                snapshot.mode != CameraMode.MANUAL
                        )
                        val enhanced = ImageEnhancer.applyRecipe(oriented, recipe)
                        val fileName = MediaStoreHelper.generateFileName(snapshot.selectedPreset.id.uppercase())

                        finalUri = MediaStoreHelper.saveBitmapToGallery(
                            context = ctx,
                            bitmap = enhanced,
                            displayName = fileName,
                            quality = snapshot.settings.jpegQuality,
                            exifSourcePath = tempFile.absolutePath,
                            description = "camera | ${snapshot.selectedPreset.label} | ${snapshot.analysis.scene.label}"
                        )

                        finalThumb = Bitmap.createScaledBitmap(
                            enhanced,
                            180,
                            ((enhanced.height * 180f) / enhanced.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1),
                            true
                        )

                        if (snapshot.settings.autoOpenStudio && finalUri != null) {
                            val eval = PhotoEvaluator.evaluate(oriented)
                            _state.update {
                                it.copy(
                                    screen = AppScreen.STUDIO,
                                    studioOriginalBitmap = downscaleForStudio(oriented),
                                    studioEditedBitmap = downscaleForStudio(enhanced),
                                    studioRecipe = recipe,
                                    studioPreset = snapshot.selectedPreset,
                                    studioEvaluation = eval,
                                    studioSourceUri = finalUri,
                                    studioSavedFeedback = "Foto salva em Pictures/camera"
                                )
                            }
                        }
                        oriented.recycle()
                        enhanced.recycle()
                    } else {
                        finalUri = MediaStoreHelper.saveJpegFileToGallery(ctx, tempFile, MediaStoreHelper.generateFileName())
                        finalThumb = null
                    }
                } else {
                    finalUri = originalUri ?: MediaStoreHelper.saveJpegFileToGallery(
                        ctx, tempFile, MediaStoreHelper.generateFileName()
                    )
                    finalThumb = finalUri?.let { MediaStoreHelper.loadSampledBitmap(ctx, it, 180) }
                }

                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            isProcessing = false,
                            lastThumbUri = finalUri ?: it.lastThumbUri,
                            lastThumbBitmap = finalThumb ?: it.lastThumbBitmap
                        )
                    }
                    if (!snapshot.settings.autoOpenStudio) {
                        val extra = if (snapshot.settings.smartPostProcess) " • ${snapshot.selectedPreset.label}" else ""
                        showToast("Salva em Pictures/camera$extra")
                    }
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(isProcessing = false) }
                    showToast("Erro no processamento: ${t.localizedMessage ?: "tente novamente"}")
                }
            } finally {
                tempFile.delete()
            }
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
        _state.update { it.copy(screen = AppScreen.TIPS_LIBRARY, showCoachExpanded = false) }
    }

    fun openCameraScreen() {
        _state.update { it.copy(screen = AppScreen.CAMERA) }
    }

    fun openStudioForLastPhoto() {
        val uri = _state.value.lastThumbUri
        if (uri == null) {
            showToast("Tire uma foto primeiro ou importe da galeria")
            return
        }
        openStudioForUri(uri)
    }

    fun openStudioForUri(uri: Uri) {
        _state.update { it.copy(screen = AppScreen.STUDIO, isStudioWorking = true, studioSavedFeedback = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = MediaStoreHelper.loadSampledBitmap(getApplication(), uri, maxDim = 1440)
            if (loaded == null) {
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(isStudioWorking = false, screen = AppScreen.CAMERA) }
                    showToast("Não foi possível abrir esta foto")
                }
                return@launch
            }
            val evaluation = PhotoEvaluator.evaluate(loaded)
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
                        studioSourceUri = uri
                    )
                }
            }
        }
    }

    fun applyStudioAutoEnhance() {
        val eval = _state.value.studioEvaluation ?: return
        _state.update { it.copy(studioRecipe = eval.suggestedRecipe, studioPreset = PhotoPreset.AUTO_AI, studioSavedFeedback = null) }
        renderStudioPreview(eval.suggestedRecipe)
        hapticTick()
    }

    fun applyStudioPreset(preset: PhotoPreset) {
        _state.update { it.copy(studioRecipe = preset.baseRecipe, studioPreset = preset, studioSavedFeedback = null) }
        renderStudioPreview(preset.baseRecipe)
        hapticTick()
    }

    fun updateStudioRecipe(recipe: EnhancementRecipe) {
        _state.update { it.copy(studioRecipe = recipe, studioPreset = null, studioSavedFeedback = null) }
        renderStudioPreview(recipe)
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
    }

    private fun renderStudioPreview(recipe: EnhancementRecipe) {
        studioRenderJob?.cancel()
        val orig = _state.value.studioOriginalBitmap ?: return
        studioRenderJob = viewModelScope.launch(Dispatchers.IO) {
            delay(35L) // small debounce for buttery smooth sliders on Helio G99
            val rendered = ImageEnhancer.applyRecipe(orig, recipe)
            withContext(Dispatchers.Main) {
                _state.update { it.copy(studioEditedBitmap = rendered) }
            }
        }
    }

    fun saveStudioPhoto() {
        val uri = _state.value.studioSourceUri
        val recipe = _state.value.studioRecipe
        val ctx = getApplication<Application>()
        _state.update { it.copy(isStudioWorking = true) }

        viewModelScope.launch(Dispatchers.IO) {
            val fullRes = if (uri != null) {
                MediaStoreHelper.loadSampledBitmap(ctx, uri, maxDim = 4096)
            } else {
                _state.value.studioOriginalBitmap
            }

            if (fullRes != null) {
                val processed = ImageEnhancer.applyRecipe(fullRes, recipe)
                val name = MediaStoreHelper.generateFileName("EDIT")
                val savedUri = MediaStoreHelper.saveBitmapToGallery(
                    context = ctx,
                    bitmap = processed,
                    displayName = name,
                    quality = _state.value.settings.jpegQuality,
                    description = "camera Estúdio"
                )
                val thumb = Bitmap.createScaledBitmap(
                    processed,
                    180,
                    ((processed.height * 180f) / processed.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1),
                    true
                )
                if (fullRes !== _state.value.studioOriginalBitmap) fullRes.recycle()
                processed.recycle()

                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            isStudioWorking = false,
                            lastThumbUri = savedUri ?: it.lastThumbUri,
                            lastThumbBitmap = thumb,
                            studioSavedFeedback = if (savedUri != null) "Cópia salva em Pictures/camera ✓" else "Falha ao salvar"
                        )
                    }
                    hapticClick()
                }
            } else {
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(isStudioWorking = false, studioSavedFeedback = "Falha ao exportar") }
                }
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

    override fun onCleared() {
        super.onCleared()
        levelSensor.stop()
        cameraController.release()
    }
}
