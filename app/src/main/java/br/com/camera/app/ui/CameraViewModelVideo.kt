package br.com.camera.app.ui

import android.Manifest
import android.app.Application
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

    // === VIDEO RECORDING ===

    internal fun CameraViewModel.cycleVideoQuality() {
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

    internal fun CameraViewModel.setVideoQuality(quality: VideoQuality) {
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

    internal fun CameraViewModel.cycleVideoFps() {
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

    internal fun CameraViewModel.setVideoFps(fps: Int) {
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
        showToast(
            "Vídeo: ${_state.value.videoQuality.shortLabel} @ ${chosen} fps" +
                if (chosen >= 60) " (sem estabilização eletrônica)" else ""
        )
    }

    internal fun CameraViewModel.cycleVideoStabilization() {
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

    internal fun CameraViewModel.toggleVideoMute() {
        val cur = _state.value
        if (cur.isRecording) {
            showToast("Pare a gravação para alterar o áudio")
            return
        }
        val next = !cur.settings.videoMuted
        updateSettings(cur.settings.copy(videoMuted = next))
        showToast(if (next) "Vídeo sem áudio (mudo)" else "Vídeo com áudio")
    }

    internal fun CameraViewModel.cycleTorchStrength() {
        val cur = _state.value
        val next = if (cur.settings.torchStrengthLevel >= 3) 1 else cur.settings.torchStrengthLevel + 1
        updateSettings(cur.settings.copy(torchStrengthLevel = next))
        _state.update { it.copy(torchStrengthLevel = next) }
        cameraController.setTorchStrength(next)
        val label = when (next) { 1 -> "Baixa"; 2 -> "Média"; else -> "Alta" }
        showToast("Intensidade da tocha: $label")
    }

    internal fun CameraViewModel.toggleAeAfLock() {
        val cur = _state.value
        val lock = !cur.aeAfLocked
        if (lock) {
            val pv = activePreviewView
            if (pv == null || !cur.isCameraReady || pv.width <= 0 || pv.height <= 0) {
                showToast("Câmera ainda não está pronta para travar AE/AF")
                return
            }
            // CameraX locks AF, AE and AWB on the metering point until explicitly cancelled.
            cameraController.tapToFocus(pv, pv.width / 2f, pv.height / 2f, lockFocus = true)
        } else {
            cameraController.cancelFocusLock()
        }
        _state.update { it.copy(aeAfLocked = lock, manual = it.manual.copy(focusLocked = lock)) }
        hapticTick()
        showToast(if (lock) "AE/AF/AWB travados no centro" else "AE/AF automáticos")
    }

    internal fun CameraViewModel.captureVideoSnapshot() {
        val cur = _state.value
        if (cur.isTimelapseActive) {
            showToast("Foto rápida indisponível durante timelapse")
            return
        }
        if (!cur.isRecording || cur.isRecordingPaused) {
            showToast("Inicie a gravação para capturar foto")
            return
        }
        val ctx = getApplication<Application>()
        val file = File(ctx.cacheDir, "snapshot_${System.currentTimeMillis()}.jpg")
        val description = "camera | Vídeo | Snapshot"
        cameraController.takeVideoSnapshot(file) { ok ->
            if (!ok) {
                file.delete()
                showToast("Não foi possível capturar a foto")
                return@takeVideoSnapshot
            }
            viewModelScope.launch(Dispatchers.IO) {
                val saved = try {
                    runCatching {
                        MediaStoreHelper.writeSnapshotMetadata(ctx, file, description, cur.settings.saveLocationExif)
                        val mirror = cur.lensFacing == CameraSelector.LENS_FACING_FRONT && !cur.settings.mirrorFront
                        if (mirror) {
                            val bmp = MediaStoreHelper.loadSampledBitmapFromFile(file.absolutePath, maxDim = 4096)
                            if (bmp != null) {
                                val mirrored = ImageEnhancer.mirrorHorizontal(bmp)
                                if (mirrored !== bmp) bmp.recycle()
                                val u = MediaStoreHelper.saveBitmapToGallery(
                                    context = ctx,
                                    bitmap = mirrored,
                                    displayName = MediaStoreHelper.generateFileName("VIDEO_SNAP"),
                                    quality = cur.settings.jpegQuality,
                                    exifSourcePath = file.absolutePath,
                                    description = description
                                )
                                mirrored.recycle()
                                u
                            } else MediaStoreHelper.saveJpegFileToGallery(
                                ctx,
                                file,
                                MediaStoreHelper.generateFileName("VIDEO_SNAP"),
                                description
                            )
                        } else {
                            MediaStoreHelper.saveJpegFileToGallery(
                                ctx,
                                file,
                                MediaStoreHelper.generateFileName("VIDEO_SNAP"),
                                description
                            )
                        }
                    }.getOrNull()
                } finally {
                    file.delete()
                }
                withContext(Dispatchers.Main) {
                    if (saved != null) {
                        showToast("Foto rápida salva em Pictures/camera")
                        hapticTick()
                    } else showToast("Falha ao salvar foto do vídeo")
                }
            }
        }
    }

    internal fun CameraViewModel.registerAudioDeviceMonitor() {
        if (externalMicCallback != null) return
        runCatching {
            val am = getApplication<Application>().getSystemService(AudioManager::class.java) ?: return
            val callback = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    detectExternalMic()
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    detectExternalMic()
                }
            }
            am.registerAudioDeviceCallback(callback, null)
            externalMicCallback = callback
        }
    }

    internal fun CameraViewModel.unregisterAudioDeviceMonitor() {
        val callback = externalMicCallback ?: return
        externalMicCallback = null
        runCatching {
            getApplication<Application>().getSystemService(AudioManager::class.java)
                ?.unregisterAudioDeviceCallback(callback)
        }
    }

    internal fun CameraViewModel.detectExternalMic() {
        runCatching {
            val am = getApplication<Application>().getSystemService(AudioManager::class.java)
            val external = am?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.firstOrNull { d ->
                d.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    d.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    d.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    d.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && d.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            }
            externalMicDevice = external
            val wasBluetooth = externalMicIsBluetooth
            val isBluetooth = external != null && (
                external.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        external.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
                )
            externalMicIsBluetooth = isBluetooth
            val name = external?.productName?.toString()?.takeIf { it.isNotBlank() }
            if (_state.value.externalMicName != name) {
                _state.update { it.copy(externalMicName = name) }
            }
            // Recorder audio source is fixed at bind time. Rebind video only when the
            // external input class changed between Bluetooth SCO and wired/USB/default.
            if (wasBluetooth != isBluetooth) {
                val st = _state.value
                if (st.mode == CameraMode.VIDEO && !st.isRecording && !st.isCapturing && activePreviewView != null) {
                    rebindCamera()
                }
            }
        }
    }

    internal fun CameraViewModel.configureExternalMicRoute() {
        if (!externalMicIsBluetooth) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return
        runCatching {
            val am = getApplication<Application>().getSystemService(AudioManager::class.java) ?: return
            @Suppress("DEPRECATION")
            am.startBluetoothSco()
            externalMicRouteActive = true
        }
    }

    internal fun CameraViewModel.releaseExternalMicRoute() {
        if (!externalMicRouteActive) return
        externalMicRouteActive = false
        runCatching {
            val am = getApplication<Application>().getSystemService(AudioManager::class.java) ?: return
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION")
                am.stopBluetoothSco()
            }
        }
    }

    private fun CameraViewModel.isHighThermalLoad(st: CameraUiState): Boolean =
        st.mode == CameraMode.VIDEO && (st.videoFps >= 60 || st.videoQuality == VideoQuality.UHD)

    internal fun CameraViewModel.beginThermalMonitoring() {
        thermalMonitorJob?.cancel()
        thermalHysteresis.reset()
        thermalMonitorJob = viewModelScope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(5000L)
                val st = _state.value
                if (!st.isRecording && !st.isTimelapseEncoding) break
                val pm = getApplication<Application>().getSystemService(PowerManager::class.java)
                val status = thermalHysteresis.offer(ThermalGuard.status(pm))
                val warning = ThermalGuard.message(status)
                if (status >= ThermalGuard.LEVEL_MODERATE) {
                    if (warning != null && warning != lastThermalWarning) {
                        lastThermalWarning = warning
                        _state.update { it.copy(thermalWarning = warning) }
                        withContext(Dispatchers.Main) { showToast(warning) }
                    }
                    if (ThermalGuard.requiresAbort(status) && st.isRecording && !st.isTimelapseActive &&
                        !st.isRecordingPaused && isHighThermalLoad(st)
                    ) {
                        pendingThermalDowngrade = true
                        videoStopRequested = true
                        withContext(Dispatchers.Main) { cameraController.stopRecording() }
                    }
                } else if (st.thermalWarning != null) {
                    lastThermalWarning = null
                    _state.update { it.copy(thermalWarning = null) }
                }
            }
        }
    }

    internal fun CameraViewModel.applyPendingThermalDowngradeIfNeeded() {
        if (!pendingThermalDowngrade) return
        pendingThermalDowngrade = false
        val st = _state.value
        val newFps = if (st.videoFps >= 60) 30 else st.videoFps
        val newQuality = if (st.videoQuality == VideoQuality.UHD) VideoQuality.FHD else st.videoQuality
        if (newFps == st.videoFps && newQuality == st.videoQuality) return
        val updated = st.settings.copy(videoFps = newFps)
        _state.update {
            it.copy(
                videoFps = newFps,
                videoQuality = newQuality,
                settings = updated,
                thermalWarning = ThermalGuard.message(ThermalGuard.LEVEL_MODERATE)
            )
        }
        viewModelScope.launch { settingsStore.update(updated) }
        showToast("Proteção térmica: vídeo ajustado para ${newQuality.shortLabel} @ ${newFps} fps")
        if (_state.value.mode == CameraMode.VIDEO && _state.value.screen == AppScreen.CAMERA &&
            _state.value.isCameraReady && !_state.value.isRecording
        ) {
            rebindCamera()
        }
    }

    internal fun CameraViewModel.setVideoCodec(codec: VideoCodec) {
        val cur = _state.value
        if (cur.isRecording || cur.isTimelapseEncoding || cur.isHevcEncoding) {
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

    internal fun CameraViewModel.cycleTimelapseInterval() {
        val cur = _state.value
        if (cur.isRecording || cur.isTimelapseEncoding || cur.isHevcEncoding) { showToast("Pare a gravação primeiro"); return }
        val entries = TimelapseInterval.entries
        val next = entries[(entries.indexOf(cur.timelapseInterval) + 1) % entries.size]
        _state.update { it.copy(timelapseInterval = next) }
        showToast(if (next == TimelapseInterval.OFF) "Timelapse desligado" else "Timelapse: 1 foto a cada ${next.seconds}s")
    }

    internal fun CameraViewModel.startTimelapseRecording() {
        val st = _state.value
        if (st.isRecording || st.isTimelapseEncoding || st.isHevcEncoding || st.timelapseInterval == TimelapseInterval.OFF) return
        if (st.mode != CameraMode.VIDEO) {
            showToast("Timelapse disponível apenas no modo vídeo")
            return
        }
        val ctx = getApplication<Application>()
        val dir = File(ctx.cacheDir, "timelapse_${System.currentTimeMillis()}").apply { mkdirs() }
        timelapseFramesDir = dir
        timelapseActive = true
        _state.update { it.copy(isRecording = true, isRecordingPaused = false, recordingDurationMs = 0L, isTimelapseActive = true, thermalWarning = null) }
        val start = System.currentTimeMillis()
        val intervalMs = st.timelapseInterval.seconds * 1000L
        timelapseJob = viewModelScope.launch(Dispatchers.IO) {
            var idx = 0
            var pausedTotalMs = 0L
            var pauseStartedAt = 0L
            while (isActive && timelapseActive) {
                if (_state.value.isRecordingPaused) {
                    if (pauseStartedAt == 0L) pauseStartedAt = System.currentTimeMillis()
                    delay(120L)
                    continue
                }
                if (pauseStartedAt != 0L) {
                    pausedTotalMs += System.currentTimeMillis() - pauseStartedAt
                    pauseStartedAt = 0L
                }
                val raw = File(dir, "raw_${idx}_${System.currentTimeMillis()}.jpg")
                val got = kotlinx.coroutines.CompletableDeferred<Boolean>()
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    cameraController.takePreviewFrameToFile(raw) { got.complete(it) }
                }
                val ok = runCatching { got.await() }.getOrDefault(false)
                if (!ok) {
                    raw.delete()
                    break
                }
                if (ok) {
                    runCatching {
                        val bounds = android.graphics.BitmapFactory.Options().apply {
                            inJustDecodeBounds = true
                        }
                        android.graphics.BitmapFactory.decodeFile(raw.absolutePath, bounds)
                        var sample = 1
                        val minSide = minOf(bounds.outWidth, bounds.outHeight)
                        while (minSide > 0 && minSide / (sample * 2) >= 960) sample *= 2
                        val opts = android.graphics.BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                        val rawBmp = android.graphics.BitmapFactory.decodeFile(raw.absolutePath, opts)
                        if (rawBmp != null) {
                            val bmp = ImageEnhancer.applyExifOrientation(rawBmp, raw.absolutePath)
                            try {
                                val w = 1280; val h = 720
                                val scaled = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                val c = android.graphics.Canvas(scaled)
                                c.drawColor(android.graphics.Color.BLACK)
                                val sc = maxOf(w.toFloat() / bmp.width, h.toFloat() / bmp.height)
                                val dw = (bmp.width * sc).toInt(); val dh = (bmp.height * sc).toInt()
                                c.drawBitmap(bmp, null, android.graphics.Rect((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                                java.io.FileOutputStream(File(dir, "frame_${idx.toString().padStart(5, '0')}.jpg")).use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, 90, out) }
                                scaled.recycle()
                            } finally {
                                if (bmp !== rawBmp) rawBmp.recycle()
                                bmp.recycle()
                            }
                        }
                    }
                    raw.delete()
                    idx++
                    val elapsed = (System.currentTimeMillis() - start - pausedTotalMs).coerceAtLeast(0L)
                    _state.update { it.copy(recordingDurationMs = elapsed) }
                }
                val spent = System.currentTimeMillis() - (start + idx * intervalMs + pausedTotalMs)
                if (spent < intervalMs) delay(intervalMs - spent)
            }
            if (isActive && timelapseActive) {
                timelapseActive = false
                _state.update {
                    it.copy(
                        isRecording = false,
                        isTimelapseActive = false,
                        isRecordingPaused = false
                    )
                }
                withContext(Dispatchers.Main) {
                    showToast("Falha ao capturar quadro do timelapse")
                    updateHandsFree()
                }
            }
        }
        beginThermalMonitoring()
        showToast("Timelapse iniciado (${st.timelapseInterval.label}) — toque para parar")
        updateHandsFree()
        hapticTick()
    }

    internal fun CameraViewModel.stopTimelapseRecording() {
        if (!timelapseActive) return
        timelapseActive = false
        timelapseJob?.cancel(); timelapseJob = null
        _state.update { it.copy(isRecording = false, isTimelapseActive = false, isRecordingPaused = false) }
        updateHandsFree()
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
                    val resolver = ctx.contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, "TIMELAPSE_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4")
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/camera")
                            put(MediaStore.Video.Media.IS_PENDING, 1)
                        }
                    }
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
                    try {
                        val output = resolver.openOutputStream(uri) ?: error("openOutputStream retornou null")
                        output.use { out -> tmp.inputStream().use { it.copyTo(out) } }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val pending = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                            if (resolver.update(uri, pending, null, null) <= 0) error("Falha ao finalizar mídia")
                        }
                    } catch (t: Throwable) {
                        runCatching { resolver.delete(uri, null, null) }
                        throw t
                    }
                    _state.update { it.copy(lastThumbUri = uri, lastThumbIsVideo = true) }
                    true
                }.getOrDefault(false).also { tmp.delete() }
            }
            dir.deleteRecursively(); timelapseFramesDir = null
            withContext(Dispatchers.Main) {
                thermalMonitorJob?.cancel()
                thermalMonitorJob = null
                _state.update { it.copy(isTimelapseEncoding = false, recordingDurationMs = 0L) }
                showToast(if (ok) "Timelapse salvo em Movies/camera (${frames.size} quadros)" else "Falha ao codificar timelapse")
                if (ok) hapticTick()
            }
        }
    }

    internal fun CameraViewModel.startVideoRecording() {
        startVideoRecordingInternal(isRetry = false)
    }

    internal fun CameraViewModel.stopVideoRecording() {
        videoStopRequested = true
        cameraController.stopRecording()
    }

    internal fun CameraViewModel.startVideoRecordingInternal(isRetry: Boolean) {
        val ctx = getApplication<Application>()
        val st = _state.value
        if (st.mode != CameraMode.VIDEO || st.isRecording || st.isCapturing ||
            st.isTimelapseEncoding || st.isHevcEncoding
        ) return
        videoStopRequested = false
        if (!isRetry) {
            videoRetryJob?.cancel()
            videoRetryAttempt = 0
            pendingThermalDowngrade = false
        }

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

        val thermal = ThermalGuard.status(runCatching { ctx.getSystemService(PowerManager::class.java) }.getOrNull())
        if (thermal >= ThermalGuard.LEVEL_SEVERE && isHighThermalLoad(st)) {
            val warning = ThermalGuard.message(thermal) ?: "Aparelho muito quente: use 30fps/FHD"
            _state.update { it.copy(thermalWarning = warning) }
            showToast("Aparelho muito quente: use 30fps/FHD antes de gravar")
            return
        }
        if (thermal >= ThermalGuard.LEVEL_MODERATE) {
            val warning = ThermalGuard.message(thermal) ?: "Aparelho aquecendo: reduza para 30fps/FHD se continuar"
            _state.update { it.copy(thermalWarning = warning) }
            if (isRetry && isHighThermalLoad(st)) {
                pendingThermalDowngrade = true
                applyPendingThermalDowngradeIfNeeded()
                return
            }
            showToast(warning)
        } else {
            lastThermalWarning = null
            _state.update { it.copy(thermalWarning = null) }
        }
        detectExternalMic()
        configureExternalMicRoute()
        stopHandsFreeListeners()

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
            videoStatusUiGate.reset()
            _state.update {
                it.copy(
                    isRecording = true,
                    isRecordingPaused = false,
                    recordingDurationMs = 0L
                )
            }
            beginThermalMonitoring()
            hapticClick()
            if (isRetry) {
                showToast("Gravação reiniciada após falha")
            } else if (!withAudio && !st.settings.videoMuted) {
                showToast("Gravando sem áudio (permissão de microfone negada)")
            } else if (withAudio && _state.value.externalMicName != null) {
                showToast("Microfone externo: ${_state.value.externalMicName}")
            }
            updateHandsFree()
        } else {
            releaseExternalMicRoute()
            showToast("Não foi possível iniciar a gravação")
            updateHandsFree()
        }
    }

    internal fun CameraViewModel.handleVideoEvent(event: VideoRecordEvent) {
        when (event) {
            is VideoRecordEvent.Start -> {
                videoStatusUiGate.reset()
                _state.update {
                    it.copy(isRecording = true, isRecordingPaused = false, recordingDurationMs = 0L)
                }
                stopHandsFreeListeners()
            }
            is VideoRecordEvent.Status -> {
                val stats = event.recordingStats
                val audioStats = stats.audioStats
                val hasAudio = audioStats.hasAudio()
                val amplitude = if (hasAudio) audioStats.audioAmplitude else 0.0
                val db = if (hasAudio && amplitude > 0.0) {
                    (20.0 * log10(amplitude)).toFloat().coerceIn(-60f, 0f)
                } else -90f
                val update = videoStatusUiGate.offer(
                    nowMs = System.currentTimeMillis(),
                    recordedDurationNanos = stats.recordedDurationNanos,
                    audioActive = hasAudio,
                    audioDb = db
                ) ?: return
                _state.update {
                    it.copy(
                        isRecording = true,
                        recordingDurationMs = update.elapsedMs,
                        videoAudioActive = update.audioActive,
                        videoAudioDb = update.audioDb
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
                videoStatusUiGate.reset()
                cameraController.setTargetRotation(surfaceRotationForOrientationDegrees(_state.value.deviceOrientationDegrees))
                val stopRequested = videoStopRequested
                videoStopRequested = false
                thermalMonitorJob?.cancel()
                thermalMonitorJob = null
                releaseExternalMicRoute()
                _state.update {
                    it.copy(
                        isRecording = false,
                        isRecordingPaused = false,
                        recordingDurationMs = 0L,
                        videoAudioActive = false,
                        videoAudioDb = -90f
                    )
                }
                updateHandsFree()
                val finalOutputUri = event.outputResults.outputUri
                if (finalOutputUri != Uri.EMPTY) {
                    cameraController.logRecordedVideoFps(finalOutputUri)
                }
                if (event.hasError()) {
                    val retryable = event.error == VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE ||
                        event.error == VideoRecordEvent.Finalize.ERROR_ENCODING_FAILED ||
                        event.error == VideoRecordEvent.Finalize.ERROR_RECORDER_ERROR ||
                        event.error == VideoRecordEvent.Finalize.ERROR_UNKNOWN
                    if (!stopRequested && retryable && videoRetryAttempt < 1) {
                        videoRetryAttempt++
                        val pm = runCatching {
                            getApplication<Application>().getSystemService(PowerManager::class.java)
                        }.getOrNull()
                        if (ThermalGuard.status(pm) >= ThermalGuard.LEVEL_MODERATE &&
                            isHighThermalLoad(_state.value)
                        ) {
                            pendingThermalDowngrade = true
                        }
                        applyPendingThermalDowngradeIfNeeded()
                        showToast("Falha na gravação; tentando novamente…")
                        videoRetryJob?.cancel()
                        videoRetryJob = viewModelScope.launch {
                            delay(900L)
                            val cur = _state.value
                            if (cur.mode == CameraMode.VIDEO && cur.screen == AppScreen.CAMERA &&
                                !cur.isRecording && !cur.isCapturing && !cur.isTimelapseActive
                            ) {
                                startVideoRecordingInternal(isRetry = true)
                            }
                        }
                        return
                    }
                    videoRetryAttempt = 0
                    applyPendingThermalDowngradeIfNeeded()
                    val msg = when (event.error) {
                        VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE -> "Sem espaço para gravar o vídeo"
                        VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED -> "Limite de tamanho do vídeo atingido"
                        VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA -> "Gravação cancelada"
                        VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE -> "Gravação interrompida"
                        VideoRecordEvent.Finalize.ERROR_ENCODING_FAILED -> "Falha ao codificar o vídeo"
                        VideoRecordEvent.Finalize.ERROR_RECORDER_ERROR -> "Erro do gravador de vídeo"
                        VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED -> "Limite de duração do vídeo atingido"
                        else -> "Erro ao gravar vídeo (${event.error})"
                    }
                    showToast(msg)
                } else {
                    videoRetryAttempt = 0
                    applyPendingThermalDowngradeIfNeeded()
                    val uri = finalOutputUri
                    if (uri != Uri.EMPTY) {
                        val useHevc = _state.value.videoCodec == VideoCodec.HEVC && cameraController.isHevcEncoderAvailable()
                        if (useHevc) {
                            _state.update { it.copy(isHevcEncoding = true) }
                            showToast("Convertendo vídeo para H.265/HEVC…")
                        } else {
                            showToast("Vídeo salvo em Movies/camera (Filmes)")
                        }
                        hapticTick()
                        viewModelScope.launch(Dispatchers.IO) {
                            try {
                                val finalUri = if (useHevc) {
                                    val converted = runCatching {
                                        HevcTranscoder.transcodeToGallery(
                                            getApplication(),
                                            uri,
                                            "VID_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}_HEVC.mp4"
                                        )
                                    }.getOrNull()
                                    if (converted != null) {
                                        val removed = runCatching {
                                            getApplication<Application>().contentResolver.delete(uri, null, null) > 0
                                        }.getOrDefault(false)
                                        withContext(Dispatchers.Main) {
                                            showToast(
                                                if (removed) "Vídeo HEVC salvo em Movies/camera"
                                                else "HEVC salvo; não foi possível remover o H.264 original"
                                            )
                                        }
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
                            } finally {
                                if (useHevc) {
                                    _state.update { it.copy(isHevcEncoding = false) }
                                }
                            }
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    internal fun CameraViewModel.toggleVideoPause() {
        val cur = _state.value
        if (!cur.isRecording || cur.mode != CameraMode.VIDEO) return
        if (cur.isTimelapseActive) {
            val paused = !cur.isRecordingPaused
            _state.update { it.copy(isRecordingPaused = paused) }
            showToast(if (paused) "Timelapse pausado" else "Timelapse retomado")
            hapticTick()
            return
        }
        if (cur.isRecordingPaused) {
            cameraController.resumeRecording()
        } else {
            cameraController.pauseRecording()
        }
        hapticTick()
    }

