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

    internal fun CameraViewModel.openStudioFromRaw(rawPath: String, processedUri: Uri, recipeUsed: EnhancementRecipe, presetUsed: PhotoPreset?) {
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

    internal fun CameraViewModel.openStudioForUri(uri: Uri) {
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

    internal fun CameraViewModel.applyStudioAutoEnhance() {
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

    internal fun CameraViewModel.applyStudioPreset(preset: PhotoPreset) {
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

    internal fun CameraViewModel.syncHistoryFlags() {
        _state.update {
            it.copy(
                studioCanUndo = studioHistory.canUndo,
                studioCanRedo = studioHistory.canRedo,
                studioClipboardAvailable = recipeClipboard != null
            )
        }
    }

    internal fun CameraViewModel.commitStudioRecipe(recipe: EnhancementRecipe, pushHistory: Boolean = true) {
        if (pushHistory) studioHistory.push(recipe)
        _state.update { it.copy(studioRecipe = recipe, studioPreset = null, studioSavedFeedback = null) }
        syncHistoryFlags()
    }

    internal fun CameraViewModel.updateStudioRecipe(recipe: EnhancementRecipe) {
        commitStudioRecipe(recipe)
        renderStudioPreview(recipe)
    }

    internal fun CameraViewModel.undoStudioRecipe() {
        val prev = studioHistory.undo() ?: return
        _state.update { it.copy(studioRecipe = prev, studioPreset = null, studioSavedFeedback = null) }
        syncHistoryFlags()
        renderStudioPreview(prev)
    }

    internal fun CameraViewModel.redoStudioRecipe() {
        val next = studioHistory.redo() ?: return
        _state.update { it.copy(studioRecipe = next, studioPreset = null, studioSavedFeedback = null) }
        syncHistoryFlags()
        renderStudioPreview(next)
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

    internal fun CameraViewModel.loadStudioLut(uri: Uri) {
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

    internal fun CameraViewModel.clearStudioLut() {
        studioLut = null
        _state.update { it.copy(studioLutName = null) }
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
    internal fun CameraViewModel.applyStudioQuickCommand(command: String) {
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

    internal fun CameraViewModel.autoLevelStudioPhoto() {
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

    internal fun CameraViewModel.clearLeveledFile() {
        studioLeveledPath?.let { old -> runCatching { File(old).delete() } }
        studioLeveledPath = null
    }

    internal fun CameraViewModel.estimateTiltAngle(bitmap: Bitmap): Float {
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

    internal fun CameraViewModel.lumaAt(b: Bitmap, x: Int, y: Int): Float {
        if (x < 0 || y < 0 || x >= b.width || y >= b.height) return 128f
        val c = b.getPixel(x, y)
        return 0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)
    }

    internal fun CameraViewModel.renderStudioPreview(recipe: EnhancementRecipe) {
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
    internal fun CameraViewModel.scheduleStudioAutoSave() {
        studioAutoSaveJob?.cancel()
        studioAutoSaveJob = viewModelScope.launch {
            delay(2500L)
            performStudioAutoSave()
        }
    }

    internal suspend fun CameraViewModel.performStudioAutoSave() {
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
                    val lutOut = studioLut?.let { l -> runCatching { CubeLutProcessor.apply(re, l) }.getOrDefault(re) } ?: re
                    val processed = if (cur.settings.colorProfile != br.com.camera.app.processing.ColorProfile.SRGB) {
                        val p = br.com.camera.app.processing.ColorProfileApplier.apply(lutOut, cur.settings.colorProfile)
                        if (p !== lutOut) lutOut.recycle()
                        p
                    } else lutOut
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

    internal fun CameraViewModel.saveStudioPhoto() {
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

    internal fun CameraViewModel.shareStudioPhoto() {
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

