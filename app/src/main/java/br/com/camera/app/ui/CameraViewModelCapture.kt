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
import br.com.camera.app.processing.FipBracketMath
import br.com.camera.app.processing.FipBracketPlan
import br.com.camera.app.processing.FipEngine
import br.com.camera.app.processing.FipFrame
import br.com.camera.app.processing.ThermalGuard
import br.com.camera.app.processing.TimelapseEncoder
import br.com.camera.app.processing.HevcTranscoder
import br.com.camera.app.model.TimelapseInterval
import br.com.camera.app.camera.CameraController
import br.com.camera.app.camera.LevelSensor
import br.com.camera.app.camera.LevelState
import br.com.camera.app.camera.RawCapabilityPolicy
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
import br.com.camera.app.processing.PhotoCapturePolicy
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

    internal fun CameraViewModel.enqueueCapturedFile(
        savedFile: File,
        snapshot: CameraUiState,
        extraFiles: List<File> = emptyList(),
        liveAnalysis: LiveAnalysis = _liveAnalysis.value
    ) {
        var reserved = false
        _state.update { cur ->
            if (cur.pendingCaptures >= maxPendingCaptures) {
                cur
            } else {
                reserved = true
                cur.copy(
                    isCapturing = false,
                    isProcessing = true,
                    pendingCaptures = cur.pendingCaptures + 1,
                    pendingFipCaptures = cur.pendingFipCaptures + if (snapshot.mode == CameraMode.FIP) 1 else 0
                )
            }
        }
        if (!reserved) {
            savedFile.delete(); extraFiles.forEach { it.delete() }
            _state.update { it.copy(isCapturing = false) }
            showToast("Aguarde as fotos da fila serem otimizadas")
            return
        }
        val sent = captureQueue.trySend(
            CameraViewModel.PendingCapture(savedFile, snapshot, extraFiles, liveAnalysis)
        )
        if (sent.isFailure) {
            savedFile.delete(); extraFiles.forEach { it.delete() }
            _state.update { s ->
                val remaining = (s.pendingCaptures - 1).coerceAtLeast(0)
                s.copy(
                    isCapturing = false,
                    pendingCaptures = remaining,
                    pendingFipCaptures = (s.pendingFipCaptures - if (snapshot.mode == CameraMode.FIP) 1 else 0).coerceAtLeast(0),
                    isProcessing = remaining > 0
                )
            }
            showToast("Não foi possível enfileirar a foto")
        }
    }

    internal fun CameraViewModel.finishPendingCapture(wasFip: Boolean = false) {
        _state.update { s ->
            val remaining = (s.pendingCaptures - 1).coerceAtLeast(0)
            s.copy(
                pendingCaptures = remaining,
                pendingFipCaptures = (s.pendingFipCaptures - if (wasFip) 1 else 0).coerceAtLeast(0),
                isProcessing = remaining > 0
            )
        }
    }

    internal fun CameraViewModel.executeCapture() {
        val st = _state.value
        if (st.isTimelapseEncoding || st.isHevcEncoding) return
        val ctx = getApplication<Application>()
        val liveAnalysisAtShutter = _liveAnalysis.value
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

        val isFip = st.mode == CameraMode.FIP
        val wantNight = PhotoCapturePolicy.wantsNightMultiFrame(st.mode, st.settings.nightMultiFrameEnabled)
        val highDynamicRange = liveAnalysisAtShutter.scene == SceneType.BACKLIGHT ||
            liveAnalysisAtShutter.scene == SceneType.HARSH_SUN ||
            liveAnalysisAtShutter.scene == SceneType.SUNSET ||
            (liveAnalysisAtShutter.clippedHighlightsPct > 3.5f &&
                liveAnalysisAtShutter.crushedShadowsPct > 4f) ||
            (liveAnalysisAtShutter.clippedHighlightsPct > 8f)
        val wantHdr = PhotoCapturePolicy.wantsHdrMultiFrame(
            mode = st.mode,
            hdrPlusEnabled = st.settings.hdrPlusEnabled,
            highDynamicRange = highDynamicRange
        )
        val rawRequested = RawCapabilityPolicy.shouldRequestRaw(
            rawDngEnabled = st.settings.rawDngEnabled,
            deviceSupportsRaw = st.diagnostics.supportsRawDng,
            activeLensSupportsRaw = cameraController.activeLensSupportsRaw,
            photoMode = st.mode != CameraMode.VIDEO && !isFip
        ) && cameraController.lastBindUsedRaw
        if (st.longExposureMode != LongExposureMode.OFF && !rawRequested && !isFip) {
            captureLongExposureBurst(st, tempFile, liveAnalysisAtShutter, st.longExposureMode)
            return
        }
        val canUseMultiFrame = !st.aeAfLocked && !st.manual.focusLocked
        val extraCount = if (canUseMultiFrame && (wantNight || wantHdr) && !rawRequested) 2 else 0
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
                                "RAW_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.dng",
                                description = "camera | RAW"
                            )
                            rawFile.delete()
                            if (savedRaw != null) withContext(Dispatchers.Main) { showToast("RAW/DNG salvo em Pictures/camera/RAW") }
                        }
                    }
                    enqueueCapturedFile(savedFile, st, liveAnalysis = liveAnalysisAtShutter)
                },
                onError = { _ ->
                    rawFile.delete()
                    val jpegValid = tempFile.exists() && tempFile.length() > 0L && runCatching {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
                        bounds.outWidth > 0 && bounds.outHeight > 0
                    }.getOrDefault(false)
                    val cleared = st.settings.copy(rawDngEnabled = false)
                    viewModelScope.launch { settingsStore.update(cleared) }
                    if (jpegValid) {
                        _state.update {
                            it.copy(
                                settings = cleared,
                                isCapturing = false,
                                isCameraReady = false,
                                isProcessing = it.pendingCaptures > 0
                            )
                        }
                        showToast("RAW/DNG falhou; foto salva em JPEG")
                        enqueueCapturedFile(tempFile, st.copy(settings = cleared), liveAnalysis = liveAnalysisAtShutter)
                        rebindCamera()
                    } else {
                        tempFile.delete()
                        _state.update {
                            it.copy(
                                settings = cleared,
                                isCapturing = false,
                                isCameraReady = false,
                                isProcessing = it.pendingCaptures > 0
                            )
                        }
                        pendingRawRetryAfterBind = true
                        showToast("RAW/DNG falhou; repetindo em JPEG")
                        rebindCamera()
                    }
                }
            )
            return
        }
        if (isFip && canUseMultiFrame) {
            val plan = buildFipPlan(st, liveAnalysisAtShutter)
            val baseEv = st.manual.evIndex
            val allowBrackets = plan.frameEvIndices.size > 1
            fun restoreBaseEv() {
                cameraController.setExposureCompensationIndex(baseEv)
            }
            fun finishFipBase(savedFile: File, extras: List<File>) {
                restoreBaseEv()
                enqueueCapturedFile(savedFile, st, extras, liveAnalysisAtShutter)
            }
            fun captureFipExtras(savedFile: File, extras: MutableList<File>, frameIndex: Int) {
                if (!allowBrackets || frameIndex >= plan.frameEvIndices.size) {
                    finishFipBase(savedFile, extras.toList())
                    return
                }
                val f = File(ctx.cacheDir, "raw_fip_${System.currentTimeMillis()}_$frameIndex.jpg")
                cameraController.applyExposureCompensationAndCapture(
                    index = plan.frameEvIndices[frameIndex],
                    outputFile = f,
                    baseEvIndex = baseEv,
                    onSaved = {
                        extras += f
                        captureFipExtras(savedFile, extras, frameIndex + 1)
                    },
                    onError = {
                        f.delete()
                        if (frameIndex <= 1) {
                            finishFipBase(savedFile, emptyList())
                        } else {
                            finishFipBase(savedFile, extras.toList())
                        }
                    }
                )
            }
            cameraController.applyExposureCompensationAndCapture(
                index = plan.frameEvIndices.first(),
                outputFile = tempFile,
                baseEvIndex = baseEv,
                onSaved = { savedFile ->
                    if (allowBrackets) {
                        captureFipExtras(savedFile, mutableListOf(), 1)
                    } else {
                        finishFipBase(savedFile, emptyList())
                    }
                },
                onError = { err ->
                    tempFile.delete()
                    restoreBaseEv()
                    _state.update { it.copy(isCapturing = false, isProcessing = it.pendingCaptures > 0) }
                    showToast("Falha no FIP: ${err.localizedMessage ?: "erro"}")
                }
            )
            return
        }
        cameraController.takePhotoToFile(
            outputFile = tempFile,
            onSaved = { savedFile ->
                if (extraCount == 0) {
                    enqueueCapturedFile(savedFile, st, liveAnalysis = liveAnalysisAtShutter)
                } else {
                    val extras = mutableListOf<File>()
                    // Compute the index offset from the camera's exposure step so the
                    // highlights/shadows brackets are really ±1 EV on every device.
                    val useHdrBracket = wantHdr && !wantNight
                    val evStep = st.manual.evStep.takeIf { it > 0f } ?: (1f / 3f)
                    val evOffset = (1f / evStep).roundToInt().coerceIn(1, 12)
                    val bracket = if (useHdrBracket) listOf(-evOffset, evOffset) else listOf(0, 0)
                    val baseEv = st.manual.evIndex
                    fun restoreBaseEv() {
                        cameraController.setExposureCompensationIndex(baseEv)
                    }
                    fun finishExtraCapture() {
                        restoreBaseEv()
                        enqueueCapturedFile(savedFile, st, extras.toList(), liveAnalysisAtShutter)
                    }
                    fun captureExtra(remaining: Int) {
                        if (remaining <= 0) {
                            finishExtraCapture()
                            return
                        }
                        val index = extraCount - remaining
                        val f = File(ctx.cacheDir, "raw_bracket_${System.currentTimeMillis()}_$remaining.jpg")
                        if (useHdrBracket) {
                            cameraController.applyExposureCompensationAndCapture(
                                index = baseEv + bracket.getOrElse(index) { 0 },
                                outputFile = f,
                                baseEvIndex = baseEv,
                                onSaved = { extras += f; captureExtra(remaining - 1) },
                                onError = { f.delete(); finishExtraCapture() }
                            )
                        } else {
                            cameraController.takePhotoToFile(
                                outputFile = f,
                                onSaved = { extras += f; captureExtra(remaining - 1) },
                                onError = { f.delete(); finishExtraCapture() }
                            )
                        }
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

    internal fun CameraViewModel.captureLongExposureBurst(
        snapshot: CameraUiState,
        firstFile: File,
        liveAnalysis: LiveAnalysis,
        mode: LongExposureMode
    ) {
        val ctx = getApplication<Application>()
        val files = mutableListOf<File>()
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val durationMs = mode.durationSec * 1000L
        val maxFrames = (mode.durationSec * 2).coerceIn(2, 12)
        showToast("Capturando ${mode.label} — mantenha o aparelho firme")

        fun finish() {
            if (files.isEmpty()) {
                firstFile.delete()
                _state.update { it.copy(isCapturing = false, isProcessing = it.pendingCaptures > 0) }
                showToast("Falha na captura de longa exposição")
                return
            }
            enqueueCapturedFile(files.first(), snapshot, files.drop(1), liveAnalysis)
        }

        fun takeNext() {
            val elapsed = android.os.SystemClock.elapsedRealtime() - startedAt
            if (files.size >= maxFrames || (files.isNotEmpty() && elapsed >= durationMs)) {
                finish()
                return
            }
            val f = if (files.isEmpty()) firstFile
            else File(ctx.cacheDir, "raw_trail_${System.currentTimeMillis()}_${files.size}.jpg")
            cameraController.takePhotoToFile(
                outputFile = f,
                onSaved = { files += f; takeNext() },
                onError = { f.delete(); finish() }
            )
        }
        takeNext()
    }

    internal suspend fun CameraViewModel.processCapturedFile(
        tempFile: File,
        snapshot: CameraUiState,
        extraFiles: List<File> = emptyList(),
        liveAnalysis: LiveAnalysis = LiveAnalysis()
    ) {
            val ctx = getApplication<Application>()
            try {
                val manual = snapshot.manual
                val manualIso = manual.iso.takeIf { snapshot.mode == CameraMode.MANUAL }
                val manualShutterNs = manual.shutterSpeedNs.takeIf { snapshot.mode == CameraMode.MANUAL }
                val hasManualExposure = manualIso != null || manualShutterNs != null
                GpsExifWriter.writeManualMetadata(
                    file = tempFile,
                    iso = manualIso,
                    shutterNs = manualShutterNs,
                    kelvin = manual.kelvin,
                    focusDiopters = manual.manualFocus,
                    manualExposureProgram = hasManualExposure
                )
                if (snapshot.settings.saveLocationExif &&
                    androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    val lm = ctx.getSystemService(android.location.LocationManager::class.java)
                    val loc = runCatching { lm?.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER) ?: lm?.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER) }.getOrNull()
                    if (loc != null) GpsExifWriter.write(tempFile, loc.latitude, loc.longitude)
                }
                if (snapshot.mode != CameraMode.NORMAL && snapshot.settings.saveOriginalToo) {
                    val origName = MediaStoreHelper.generateFileName("ORIG")
                    MediaStoreHelper.saveJpegFileToGallery(ctx, tempFile, origName, "camera | Original")
                }

                val finalUri: Uri?
                val finalThumb: Bitmap?
                var portraitFallbackNoFace = false
                var appliedPortraitFx = 0

                if (snapshot.mode == CameraMode.NORMAL) {
                    val normalName = MediaStoreHelper.generateFileName("FOTO")
                    val needsGeometry = PhotoCapturePolicy.normalNeedsGeometry(
                        aspectRatio = snapshot.settings.aspectRatio,
                        isFrontCamera = snapshot.lensFacing == CameraSelector.LENS_FACING_FRONT,
                        mirrorFront = snapshot.settings.mirrorFront,
                        autoLevelCapture = snapshot.settings.autoLevelCapture,
                        rollDegrees = snapshot.level.rollDegrees
                    )
                    if (!needsGeometry) {
                        finalUri = MediaStoreHelper.saveJpegFileToGallery(ctx, tempFile, normalName)
                        finalThumb = finalUri?.let { MediaStoreHelper.loadSampledBitmap(ctx, it, 180) }
                    } else {
                        val decoded = decodeSafeForProcessing(tempFile)
                        if (decoded == null) {
                            finalUri = MediaStoreHelper.saveJpegFileToGallery(ctx, tempFile, normalName)
                            finalThumb = finalUri?.let { MediaStoreHelper.loadSampledBitmap(ctx, it, 180) }
                        } else {
                            var oriented = ImageEnhancer.applyExifOrientation(decoded, tempFile.absolutePath)
                            if (oriented !== decoded) decoded.recycle()
                            if (snapshot.lensFacing == CameraSelector.LENS_FACING_FRONT && snapshot.settings.mirrorFront) {
                                val prev = oriented
                                oriented = ImageEnhancer.mirrorHorizontal(oriented)
                                if (oriented !== prev) prev.recycle()
                            }
                            if (snapshot.settings.autoLevelCapture &&
                                abs(snapshot.level.rollDegrees) >= PhotoCapturePolicy.AUTO_LEVEL_MIN_ROLL_DEGREES
                            ) {
                                val roll = snapshot.level.rollDegrees.coerceIn(-30f, 30f)
                                val prev = oriented
                                oriented = ImageEnhancer.rotateDegrees(oriented, -roll)
                                if (oriented !== prev) prev.recycle()
                            }
                            val cropped = ImageEnhancer.cropToAspectRatio(oriented, snapshot.settings.aspectRatio)
                            if (cropped !== oriented) oriented.recycle()
                            val savedBitmap = cropped
                            val uri = MediaStoreHelper.saveBitmapToGallery(
                                context = ctx,
                                bitmap = savedBitmap,
                                displayName = normalName,
                                quality = snapshot.settings.jpegQuality,
                                exifSourcePath = tempFile.absolutePath,
                                description = "camera"
                            )
                            finalUri = uri
                            finalThumb = if (uri != null) {
                                Bitmap.createScaledBitmap(
                                    savedBitmap,
                                    180,
                                    ((savedBitmap.height * 180f) / savedBitmap.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1),
                                    true
                                )
                            } else null
                            if (savedBitmap !== finalThumb) savedBitmap.recycle()
                        }
                    }
                    lastOriginalPath = null
                    lastOriginalForUri = null
                    lastCaptureRecipe = EnhancementRecipe()
                    lastCapturePreset = null
                } else {
                    // Decode safely (caps huge unexpected bitmaps to keep Helio G99 super fast & OOM-free)
                    val decoded = decodeSafeForProcessing(tempFile)
                    if (decoded != null) {
                        val exifExposure = ImageEnhancer.readExifExposure(tempFile.absolutePath)
                        val exifIso = exifExposure.iso ?: manualIso
                        val exifShutterSec = exifExposure.shutterSec ?: manualShutterNs?.let { it / 1_000_000_000f }
                        val fromExtensionHdrNight = snapshot.mode == CameraMode.NIGHT ||
                            snapshot.selectedPreset == PhotoPreset.CLEAN_NIGHT
                        var oriented = ImageEnhancer.applyExifOrientation(decoded, tempFile.absolutePath)
                        if (oriented !== decoded) decoded.recycle()

                        // Mirror front camera selfies (spyglass look, like the stock camera app)
                        if (snapshot.lensFacing == CameraSelector.LENS_FACING_FRONT && snapshot.settings.mirrorFront) {
                            val prev = oriented
                            oriented = ImageEnhancer.mirrorHorizontal(oriented)
                            if (oriented !== prev) prev.recycle()
                        }

                        // Auto-Level: straighten horizon at capture using accelerometer roll
                        if (snapshot.settings.autoLevelCapture && abs(snapshot.level.rollDegrees) >= 2.2f) {
                            val roll = snapshot.level.rollDegrees.coerceIn(-30f, 30f)
                            val prev = oriented
                            oriented = ImageEnhancer.rotateDegrees(oriented, -roll)
                            if (oriented !== prev) prev.recycle()
                        }

                        // Sensor always captures 4:3 high-res; crop to the chosen output frame.
                        run {
                            val prev = oriented
                            oriented = ImageEnhancer.cropToAspectRatio(oriented, snapshot.settings.aspectRatio)
                            if (oriented !== prev) prev.recycle()
                        }

                        val isFip = snapshot.mode == CameraMode.FIP
                        var fipOriginalBase: Bitmap? = null

                        fun decodeAlignedExtra(ef: File): Bitmap? = runCatching {
                            val d = decodeSafeForProcessing(ef) ?: return@runCatching null
                            var e = ImageEnhancer.applyExifOrientation(d, ef.absolutePath)
                            if (e !== d) d.recycle()
                            if (snapshot.lensFacing == CameraSelector.LENS_FACING_FRONT && snapshot.settings.mirrorFront) {
                                val prev = e
                                e = ImageEnhancer.mirrorHorizontal(e)
                                if (e !== prev) prev.recycle()
                            }
                            if (snapshot.settings.autoLevelCapture && abs(snapshot.level.rollDegrees) >= 2.2f) {
                                val prev = e
                                e = ImageEnhancer.rotateDegrees(e, -snapshot.level.rollDegrees.coerceIn(-30f, 30f))
                                if (e !== prev) prev.recycle()
                            }
                            run {
                                val prev = e
                                e = ImageEnhancer.cropToAspectRatio(e, snapshot.settings.aspectRatio)
                                if (e !== prev) prev.recycle()
                            }
                            if (e.width == oriented.width && e.height == oriented.height) e else {
                                e.recycle(); null
                            }
                        }.getOrNull()

                        if (isFip) {
                            fipOriginalBase = oriented
                            val fipPlan = buildFipPlan(snapshot, liveAnalysis)
                            val fipStep = snapshot.manual.evStep.takeIf { it > 0f } ?: (1f / 3f)
                            val baseIdx = fipPlan.frameEvIndices.firstOrNull() ?: snapshot.manual.evIndex
                            val fipFrames = mutableListOf(FipFrame(oriented, FipBracketMath.BASE_EV))
                            for ((idx, ef) in extraFiles.withIndex()) {
                                val e = decodeAlignedExtra(ef) ?: continue
                                val frameExif = runCatching {
                                    ImageEnhancer.readExifExposure(ef.absolutePath)
                                }.getOrNull()
                                val extraIdx = fipPlan.frameEvIndices.getOrNull(idx + 1) ?: baseIdx
                                val fallbackEv = (extraIdx - baseIdx) * fipStep
                                val relEv = FipBracketMath.relativeExposureEv(
                                    baseIso = exifExposure.iso,
                                    baseShutterSec = exifExposure.shutterSec,
                                    frameIso = frameExif?.iso,
                                    frameShutterSec = frameExif?.shutterSec,
                                    fallbackEv = fallbackEv
                                )
                                fipFrames += FipFrame(e, relEv)
                            }
                            val fusedFip = withContext(Dispatchers.Default) {
                                runCatching {
                                    FipEngine.process(
                                        frames = fipFrames,
                                        style = snapshot.settings.fipStyle,
                                        iso = exifIso,
                                        shutterSec = exifShutterSec
                                    )
                                }.getOrNull()
                            }
                            if (fusedFip != null && fusedFip !== oriented) {
                                oriented = fusedFip
                            }
                            fipFrames.drop(1).forEach { it.bitmap.recycle() }
                        } else if (extraFiles.isNotEmpty()) {
                            if (snapshot.longExposureMode != LongExposureMode.OFF) {
                                if (!oriented.isMutable) {
                                    val copy = oriented.copy(Bitmap.Config.ARGB_8888, true)
                                    oriented.recycle()
                                    oriented = copy
                                }
                                val session = MultiFrameProcessor.LightTrailSession(oriented)
                                for (ef in extraFiles) {
                                    val e = decodeAlignedExtra(ef) ?: continue
                                    if (!e.isRecycled) {
                                        withContext(Dispatchers.Default) {
                                            runCatching { session.add(e) }
                                        }
                                    }
                                    if (!e.isRecycled) e.recycle()
                                }
                            } else {
                                val frames = mutableListOf(oriented)
                                for (ef in extraFiles) {
                                    val e = decodeAlignedExtra(ef) ?: continue
                                    frames += e
                                }
                                if (frames.size > 1) {
                                    val nightMode = PhotoCapturePolicy.wantsNightMultiFrame(
                                        snapshot.mode,
                                        snapshot.settings.nightMultiFrameEnabled
                                    )
                                    val fused = withContext(Dispatchers.Default) {
                                        runCatching {
                                            MultiFrameProcessor.fuse(
                                                frames,
                                                if (nightMode) MultiFrameProcessor.Mode.NIGHT
                                                else MultiFrameProcessor.Mode.HDR_PLUS
                                            )
                                        }.getOrNull()
                                    }
                                    if (fused != null && fused !== oriented) {
                                        oriented.recycle()
                                        oriented = fused
                                    }
                                    frames.drop(1).forEach { it.recycle() }
                                }
                            }
                        }

                        val smartEnabled = snapshot.settings.smartPostProcess
                        val smartTuning = smartEnabled &&
                            (snapshot.selectedPreset == PhotoPreset.AUTO_AI || snapshot.mode != CameraMode.MANUAL)
                        // Analyze the actual captured frame (not the preview stream) so Auto IA
                        // reacts to the real exposure, colour cast and scene of the saved photo.
                        val captureAnalysis = if (smartTuning) {
                            withContext(Dispatchers.Default) {
                                runCatching {
                                    ImageEnhancer.analyzeBitmap(oriented, liveAnalysis.faceCount)
                                }.getOrNull()
                            } ?: liveAnalysis
                        } else {
                            liveAnalysis
                        }
                        val computedRecipe = if (smartEnabled) {
                            ImageEnhancer.buildSmartRecipe(
                                preset = snapshot.selectedPreset,
                                analysis = captureAnalysis,
                                enableSmartSceneTuning = smartTuning,
                                appliedHardwareEv = snapshot.manual.evIndex * snapshot.manual.evStep,
                                iso = exifIso,
                                shutterSec = exifShutterSec,
                                fromExtensionHdrNight = fromExtensionHdrNight
                            )
                        } else {
                            EnhancementRecipe()
                        }
                        val baseRecipe = if (snapshot.selectedPreset == PhotoPreset.AUTO_AI &&
                            snapshot.settings.smartPostProcess
                        ) {
                            val tuned = br.com.camera.app.processing.IsoTuning.applyToRecipe(
                                noiseReduction = computedRecipe.noiseReduction,
                                sharpness = computedRecipe.sharpness,
                                iso = exifIso,
                                shutterSec = exifShutterSec,
                                fromExtensionHdrNight = fromExtensionHdrNight
                            )
                            computedRecipe.copy(
                                noiseReduction = tuned.noiseReduction,
                                sharpness = tuned.sharpness
                            )
                        } else {
                            computedRecipe
                        }
                        // Portrait mode: bake adjustable DSLR-like background blur (FX 0..16)
                        val recipe = when {
                            isFip -> snapshot.settings.fipStyle.previewRecipe()
                            smartEnabled && snapshot.mode == CameraMode.PORTRAIT && snapshot.settings.portraitFx > 0 ->
                                baseRecipe.copy(portraitFx = snapshot.settings.portraitFx)
                            else -> baseRecipe
                        }
                        portraitFallbackNoFace = false
                        appliedPortraitFx = recipe.portraitFx
                        val captureEval = withContext(Dispatchers.Default) {
                            PhotoEvaluator.evaluate(oriented, captureAnalysis)
                        }
                        var enhanced = if (isFip || recipe == EnhancementRecipe()) {
                            oriented
                        } else {
                            withContext(Dispatchers.Default) {
                                ImageEnhancer.applyRecipe(
                                    source = oriented,
                                    recipe = recipe,
                                    faceCount = captureAnalysis.faceCount,
                                    onPortraitFallback = { portraitFallbackNoFace = true },
                                    iso = exifIso,
                                    shutterSec = exifShutterSec,
                                    fromExtensionHdrNight = fromExtensionHdrNight
                                )
                            }
                        }

                        // Optional Leica/Xiaomi-style signature footer
                        if (snapshot.settings.signatureStamp) {
                            val stamped = ImageEnhancer.applySignatureStamp(
                                bitmap = enhanced,
                                sourcePath = tempFile.absolutePath,
                                sceneLabel = captureAnalysis.scene.label
                            )
                            if (stamped !== enhanced) {
                                enhanced.recycle()
                                enhanced = stamped
                            }
                        }

                        val filePrefix = if (isFip) "FIP_${snapshot.settings.fipStyle.name}" else snapshot.selectedPreset.id.uppercase()
                        val fileName = MediaStoreHelper.generateFileName(filePrefix)


                        if (snapshot.settings.colorProfile != br.com.camera.app.processing.ColorProfile.SRGB) {
                            val profiled = withContext(Dispatchers.Default) {
                                br.com.camera.app.processing.ColorProfileApplier.apply(
                                    enhanced, snapshot.settings.colorProfile
                                )
                            }
                            if (profiled !== enhanced) { enhanced.recycle(); enhanced = profiled }
                        }

                        val captureResolution = MediaStoreHelper.resolutionLabel(enhanced.width, enhanced.height)
                        finalUri = MediaStoreHelper.saveBitmapToGallery(
                            context = ctx,
                            bitmap = enhanced,
                            displayName = fileName,
                            quality = snapshot.settings.jpegQuality,
                            exifSourcePath = tempFile.absolutePath,
                            description = MediaStoreHelper.withPortraitFxMarker(
                                "camera | ${if (isFip) "FIP ${snapshot.settings.fipStyle.label}" else snapshot.selectedPreset.label} | ${captureAnalysis.scene.label} | score:${captureEval.score} | $captureResolution",
                                recipe.portraitFx
                            )
                        )

                        finalThumb = if (finalUri != null) Bitmap.createScaledBitmap(
                            enhanced,
                            180,
                            ((enhanced.height * 180f) / enhanced.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(1),
                            true
                        ) else null

                        val studioBaseRecipe = if (isFip) EnhancementRecipe() else recipe
                        runCatching {
                            cleanupOldStudioOriginals(ctx.cacheDir, _state.value.studioOriginalPath)
                            val rawKeep = File(ctx.cacheDir, "studio_original_${System.currentTimeMillis()}.jpg")
                            FileOutputStream(rawKeep).use { out ->
                                oriented.compress(Bitmap.CompressFormat.JPEG, 100, out)
                            }
                            if (rawKeep.length() > 0L) {
                                runCatching {
                                    ImageEnhancer.copyExif(
                                        tempFile.absolutePath,
                                        rawKeep.absolutePath,
                                        "camera | Original"
                                    )
                                }
                            }
                            lastOriginalPath = rawKeep.absolutePath
                            lastOriginalForUri = finalUri
                            lastCaptureRecipe = studioBaseRecipe
                            lastCapturePreset = snapshot.selectedPreset
                        }

                        if (snapshot.settings.autoOpenStudio && finalUri != null &&
                            _state.value.pendingCaptures <= 1
                        ) {
                            val eval = captureEval
                            val variations = ImageEnhancer.buildAutoVariations(captureAnalysis, recipe.portraitFx)
                            val studioOriginalSource = fipOriginalBase ?: oriented
                            val variationThumbs = withContext(Dispatchers.Default) {
                                buildVariationThumbs(oriented, variations, captureAnalysis.faceCount)
                            }
                            val originalPreview = withContext(Dispatchers.Default) {
                                downscaleForStudio(studioOriginalSource)
                            }
                            val editedPreview = withContext(Dispatchers.Default) {
                                downscaleForStudio(enhanced)
                            }
                            studioRenderJob?.cancel()
                            studioLut = null
                            cleanupOldStudioOriginals(ctx.cacheDir, lastOriginalPath)
                            resetStudioHistory(studioBaseRecipe)
                            _state.update {
                                it.copy(
                                    screen = AppScreen.STUDIO,
                                    isStudioWorking = false,
                                    studioOriginalBitmap = originalPreview,
                                    studioEditedBitmap = editedPreview,
                                    studioRecipe = studioBaseRecipe,
                                    studioPreset = snapshot.selectedPreset,
                                    studioAutoBaseRecipe = if (snapshot.selectedPreset == PhotoPreset.AUTO_AI) studioBaseRecipe else null,
                                    studioAutoIntensity = if (snapshot.selectedPreset == PhotoPreset.AUTO_AI) 1f else 0f,
                                    studioWbPicking = false,
                                    studioEvaluation = eval,
                                    studioVariations = variations,
                                    studioVariationThumbs = variationThumbs,
                                    studioSourceUri = finalUri,
                                    studioOriginalPath = lastOriginalPath,
                                    studioSavedFeedback = "Foto salva em Pictures/camera",
                                    studioSceneLabel = captureAnalysis.scene.label,
                                    studioResolution = MediaStoreHelper.resolutionLabel(enhanced.width, enhanced.height),
                                    studioScore = eval.score,
                                    studioBeforeScore = eval.score,
                                    studioLiveScore = eval.score,
                                    studioFaceCount = captureAnalysis.faceCount,
                                    studioCropRatio = null,
                                    studioKeystone = 0f,
                                    studioMirror = false,
                                    studioQuarterTurns = 0,
                                    studioStraightenDegrees = 0f,
                                    studioLutName = null,
                                    studioHistogram = null,
                                    studioExif = emptyList()
                                )
                            }
                        }
                        if (enhanced !== oriented) enhanced.recycle()
                        oriented.recycle()
                        fipOriginalBase?.takeIf { it !== oriented && it !== enhanced }?.recycle()
                    } else {
                        finalUri = MediaStoreHelper.saveJpegFileToGallery(
                            ctx,
                            tempFile,
                            MediaStoreHelper.generateFileName(),
                            "camera | ${snapshot.selectedPreset.label}"
                        )
                        finalThumb = null
                        lastOriginalPath = null
                        lastOriginalForUri = null
                        lastCaptureRecipe = EnhancementRecipe()
                        lastCapturePreset = null
                    }
                }

                withContext(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            lastThumbUri = finalUri ?: it.lastThumbUri,
                            lastThumbBitmap = finalThumb ?: it.lastThumbBitmap,
                            lastThumbIsVideo = false
                        )
                    }
                    if (finalUri == null && _state.value.pendingCaptures <= 1) {
                        showToast(if (snapshot.mode == CameraMode.NORMAL) "Falha ao salvar a foto" else "Falha ao salvar em Pictures/camera")
                    } else if (snapshot.mode == CameraMode.NORMAL) {
                        if (_state.value.pendingCaptures <= 1 && finalUri != null) {
                            showToast("Salva em Pictures/camera")
                        }
                    } else if (!snapshot.settings.autoOpenStudio && _state.value.pendingCaptures <= 1) {
                        if (snapshot.mode == CameraMode.PORTRAIT && appliedPortraitFx > 0 && portraitFallbackNoFace) {
                            showToast("Retrato salvo, mas sem rosto detectado — fundo não desfocado")
                        } else {
                            val extra = if (snapshot.settings.smartPostProcess) {
                                if (snapshot.mode == CameraMode.FIP) " • FIP ${snapshot.settings.fipStyle.label}"
                                else " • ${snapshot.selectedPreset.label}"
                            } else ""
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
                extraFiles.forEach { it.delete() }
            }
    }

    private fun buildFipPlan(st: CameraUiState, analysis: LiveAnalysis): FipBracketPlan =
        FipBracketMath.plan(
            baseEvIndex = st.manual.evIndex,
            evStep = st.manual.evStep.takeIf { it > 0f } ?: (1f / 3f),
            meanLuma = analysis.meanLuma,
            crushedShadowsPct = analysis.crushedShadowsPct,
            scene = analysis.scene,
            clippedHighlightsPct = analysis.clippedHighlightsPct,
            minEvIndex = st.manual.evMinIndex,
            maxEvIndex = st.manual.evMaxIndex
        )

    internal fun decodeSafeForProcessing(file: File, maxDimension: Int = 4800): Bitmap? {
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

    internal fun downscaleForStudio(source: Bitmap, maxDim: Int = 1440): Bitmap {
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
