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
import br.com.camera.app.model.PresetType
import br.com.camera.app.model.ProTipItem
import br.com.camera.app.model.SavedPreset
import br.com.camera.app.model.SceneType
import br.com.camera.app.model.StudioLookPreset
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
import br.com.camera.app.processing.ColorProfileApplier
import br.com.camera.app.processing.StudioInspector
import br.com.camera.app.processing.StudioExportPolicy
import br.com.camera.app.processing.StudioExportSource
import br.com.camera.app.processing.RgbHistogram
import br.com.camera.app.processing.HandsFreeClapDetector
import br.com.camera.app.processing.VoiceCommandListener
import br.com.camera.app.processing.MultiFrameProcessor
import br.com.camera.app.processing.StudioEditSnapshot
import br.com.camera.app.processing.MediaStoreHelper
import br.com.camera.app.processing.PhotoEvaluator
import br.com.camera.app.processing.PortraitBlurProcessor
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

    internal fun CameraViewModel.openStudioForLastPhoto() {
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
    internal fun CameraViewModel.buildVariationThumbs(source: Bitmap, variations: List<StudioVariation>, faceCount: Int = 0): Map<String, Bitmap> {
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

    internal fun CameraViewModel.applyStudioVariation(variation: StudioVariation) {
        flushPendingStudioHistory()
        pushStudioSnapshot(variation.recipe)
        _state.update {
            it.copy(
                studioRecipe = variation.recipe,
                studioPreset = PhotoPreset.AUTO_AI,
                studioAutoBaseRecipe = variation.recipe,
                studioAutoIntensity = 1f,
                studioLookId = null,
                studioLookBaseRecipe = null,
                studioLookIntensity = 1f,
                studioSavedPresetId = null,
                studioSavedFeedback = null
            )
        }
        syncHistoryFlags()
        renderStudioPreview(variation.recipe)
        showToast("Versão aplicada: ${variation.label}")
        hapticTick()
    }

    internal fun cleanupOldStudioOriginals(cacheDir: File, keepPath: String?) {
        cacheDir.listFiles { f ->
            (f.name.startsWith("studio_original_") || f.name == "last_capture_original.jpg") &&
                f.absolutePath != keepPath
        }?.forEach { it.delete() }
    }

    internal fun CameraViewModel.openStudioFromRaw(rawPath: String, processedUri: Uri, recipeUsed: EnhancementRecipe, presetUsed: PhotoPreset?) {
        studioRenderJob?.cancel()
        val knownFaceCount = _state.value.let { st ->
            if (st.studioSourceUri == processedUri) st.studioFaceCount else 0
        }
        resetStudioHistory(recipeUsed)
        studioLut = null
        cleanupOldStudioOriginals(getApplication<Application>().cacheDir, rawPath)
        studioLutCubeText = null
        _state.update {
            it.copy(
                screen = AppScreen.STUDIO,
                isStudioWorking = true,
                studioSavedFeedback = null,
                studioOriginalPath = rawPath,
                studioVariations = emptyList(),
                studioVariationThumbs = emptyMap(),
                studioCropRatio = null,
                studioKeystone = 0f,
                studioMirror = false,
                studioQuarterTurns = 0,
                studioStraightenDegrees = 0f,
                studioLookId = null,
                studioLookBaseRecipe = null,
                studioLookIntensity = 1f,
                studioLookThumbs = emptyMap(),
                studioLutName = null,
                studioLutIntensity = 1f,
                studioSavedPresetId = null,
                presetThumbs = emptyMap(),
                studioHistogram = null,
                studioResolution = MediaStoreHelper.resolutionFromFile(rawPath) ?: "-",
                studioExif = emptyList()
            )
        }
        cancelCountdown()
        updateHandsFree()
        viewModelScope.launch(Dispatchers.IO) {
            val rawPreview = MediaStoreHelper.loadSampledBitmapFromFile(rawPath, maxDim = 1440)
            if (rawPreview == null) {
                withContext(Dispatchers.Main) { openStudioForUri(processedUri) }
                return@launch
            }
            val faceCount = knownFaceCount.takeIf { it > 0 } ?: PortraitBlurProcessor.detectFaceCount(rawPreview)
            val analysis = ImageEnhancer.analyzeBitmap(rawPreview, faceCount)
            val evaluation = PhotoEvaluator.evaluate(rawPreview, analysis)
            val variations = ImageEnhancer.buildAutoVariations(analysis, recipeUsed.portraitFx)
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
                        studioSceneLabel = analysis.scene.label,
                        studioScore = evaluation.score,
                        studioBeforeScore = evaluation.score,
                        studioLiveScore = evaluation.score,
                        studioAutoBaseRecipe = recipeUsed,
                        studioAutoIntensity = 1f,
                        studioFaceCount = faceCount
                    )
                }
                generateStudioLookThumbnails(rawPreview)
                generatePresetThumbnails(rawPreview)
            }
        }
    }

    internal fun CameraViewModel.openStudioForUri(uri: Uri) {
        studioRenderJob?.cancel()
        val ctx = getApplication<Application>()
        val initial = _state.value
        val memoryFx = when {
            initial.studioSourceUri == uri -> initial.studioRecipe.portraitFx
            lastOriginalForUri == uri -> lastCaptureRecipe?.portraitFx ?: 0
            else -> 0
        }
        resetStudioHistory(EnhancementRecipe())
        studioLut = null
        studioLutCubeText = null
        _state.update {
            it.copy(
                screen = AppScreen.STUDIO,
                isStudioWorking = true,
                studioSavedFeedback = null,
                studioRecipe = EnhancementRecipe(),
                studioPreset = null,
                studioAutoBaseRecipe = null,
                studioAutoIntensity = 0f,
                studioWbPicking = false,
                studioOriginalPath = null,
                studioFaceCount = 0,
                studioVariations = emptyList(),
                studioVariationThumbs = emptyMap(),
                studioCropRatio = null,
                studioKeystone = 0f,
                studioMirror = false,
                studioQuarterTurns = 0,
                studioStraightenDegrees = 0f,
                studioLookId = null,
                studioLookBaseRecipe = null,
                studioLookIntensity = 1f,
                studioLookThumbs = emptyMap(),
                studioLutName = null,
                studioLutIntensity = 1f,
                studioSavedPresetId = null,
                presetThumbs = emptyMap(),
                studioHistogram = null,
                studioResolution = MediaStoreHelper.resolutionFromUri(ctx, uri) ?: "-",
                studioExif = emptyList()
            )
        }
        cancelCountdown()
        updateHandsFree()
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = MediaStoreHelper.loadSampledBitmap(ctx, uri, maxDim = 1440)
            if (loaded == null) {
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(isStudioWorking = false, screen = AppScreen.CAMERA) }
                    showToast("Não foi possível abrir esta foto")
                }
                return@launch
            }
            val description = MediaStoreHelper.readDescription(ctx, uri)
            val restoredFx = MediaStoreHelper.portraitFxFromDescription(description)
                .takeIf { it > 0 } ?: memoryFx.coerceIn(0, 16)
            val recipe = EnhancementRecipe(portraitFx = restoredFx)
            val faceCount = PortraitBlurProcessor.detectFaceCount(loaded)
            val analysis = ImageEnhancer.analyzeBitmap(loaded, faceCount)
            val evaluation = PhotoEvaluator.evaluate(loaded, analysis)
            val variations = ImageEnhancer.buildAutoVariations(analysis, restoredFx)
            val variationThumbs = buildVariationThumbs(loaded, variations, faceCount)
            val initialEdited = loaded.copy(Bitmap.Config.ARGB_8888, false)
            withContext(Dispatchers.Main) {
                resetStudioHistory(recipe)
                _state.update {
                    it.copy(
                        isStudioWorking = false,
                        studioOriginalBitmap = loaded,
                        studioEditedBitmap = initialEdited,
                        studioRecipe = recipe,
                        studioPreset = null,
                        studioEvaluation = evaluation,
                        studioVariations = variations,
                        studioVariationThumbs = variationThumbs,
                        studioSourceUri = uri,
                        studioOriginalPath = null,
                        studioSceneLabel = analysis.scene.label,
                        studioScore = evaluation.score,
                        studioBeforeScore = evaluation.score,
                        studioLiveScore = evaluation.score,
                        studioAutoBaseRecipe = null,
                        studioAutoIntensity = 0f,
                        studioFaceCount = faceCount
                    )
                }
                generateStudioLookThumbnails(loaded)
                generatePresetThumbnails(loaded)
            }
        }
    }

    internal fun CameraViewModel.applyStudioAutoEnhance() {
        val cur = _state.value
        val eval = cur.studioEvaluation ?: return
        val suggested = eval.suggestedRecipe.copy(portraitFx = cur.studioRecipe.portraitFx)
        if (cur.studioPreset == PhotoPreset.AUTO_AI) {
            flushPendingStudioHistory()
            pushStudioSnapshot(EnhancementRecipe())
            _state.update {
                it.copy(
                    studioRecipe = EnhancementRecipe(),
                    studioPreset = null,
                    studioAutoBaseRecipe = null,
                    studioAutoIntensity = 1f,
                    studioLookId = null,
                    studioLookBaseRecipe = null,
                    studioLookIntensity = 1f,
                    studioSavedPresetId = null,
                    studioSavedFeedback = "Auto IA desligado — mostrando a foto original"
                )
            }
            syncHistoryFlags()
            renderStudioPreview(EnhancementRecipe())
            showToast("Auto IA desligado")
            hapticTick()
            return
        }
        flushPendingStudioHistory()
        pushStudioSnapshot(suggested)
        _state.update {
            it.copy(
                studioRecipe = suggested,
                studioPreset = PhotoPreset.AUTO_AI,
                studioAutoBaseRecipe = suggested,
                studioAutoIntensity = 1f,
                studioLookId = null,
                studioLookBaseRecipe = null,
                studioLookIntensity = 1f,
                studioSavedPresetId = null,
                studioSavedFeedback = null
            )
        }
        syncHistoryFlags()
        renderStudioPreview(suggested)
        hapticTick()
    }

    internal fun CameraViewModel.applyStudioPreset(preset: PhotoPreset) {
        val cur = _state.value
        val base = if (preset == PhotoPreset.AUTO_AI) {
            cur.studioEvaluation?.suggestedRecipe ?: preset.baseRecipe
        } else {
            preset.baseRecipe
        }
        val recipe = base.copy(portraitFx = cur.studioRecipe.portraitFx)
        flushPendingStudioHistory()
        pushStudioSnapshot(recipe)
        val autoBase = if (preset == PhotoPreset.AUTO_AI) recipe else null
        _state.update {
            it.copy(
                studioRecipe = recipe,
                studioPreset = preset,
                studioAutoBaseRecipe = autoBase,
                studioAutoIntensity = if (autoBase != null) 1f else 0f,
                studioLookId = null,
                studioLookBaseRecipe = null,
                studioLookIntensity = 1f,
                studioSavedPresetId = null,
                studioSavedFeedback = null
            )
        }
        syncHistoryFlags()
        renderStudioPreview(recipe)
        hapticTick()
    }

    internal fun CameraViewModel.applyStudioLook(look: StudioLookPreset, intensity: Float = 1f) {
        val cur = _state.value
        val base = look.recipe.copy(portraitFx = cur.studioRecipe.portraitFx)
        val t = intensity.coerceIn(0f, 1f)
        val recipe = ImageEnhancer.scaleRecipe(base, t)
        flushPendingStudioHistory()
        pushStudioSnapshot(recipe)
        _state.update {
            it.copy(
                studioRecipe = recipe,
                studioPreset = null,
                studioAutoBaseRecipe = null,
                studioAutoIntensity = 0f,
                studioLookId = look.id,
                studioLookBaseRecipe = base,
                studioLookIntensity = t,
                studioSavedPresetId = null,
                studioSavedFeedback = null
            )
        }
        syncHistoryFlags()
        renderStudioPreview(recipe)
        showToast("Look aplicado: ${look.label}")
        hapticTick()
    }

    internal fun CameraViewModel.setStudioLookIntensity(intensity: Float) {
        val cur = _state.value
        val base = cur.studioLookBaseRecipe ?: return
        val t = intensity.coerceIn(0f, 1f)
        val scaled = ImageEnhancer.scaleRecipe(base, t)
        _state.update {
            it.copy(
                studioRecipe = scaled,
                studioLookIntensity = t,
                studioSavedFeedback = null
            )
        }
        pendingStudioHistoryRecipe = scaled
        studioHistoryCommitJob?.cancel()
        studioHistoryCommitJob = viewModelScope.launch {
            delay(450L)
            val pending = pendingStudioHistoryRecipe
            pendingStudioHistoryRecipe = null
            if (pending != null) pushStudioSnapshot(pending)
            syncHistoryFlags()
        }
        renderStudioPreview(scaled)
    }

    internal fun CameraViewModel.applyStudioSavedPreset(preset: SavedPreset) {
        when (preset.type) {
            PresetType.RECIPE -> {
                if (!preset.hasAttachedLut) {
                    applyStudioSavedRecipe(preset)
                    return
                }
                viewModelScope.launch {
                    val loaded = runCatching {
                        val text = presetRepository.loadPresetLutText(preset)
                        CubeLutParser.parse(text) to text
                    }
                    loaded.onSuccess { (lut, text) ->
                        applyStudioSavedRecipe(preset, lut, text)
                    }.onFailure {
                        applyStudioSavedRecipe(preset)
                        showToast("LUT anexada indisponível; receita aplicada")
                    }
                }
            }
            PresetType.CUBE_LUT -> {
                viewModelScope.launch {
                    val result = runCatching {
                        val text = presetRepository.loadPresetLutText(preset)
                        CubeLutParser.parse(text) to text
                    }
                    result.onSuccess { (lut, text) ->
                        flushPendingStudioHistory()
                        studioLut = lut
                        studioLutCubeText = text
                        _state.update {
                            it.copy(
                                studioLutName = preset.name.take(18),
                                studioLutIntensity = preset.lutIntensity.coerceIn(0f, 1f),
                                studioSavedPresetId = preset.id,
                                studioSavedFeedback = null
                            )
                        }
                        pushStudioSnapshot(_state.value.studioRecipe)
                        syncHistoryFlags()
                        renderStudioPreview(_state.value.studioRecipe)
                        showToast("LUT aplicada: ${preset.name}")
                        hapticTick()
                    }.onFailure { error ->
                        showToast(error.message ?: "Falha ao carregar LUT")
                    }
                }
            }
        }
    }

    private fun CameraViewModel.applyStudioSavedRecipe(
        preset: SavedPreset,
        lut: CubeLut? = null,
        cubeText: String? = null
    ) {
        val recipe = preset.recipe ?: run {
            showToast("Receita inválida")
            return
        }
        val cur = _state.value
        val applied = recipe.copy(portraitFx = cur.studioRecipe.portraitFx)
        flushPendingStudioHistory()
        studioLut = lut
        studioLutCubeText = if (lut != null) cubeText else null
        _state.update {
            it.copy(
                studioRecipe = applied,
                studioPreset = null,
                studioAutoBaseRecipe = null,
                studioAutoIntensity = 0f,
                studioLookId = null,
                studioLookBaseRecipe = null,
                studioLookIntensity = 1f,
                studioSavedPresetId = preset.id,
                studioSavedFeedback = null,
                studioLutName = if (lut != null) preset.name.take(18) else null,
                studioLutIntensity = if (lut != null) preset.lutIntensity.coerceIn(0f, 1f) else 1f
            )
        }
        pushStudioSnapshot(applied)
        syncHistoryFlags()
        renderStudioPreview(applied)
        showToast("Preset aplicado: ${preset.name}")
        hapticTick()
    }

    internal fun CameraViewModel.generateStudioLookThumbnails(source: Bitmap) {
        studioThumbJob?.cancel()
        val maxDim = maxOf(source.width, source.height).coerceAtLeast(1)
        studioThumbJob = viewModelScope.launch(Dispatchers.Default) {
            val small = if (maxDim > 180) {
                val scale = 180f / maxDim
                Bitmap.createScaledBitmap(
                    source,
                    (source.width * scale).roundToInt().coerceAtLeast(1),
                    (source.height * scale).roundToInt().coerceAtLeast(1),
                    true
                )
            } else source
            val out = HashMap<String, Bitmap>(StudioLookPreset.entries.size)
            var published = false
            try {
                for (look in StudioLookPreset.entries) {
                    if (!isActive) return@launch
                    runCatching { ImageEnhancer.applyRecipe(small, look.recipe) }
                        .onSuccess { out[look.id] = it }
                }
                if (!isActive) return@launch
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(studioLookThumbs = out) }
                    published = true
                }
            } finally {
                if (small !== source && !small.isRecycled) small.recycle()
                if (!published) out.values.forEach { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    internal fun CameraViewModel.generatePresetThumbnails(source: Bitmap? = _state.value.studioOriginalBitmap) {
        presetThumbJob?.cancel()
        if (source == null) return
        val presets = _state.value.presetLibrary
        if (presets.isEmpty()) {
            _state.update { it.copy(presetThumbs = emptyMap()) }
            return
        }
        val maxDim = maxOf(source.width, source.height).coerceAtLeast(1)
        presetThumbJob = viewModelScope.launch(Dispatchers.Default) {
            val small = if (maxDim > 180) {
                val scale = 180f / maxDim
                Bitmap.createScaledBitmap(
                    source,
                    (source.width * scale).roundToInt().coerceAtLeast(1),
                    (source.height * scale).roundToInt().coerceAtLeast(1),
                    true
                )
            } else source
            val out = HashMap<String, Bitmap>(presets.size)
            var published = false
            try {
                for (preset in presets) {
                    if (!isActive) return@launch
                    val result = runCatching {
                        when (preset.type) {
                            PresetType.RECIPE -> {
                                val recipe = preset.recipe ?: throw IllegalArgumentException("Receita ausente")
                                val rendered = ImageEnhancer.applyRecipe(small, recipe)
                                if (preset.hasAttachedLut) {
                                    val lut = CubeLutParser.parse(presetRepository.loadPresetLutText(preset))
                                    val withLut = CubeLutProcessor.apply(rendered, lut, preset.lutIntensity)
                                    if (withLut !== rendered) rendered.recycle()
                                    withLut
                                } else {
                                    rendered
                                }
                            }
                            PresetType.CUBE_LUT -> {
                                val lut = CubeLutParser.parse(presetRepository.loadPresetLutText(preset))
                                CubeLutProcessor.apply(small, lut, preset.lutIntensity)
                            }
                        }
                    }
                    result.onSuccess { out[preset.id] = it }
                }
                if (!isActive) return@launch
                withContext(Dispatchers.Main) {
                    _state.update { it.copy(presetThumbs = out) }
                    published = true
                }
            } finally {
                if (small !== source && !small.isRecycled) small.recycle()
                if (!published) out.values.forEach { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    internal fun CameraViewModel.currentStudioSnapshot(
        recipe: EnhancementRecipe = _state.value.studioRecipe
    ): StudioEditSnapshot {
        val hasLut = studioLut != null
        return StudioEditSnapshot(
            recipe = recipe,
            lutCubeText = if (hasLut) studioLutCubeText else null,
            lutName = if (hasLut) _state.value.studioLutName else null,
            lutIntensity = if (hasLut) _state.value.studioLutIntensity else 1f
        )
    }

    internal fun CameraViewModel.pushStudioSnapshot(
        recipe: EnhancementRecipe = _state.value.studioRecipe
    ) {
        studioHistory.push(currentStudioSnapshot(recipe))
    }

    internal fun CameraViewModel.restoreStudioSnapshot(snapshot: StudioEditSnapshot) {
        val cubeText = snapshot.lutCubeText
        val lut = cubeText?.let { runCatching { CubeLutParser.parse(it) }.getOrNull() }
        studioLut = lut
        studioLutCubeText = if (lut != null) cubeText else null
        _state.update {
            it.copy(
                studioRecipe = snapshot.recipe,
                studioPreset = null,
                studioAutoBaseRecipe = null,
                studioAutoIntensity = 0f,
                studioLookId = null,
                studioLookBaseRecipe = null,
                studioLookIntensity = 1f,
                studioSavedPresetId = null,
                studioSavedFeedback = null,
                studioLutName = if (lut != null) (snapshot.lutName ?: lut.title.take(18)) else null,
                studioLutIntensity = if (lut != null) snapshot.lutIntensity.coerceIn(0f, 1f) else 1f
            )
        }
        syncHistoryFlags()
        renderStudioPreview(snapshot.recipe)
    }

    internal fun CameraViewModel.resetStudioHistory(recipe: EnhancementRecipe = EnhancementRecipe()) {
        studioHistoryCommitJob?.cancel()
        studioHistoryCommitJob = null
        pendingStudioHistoryRecipe = null
        studioHistory.reset(StudioEditSnapshot(recipe = recipe))
        syncHistoryFlags()
    }

    internal fun CameraViewModel.syncHistoryFlags() {
        _state.update {
            it.copy(
                studioCanUndo = studioHistory.canUndo,
                studioCanRedo = studioHistory.canRedo,
                studioClipboardAvailable = recipeClipboard != null
            )
        }
    }

    internal fun CameraViewModel.flushPendingStudioHistory() {
        studioHistoryCommitJob?.cancel()
        studioHistoryCommitJob = null
        val pending = pendingStudioHistoryRecipe ?: return
        pendingStudioHistoryRecipe = null
        pushStudioSnapshot(pending)
        syncHistoryFlags()
    }

    internal fun CameraViewModel.commitStudioRecipe(recipe: EnhancementRecipe, pushHistory: Boolean = true) {
        if (pushHistory) {
            flushPendingStudioHistory()
            pushStudioSnapshot(recipe)
        } else {
            studioHistoryCommitJob?.cancel()
            studioHistoryCommitJob = null
            pendingStudioHistoryRecipe = null
        }
        _state.update {
            it.copy(
                studioRecipe = recipe,
                studioPreset = null,
                studioAutoBaseRecipe = null,
                studioAutoIntensity = 0f,
                studioLookId = null,
                studioLookBaseRecipe = null,
                studioLookIntensity = 1f,
                studioSavedPresetId = null,
                studioSavedFeedback = null
            )
        }
        syncHistoryFlags()
    }

    // Slider drags arrive dozens of times per second. Preview immediately, then push a
    // single coalesced undo step after the gesture settles.
    internal fun CameraViewModel.updateStudioRecipe(recipe: EnhancementRecipe) {
        _state.update {
            it.copy(
                studioRecipe = recipe,
                studioPreset = null,
                studioAutoBaseRecipe = null,
                studioAutoIntensity = 0f,
                studioLookId = null,
                studioLookBaseRecipe = null,
                studioLookIntensity = 1f,
                studioSavedPresetId = null,
                studioSavedFeedback = null
            )
        }
        pendingStudioHistoryRecipe = recipe
        studioHistoryCommitJob?.cancel()
        studioHistoryCommitJob = viewModelScope.launch {
            delay(450L)
            val pending = pendingStudioHistoryRecipe
            pendingStudioHistoryRecipe = null
            if (pending != null) pushStudioSnapshot(pending)
            syncHistoryFlags()
        }
        renderStudioPreview(recipe)
    }

    internal fun CameraViewModel.toggleStudioWbPicker() {
        val next = !_state.value.studioWbPicking
        _state.update { it.copy(studioWbPicking = next) }
        if (next) showToast("Toque em uma área branca ou cinza da foto")
        hapticTick()
    }

    /**
     * White-balance eyedropper: average a small patch around the tapped neutral point and
     * neutralize its red/blue and green/magenta cast in the recipe.
     */
    internal fun CameraViewModel.applyStudioWbAt(nx: Float, ny: Float) {
        val cur = _state.value
        val bmp = cur.studioOriginalBitmap ?: return
        val cx = (nx.coerceIn(0f, 1f) * (bmp.width - 1)).roundToInt()
        val cy = (ny.coerceIn(0f, 1f) * (bmp.height - 1)).roundToInt()
        var sr = 0L
        var sg = 0L
        var sb = 0L
        var n = 0
        for (dy in -5..5 step 2) {
            val y = (cy + dy).coerceIn(0, bmp.height - 1)
            for (dx in -5..5 step 2) {
                val x = (cx + dx).coerceIn(0, bmp.width - 1)
                val px = bmp.getPixel(x, y)
                sr += (px shr 16) and 0xFF
                sg += (px shr 8) and 0xFF
                sb += px and 0xFF
                n++
            }
        }
        if (n == 0) return
        val r = sr.toFloat() / n
        val g = sg.toFloat() / n
        val b = sb.toFloat() / n
        if (maxOf(r, g, b) < 10f) {
            _state.update { it.copy(studioWbPicking = false) }
            showToast("Ponto escuro demais — toque em uma área neutra clara")
            return
        }
        val temp = (-(r - b) / 255f * 0.9f).coerceIn(-0.28f, 0.28f)
        val tint = ((g - (r + b) / 2f) / 255f * 0.9f).coerceIn(-0.28f, 0.28f)
        val next = cur.studioRecipe.copy(temperature = temp, tint = tint)
        _state.update { it.copy(studioWbPicking = false) }
        commitStudioRecipe(next)
        renderStudioPreview(next)
        hapticTick()
        showToast("Balanço de branco neutralizado")
    }

    internal fun CameraViewModel.setStudioAutoIntensity(intensity: Float) {
        val cur = _state.value
        if (cur.studioOriginalBitmap == null) return
        val base = cur.studioAutoBaseRecipe
            ?: cur.studioEvaluation?.suggestedRecipe
            ?: return
        val t = intensity.coerceIn(0f, 1f)
        val scaled = ImageEnhancer.scaleRecipe(base, t)
        _state.update {
            it.copy(
                studioRecipe = scaled,
                studioPreset = PhotoPreset.AUTO_AI,
                studioAutoBaseRecipe = base,
                studioAutoIntensity = t,
                studioLookId = null,
                studioLookBaseRecipe = null,
                studioLookIntensity = 1f,
                studioSavedPresetId = null,
                studioSavedFeedback = null
            )
        }
        pendingStudioHistoryRecipe = scaled
        studioHistoryCommitJob?.cancel()
        studioHistoryCommitJob = viewModelScope.launch {
            delay(450L)
            val pending = pendingStudioHistoryRecipe
            pendingStudioHistoryRecipe = null
            if (pending != null) pushStudioSnapshot(pending)
            syncHistoryFlags()
        }
        renderStudioPreview(scaled)
    }

    internal fun CameraViewModel.undoStudioRecipe() {
        flushPendingStudioHistory()
        val prev = studioHistory.undo() ?: return
        restoreStudioSnapshot(prev)
    }

    internal fun CameraViewModel.redoStudioRecipe() {
        flushPendingStudioHistory()
        val next = studioHistory.redo() ?: return
        restoreStudioSnapshot(next)
    }

    internal fun CameraViewModel.copyStudioRecipe() {
        recipeClipboard = _state.value.studioRecipe
        val ctx = getApplication<Application>()
        ctx.getSystemService(android.content.ClipboardManager::class.java)
            ?.setPrimaryClip(android.content.ClipData.newPlainText("Receita camera", "Receita camera (${_state.value.studioRecipe})"))
        syncHistoryFlags()
        hapticTick()
        showToast("Receita copiada")
    }

    internal fun CameraViewModel.pasteStudioRecipe() {
        val r = recipeClipboard ?: run { showToast("Copie uma receita primeiro"); return }
        commitStudioRecipe(r)
        renderStudioPreview(r)
        hapticTick()
        showToast("Receita colada")
    }

    internal fun CameraViewModel.rotateStudioOriginalClockwise() {
        if (_state.value.studioOriginalBitmap == null) return
        _state.update { it.copy(studioQuarterTurns = (it.studioQuarterTurns + 1) % 4) }
        renderStudioPreview(_state.value.studioRecipe)
        hapticTick()
    }

    internal fun CameraViewModel.loadStudioLut(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val text = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            val parsed = text?.let { runCatching { CubeLutParser.parse(it) }.getOrNull() }
            withContext(Dispatchers.Main) {
                if (parsed == null || text == null) { showToast("LUT .cube inválido"); return@withContext }
                flushPendingStudioHistory()
                studioLut = parsed
                studioLutCubeText = text
                _state.update {
                    it.copy(
                        studioLutName = parsed.title.take(18),
                        studioLutIntensity = 1f,
                        studioSavedPresetId = null,
                        studioSavedFeedback = null
                    )
                }
                pushStudioSnapshot(_state.value.studioRecipe)
                syncHistoryFlags()
                renderStudioPreview(_state.value.studioRecipe)
                showToast("LUT ${parsed.title} aplicada")
            }
        }
    }

    internal fun CameraViewModel.setStudioLutIntensity(intensity: Float) {
        if (studioLut == null || _state.value.studioOriginalBitmap == null) return
        val t = intensity.coerceIn(0f, 1f)
        val recipe = _state.value.studioRecipe
        _state.update {
            it.copy(
                studioLutIntensity = t,
                studioSavedPresetId = null,
                studioSavedFeedback = null
            )
        }
        pendingStudioHistoryRecipe = recipe
        studioHistoryCommitJob?.cancel()
        studioHistoryCommitJob = viewModelScope.launch {
            delay(450L)
            val pending = pendingStudioHistoryRecipe
            pendingStudioHistoryRecipe = null
            if (pending != null) pushStudioSnapshot(pending)
            syncHistoryFlags()
        }
        renderStudioPreview(recipe)
    }

    internal fun CameraViewModel.clearStudioLut() {
        if (studioLut == null) return
        flushPendingStudioHistory()
        studioLut = null
        studioLutCubeText = null
        _state.update {
            it.copy(
                studioLutName = null,
                studioLutIntensity = 1f,
                studioSavedPresetId = null,
                studioSavedFeedback = null
            )
        }
        pushStudioSnapshot(_state.value.studioRecipe)
        syncHistoryFlags()
        renderStudioPreview(_state.value.studioRecipe)
    }

    internal fun CameraViewModel.setStudioKeystone(value: Float) {
        val v = value.coerceIn(-0.4f, 0.4f)
        _state.update { it.copy(studioKeystone = v) }
        renderStudioPreview(_state.value.studioRecipe)
    }

    internal fun CameraViewModel.setStudioCropRatio(ratio: Float?) {
        _state.update { it.copy(studioCropRatio = ratio) }
        renderStudioPreview(_state.value.studioRecipe)
    }

    internal fun CameraViewModel.toggleStudioMirror() {
        _state.update { it.copy(studioMirror = !it.studioMirror) }
        renderStudioPreview(_state.value.studioRecipe)
    }

    internal fun CameraViewModel.exportStudioSocial(ratio: Float) {
        val cur = _state.value
        if (cur.studioEditedBitmap == null) return
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val processed = studioSaveMutex.withLock {
                runCatching { renderStudioExport(ratioOverride = ratio) }.getOrNull()
            } ?: run {
                withContext(Dispatchers.Main) { showToast("Falha ao exportar") }
                return@launch
            }
            try {
                val uri = MediaStoreHelper.saveBitmapToGallery(
                    context = ctx,
                    bitmap = processed,
                    displayName = MediaStoreHelper.generateFileName("SOCIAL_${ratio}"),
                    quality = cur.settings.jpegQuality,
                    exifSourcePath = cur.studioOriginalPath,
                    exifSourceUri = cur.studioSourceUri,
                    description = MediaStoreHelper.withPortraitFxMarker(
                        "camera | Exportação social ${"%.2f".format(ratio)}:1",
                        cur.studioRecipe.portraitFx
                    )
                )
                val thumb = if (uri != null) Bitmap.createScaledBitmap(
                    processed,
                    180,
                    ((processed.height * 180f) / processed.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1),
                    true
                ) else null
                withContext(Dispatchers.Main) {
                    if (uri != null) {
                        _state.update { it.copy(lastThumbUri = uri, lastThumbBitmap = thumb ?: it.lastThumbBitmap, lastThumbIsVideo = false) }
                        showToast("Exportado em ${"%.2f".format(ratio)}:1")
                    } else showToast("Falha ao exportar")
                }
            } finally {
                processed.recycle()
            }
        }
    }

    internal fun CameraViewModel.shareStudioCollage() {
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

    internal fun CameraViewModel.resetStudioRecipe() {
        if (_state.value.studioOriginalBitmap == null) return
        studioLut = null
        studioLutCubeText = null
        _state.update {
            it.copy(
                studioRecipe = EnhancementRecipe(),
                studioPreset = null,
                studioAutoBaseRecipe = null,
                studioAutoIntensity = 0f,
                studioLookId = null,
                studioLookBaseRecipe = null,
                studioLookIntensity = 1f,
                studioSavedPresetId = null,
                studioSavedFeedback = "Ajustes redefinidos",
                studioLutName = null,
                studioLutIntensity = 1f,
                studioCropRatio = null,
                studioKeystone = 0f,
                studioMirror = false,
                studioQuarterTurns = 0,
                studioStraightenDegrees = 0f
            )
        }
        resetStudioHistory(EnhancementRecipe())
        renderStudioPreview(EnhancementRecipe())
    }

    // === QUICK COMMANDS (100% offline, Editaí-style) ===
    internal fun CameraViewModel.applyStudioQuickCommand(command: String) {
        val cur = _state.value
        val r = cur.studioRecipe
        val next: EnhancementRecipe = when (command) {
            "Salvar céu" -> r.copy(highlights = (r.highlights - 0.20f).coerceIn(-0.5f, 0.5f), clarity = (r.clarity + 0.12f).coerceIn(-0.5f, 0.5f), temperature = (r.temperature - 0.05f).coerceIn(-0.45f, 0.45f))
            "Pele natural", "Pele mais natural" -> r.copy(saturation = (r.saturation - 0.08f).coerceIn(-1f, 0.45f), vibrance = (r.vibrance - 0.12f).coerceIn(-0.4f, 0.45f), clarity = (r.clarity - 0.10f).coerceIn(-0.5f, 0.5f), hueTarget = -0.86f, hueSat = -0.10f)
            "Mais cinema", "Mais cara de cinema" -> r.copy(contrast = (r.contrast + 0.12f).coerceIn(-0.45f, 0.45f), grain = (r.grain + 0.14f).coerceIn(0f, 0.45f), vignette = (r.vignette + 0.12f).coerceIn(0f, 0.55f), temperature = (r.temperature + 0.06f).coerceIn(-0.45f, 0.45f), hueTarget = -0.84f, hueLum = (r.hueLum - 0.08f).coerceIn(-0.5f, 0.5f))
            "Comida viva", "Comida apetitosa" -> r.copy(exposureEv = (r.exposureEv + 0.08f).coerceIn(-1f, 1f), vibrance = (r.vibrance + 0.14f).coerceIn(-0.4f, 0.45f), temperature = (r.temperature + 0.12f).coerceIn(-0.45f, 0.45f), clarity = (r.clarity + 0.10f).coerceIn(-0.5f, 0.5f), hueTarget = -0.84f, hueSat = 0.10f)
            "Tirar amarelão", "Corrigir foto amarelada" -> r.copy(temperature = (r.temperature - 0.22f).coerceIn(-0.45f, 0.45f), tint = (r.tint + 0.04f).coerceIn(-0.45f, 0.45f))
            "Tirar névoa" -> r.copy(dehaze = (r.dehaze + 0.22f).coerceIn(0f, 0.7f), clarity = (r.clarity + 0.08f).coerceIn(-0.5f, 0.5f), contrast = (r.contrast + 0.06f).coerceIn(-0.45f, 0.45f), highlights = (r.highlights - 0.08f).coerceIn(-0.5f, 0.5f))
            "Céu mais azul" -> r.copy(hueTarget = 0.20f, hueSat = (r.hueSat + 0.18f).coerceIn(-0.5f, 0.5f), temperature = (r.temperature - 0.04f).coerceIn(-0.45f, 0.45f))
            "Verde mais vivo" -> r.copy(hueTarget = -0.38f, hueSat = (r.hueSat + 0.20f).coerceIn(-0.5f, 0.5f), vibrance = (r.vibrance + 0.08f).coerceIn(-0.4f, 0.45f))
            else -> r
        }
        commitStudioRecipe(next)
        renderStudioPreview(next)
        hapticTick()
    }

    internal fun CameraViewModel.autoLevelStudioPhoto() {
        val orig = _state.value.studioOriginalBitmap ?: return
        if (orig.isRecycled) {
            _state.update { it.copy(studioSavedFeedback = "Foto indisponível para endireitar") }
            return
        }
        _state.update { it.copy(isStudioWorking = true) }
        viewModelScope.launch(Dispatchers.Default) {
            val angle = estimateTiltAngle(orig)
            withContext(Dispatchers.Main) {
                if (angle == null) {
                    _state.update {
                        it.copy(
                            isStudioWorking = false,
                            studioSavedFeedback = "Não foi possível detectar o horizonte"
                        )
                    }
                    return@withContext
                }
                if (abs(angle) <= 0.5f) {
                    _state.update { it.copy(isStudioWorking = false, studioSavedFeedback = "Horizonte já estava reto") }
                    renderStudioPreview(_state.value.studioRecipe)
                    return@withContext
                }
                // Keep the full-resolution source untouched. Straightening is stored as
                // geometry and re-applied to full-res exports, preserving EXIF.
                _state.update {
                    it.copy(
                        isStudioWorking = false,
                        studioStraightenDegrees = -angle,
                        studioSavedFeedback = "Endireitado em %.1f°".format(angle)
                    )
                }
                renderStudioPreview(_state.value.studioRecipe)
                hapticTick()
            }
        }
    }

    internal fun tiltFromGradientRadians(
        anglesRad: List<Float>,
        minSamples: Int = 10,
        maxDeviationDegrees: Float = 15f
    ): Float? {
        if (anglesRad.size < minSamples) return null
        val tilts = ArrayList<Float>(anglesRad.size)
        for (rad in anglesRad) {
            if (!rad.isFinite()) continue
            var deviation = Math.toDegrees(rad.toDouble()).toFloat() - 90f
            while (deviation > 90f) deviation -= 180f
            while (deviation < -90f) deviation += 180f
            if (deviation.isFinite() && abs(deviation) < maxDeviationDegrees) tilts.add(deviation)
        }
        if (tilts.size < minSamples) return null
        tilts.sort()
        val mid = tilts.size / 2
        return if (tilts.size % 2 == 1) tilts[mid] else (tilts[mid - 1] + tilts[mid]) / 2f
    }

    internal fun CameraViewModel.estimateTiltAngle(bitmap: Bitmap): Float? {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return null
        val scale = minOf(1f, 220f / maxOf(bitmap.width, bitmap.height))
        val w = (bitmap.width * scale).toInt().coerceAtLeast(32)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(32)
        val sameSize = w == bitmap.width && h == bitmap.height
        val small = if (sameSize) bitmap else {
            runCatching { Bitmap.createScaledBitmap(bitmap, w, h, true) }.getOrNull() ?: return null
        }
        try {
            val step = 3
            val angles = ArrayList<Float>()
            for (y in step until h - step step step) {
                if (small.isRecycled) return null
                for (x in step until w - step step step) {
                    val gx = (lumaAt(small, x + step, y) - lumaAt(small, x - step, y)).toDouble()
                    val gy = (lumaAt(small, x, y + step) - lumaAt(small, x, y - step)).toDouble()
                    val mag = kotlin.math.sqrt(gx * gx + gy * gy)
                    if (mag > 18.0) {
                        angles.add(kotlin.math.atan2(gy, gx).toFloat())
                    }
                }
            }
            return tiltFromGradientRadians(angles)
        } finally {
            if (small !== bitmap && !small.isRecycled) small.recycle()
        }
    }

    internal fun CameraViewModel.lumaAt(b: Bitmap, x: Int, y: Int): Float {
        if (b.isRecycled || x < 0 || y < 0 || x >= b.width || y >= b.height) return 128f
        val c = b.getPixel(x, y)
        return 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
    }

    internal suspend fun CameraViewModel.renderStudioExport(ratioOverride: Float? = null): Bitmap? = withContext(Dispatchers.IO) {
        val cur = _state.value
        val ctx = getApplication<Application>()
        val originalPath = cur.studioOriginalPath
        val stateOriginal = cur.studioOriginalBitmap
        val candidates = StudioExportPolicy.candidates(
            hasOriginalFile = originalPath != null && File(originalPath).exists(),
            hasSourceUri = cur.studioSourceUri != null,
            hasPreviewBitmap = stateOriginal != null
        )
        var fullSource: Bitmap? = null
        for (source in candidates) {
            if (!StudioExportPolicy.isFullResolutionSource(source)) continue
            fullSource = when (source) {
                StudioExportSource.FULL_FILE -> MediaStoreHelper.loadFullBitmapFromFile(originalPath!!)
                StudioExportSource.FULL_URI -> MediaStoreHelper.loadFullBitmap(ctx, cur.studioSourceUri!!)
                StudioExportSource.PREVIEW_BITMAP -> null
            }
            if (fullSource != null) break
        }
        var usedPreviewFallback = false
        if (fullSource == null && stateOriginal != null &&
            candidates.any { !StudioExportPolicy.isFullResolutionSource(it) }
        ) {
            fullSource = stateOriginal
            usedPreviewFallback = candidates.any { StudioExportPolicy.isFullResolutionSource(it) }
        }
        val source = fullSource ?: return@withContext null
        val owned = mutableListOf<Bitmap>()
        fun track(b: Bitmap): Bitmap {
            if (b !== stateOriginal) owned.add(b)
            return b
        }
        fun cleanup(keep: Bitmap?) {
            owned.forEach { if (it !== keep && it !== stateOriginal && !it.isRecycled) it.recycle() }
        }
        try {
            var current = track(source)
            val spec = GeometrySpec(
                cropRatio = ratioOverride ?: cur.studioCropRatio,
                quarterTurns = cur.studioQuarterTurns,
                flipHorizontal = cur.studioMirror,
                verticalKeystone = cur.studioKeystone,
                rotationDegrees = cur.studioStraightenDegrees
            )
            val needsGeometry = spec.cropRatio != null || spec.quarterTurns != 0 ||
                spec.flipHorizontal || abs(spec.verticalKeystone) > 0.001f ||
                abs(spec.rotationDegrees) > 0.01f
            if (needsGeometry) {
                val geom = runCatching { GeometryEditor.apply(current, spec) }.getOrNull()
                if (geom == null) {
                    cleanup(null)
                    return@withContext null
                }
                current = track(geom)
            }
            val rendered = runCatching {
                ImageEnhancer.applyRecipe(current, cur.studioRecipe, faceCount = cur.studioFaceCount)
            }.getOrNull()
            if (rendered == null) {
                cleanup(null)
                return@withContext null
            }
            current = track(rendered)
            studioLut?.let { lut ->
                val withLut = runCatching {
                    CubeLutProcessor.apply(current, lut, cur.studioLutIntensity)
                }.getOrNull()
                if (withLut != null) current = track(withLut)
            }
            val named = runCatching { ColorProfileApplier.apply(current, cur.settings.colorProfile) }.getOrNull()
            if (named != null) current = track(named)
            if (current === stateOriginal) {
                current = track(current.copy(Bitmap.Config.ARGB_8888, true))
            }
            cleanup(current)
            if (usedPreviewFallback) {
                withContext(Dispatchers.Main) {
                    showToast("Memória insuficiente para exportar em resolução cheia; usando pré-visualização")
                }
            }
            current
        } catch (_: Throwable) {
            cleanup(null)
            null
        }
    }

    internal fun CameraViewModel.renderStudioPreview(recipe: EnhancementRecipe) {
        studioRenderJob?.cancel()
        val orig = _state.value.studioOriginalBitmap ?: return
        studioRenderJob = viewModelScope.launch(Dispatchers.IO) {
            delay(35L) // small debounce for buttery smooth sliders on Helio G99
            val snap = _state.value
            var rendered: Bitmap? = null
            var delivered = false
            try {
                val needsGeometry = snap.studioMirror || abs(snap.studioKeystone) > 0.001f ||
                    snap.studioCropRatio != null || snap.studioQuarterTurns != 0 ||
                    abs(snap.studioStraightenDegrees) > 0.01f
                val src = if (needsGeometry) {
                    runCatching {
                        GeometryEditor.apply(
                            orig,
                            GeometrySpec(
                                quarterTurns = snap.studioQuarterTurns,
                                flipHorizontal = snap.studioMirror,
                                verticalKeystone = snap.studioKeystone,
                                cropRatio = snap.studioCropRatio,
                                rotationDegrees = snap.studioStraightenDegrees
                            )
                        )
                    }.getOrDefault(orig)
                } else {
                    orig
                }
                rendered = try {
                    ImageEnhancer.applyRecipe(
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
                } finally {
                    if (src !== orig && !src.isRecycled) src.recycle()
                }
                studioLut?.let { lut ->
                    val withLut = runCatching {
                        CubeLutProcessor.apply(rendered!!, lut, snap.studioLutIntensity)
                    }.getOrNull()
                    if (withLut != null) {
                        if (withLut !== rendered) rendered!!.recycle()
                        rendered = withLut
                    }
                }
                val named = runCatching {
                    ColorProfileApplier.apply(rendered!!, snap.settings.colorProfile)
                }.getOrNull()
                if (named != null && named !== rendered) {
                    rendered!!.recycle()
                    rendered = named
                }
                val finalBitmap = rendered ?: return@launch
                val liveScore = runCatching {
                    val maxDim = maxOf(finalBitmap.width, finalBitmap.height)
                    val sample = if (maxDim > 640) {
                        val scale = 640f / maxDim
                        Bitmap.createScaledBitmap(
                            finalBitmap,
                            (finalBitmap.width * scale).roundToInt().coerceAtLeast(1),
                            (finalBitmap.height * scale).roundToInt().coerceAtLeast(1),
                            true
                        )
                    } else finalBitmap
                    try {
                        PhotoEvaluator.evaluate(sample).score
                    } finally {
                        if (sample !== finalBitmap) sample.recycle()
                    }
                }.getOrNull()
                val hist = runCatching { StudioInspector.histogram(finalBitmap) }.getOrNull()
                val exifSummary = if (_state.value.studioExif.isEmpty()) {
                    StudioInspector.exifSummary(snap.studioOriginalPath)
                } else {
                    null
                }
                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            studioEditedBitmap = finalBitmap,
                            studioLiveScore = liveScore ?: it.studioBeforeScore,
                            studioHistogram = hist,
                            studioExif = if (it.studioExif.isEmpty()) exifSummary.orEmpty() else it.studioExif
                        )
                    }
                    delivered = true
                }
            } finally {
                if (!delivered) rendered?.takeIf { !it.isRecycled }?.recycle()
            }
        }
    }

    internal fun CameraViewModel.saveStudioPhoto() {
        val cur = _state.value
        val uri = cur.studioSourceUri
        val rawPath = cur.studioOriginalPath
        val ctx = getApplication<Application>()
        val metaScene = cur.studioSceneLabel.ifBlank { "Cena" }
        val metaStyle = cur.studioPreset?.label ?: "Personalizado"
        val metaScore = cur.studioEvaluation?.score ?: cur.studioScore
        val metaDescription = MediaStoreHelper.withPortraitFxMarker(
            "camera | $metaStyle | $metaScene | score:$metaScore",
            cur.studioRecipe.portraitFx
        )
        _state.update { it.copy(isStudioWorking = true) }

        viewModelScope.launch(Dispatchers.IO) {
            val outcome = studioSaveMutex.withLock {
                runCatching {
                    val processed = renderStudioExport() ?: return@runCatching null
                    try {
                        val savedUri = MediaStoreHelper.saveBitmapToGallery(
                            context = ctx,
                            bitmap = processed,
                            displayName = MediaStoreHelper.generateFileName("EDIT"),
                            quality = cur.settings.jpegQuality,
                            exifSourcePath = rawPath,
                            exifSourceUri = uri,
                            description = metaDescription
                        ) ?: return@runCatching null
                        val thumb = Bitmap.createScaledBitmap(
                            processed,
                            180,
                            ((processed.height * 180f) / processed.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1),
                            true
                        )
                        savedUri to thumb
                    } finally {
                        processed.recycle()
                    }
                }.getOrNull()
            }

            withContext(Dispatchers.Main) {
                if (outcome != null) {
                    _state.update {
                        it.copy(
                            isStudioWorking = false,
                            lastThumbUri = outcome.first,
                            lastThumbBitmap = outcome.second,
                            lastThumbIsVideo = false,
                            studioSavedFeedback = "Cópia salva em Pictures/camera"
                        )
                    }
                } else {
                    _state.update { it.copy(isStudioWorking = false, studioSavedFeedback = "Falha ao exportar") }
                }
                hapticClick()
            }
        }
    }

    internal fun CameraViewModel.shareStudioPhoto() {
        if (_state.value.studioEditedBitmap == null) return
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val processed = renderStudioExport() ?: return@launch
            try {
                val shareUri = MediaStoreHelper.createShareUri(ctx, processed) ?: return@launch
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
            } finally {
                processed.recycle()
            }
        }
    }
