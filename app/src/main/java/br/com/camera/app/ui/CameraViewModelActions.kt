package br.com.camera.app.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewModelScope
import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.PresetExportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

    internal fun CameraViewModel.cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        if (_state.value.countdownRemaining != 0) {
            _state.update { it.copy(countdownRemaining = 0) }
        }
    }

    internal fun CameraViewModel.openTipsLibrary() {
        if (_state.value.isRecording) {
            showToast("Pare a gravação antes de abrir as dicas")
            return
        }
        cancelCountdown()
        _state.update { it.copy(screen = AppScreen.TIPS_LIBRARY, showCoachExpanded = false) }
        updateHandsFree()
    }

    internal fun CameraViewModel.openCameraScreen() {
        _state.update { it.copy(screen = AppScreen.CAMERA) }
        updateHandsFree()
    }

    internal fun CameraViewModel.openVideoShortcut() {
        val cur = _state.value
        val hasCameraPermission = ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        when (videoShortcutBlock(
            hasCameraPermission = hasCameraPermission,
            isRecording = cur.isRecording,
            isTimelapseActive = cur.isTimelapseActive,
            isTimelapseEncoding = cur.isTimelapseEncoding,
            isCapturing = cur.isCapturing,
            hasPendingCaptures = cur.pendingCaptures > 0,
            isHevcEncoding = cur.isHevcEncoding
        )) {
            VideoShortcutBlock.NO_CAMERA_PERMISSION -> {
                showToast("Permita o acesso à câmera para abrir o modo vídeo")
                return
            }
            VideoShortcutBlock.TIMELAPSE -> {
                showToast("Pare o timelapse antes de abrir o modo vídeo")
                return
            }
            VideoShortcutBlock.RECORDING -> {
                showToast("Pare a gravação antes de abrir o modo vídeo")
                return
            }
            VideoShortcutBlock.HEVC_ENCODING -> {
                showToast("Aguarde o processamento terminar")
                return
            }
            VideoShortcutBlock.CAPTURING -> {
                showToast("Aguarde a captura terminar")
                return
            }
            VideoShortcutBlock.NONE -> Unit
        }
        cancelCountdown()
        val wasOnCamera = cur.screen == AppScreen.CAMERA
        val changedMode = cur.mode != CameraMode.VIDEO
        if (changedMode) setMode(CameraMode.VIDEO)
        _state.update {
            it.copy(
                screen = AppScreen.CAMERA,
                mode = CameraMode.VIDEO,
                showCoachExpanded = false,
                showPresetStrip = false,
                showProSliders = false
            )
        }
        if (wasOnCamera && !changedMode) rebindCamera()
        updateHandsFree()
    }

    internal suspend fun CameraViewModel.exportFavoritesBackup(): String = presetRepository.exportBackupJson()

    internal suspend fun CameraViewModel.importFavoritesBackup(json: String): Int {
        val count = presetRepository.importBackupJson(json)
        refreshPresetLibrary()
        return count
    }

    internal fun CameraViewModel.openGallery() {
        if (_state.value.isRecording) {
            showToast("Pare a gravação antes de abrir a galeria")
            return
        }
        cancelCountdown()
        _state.update { it.copy(screen = AppScreen.GALLERY, showCoachExpanded = false) }
        updateHandsFree()
    }

    internal fun CameraViewModel.refreshPresetLibrary() {
        refreshPresetJob?.cancel()
        refreshPresetJob = viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { presetRepository.listPresets() }
            withContext(Dispatchers.Main) {
                result.onSuccess { list ->
                    _state.update { it.copy(presetLibrary = list) }
                    generatePresetThumbnails()
                }.onFailure { error ->
                    showToast(error.message ?: "Falha ao carregar presets")
                }
            }
        }
    }

    internal fun CameraViewModel.importPresetFromUri(uri: Uri) {
        viewModelScope.launch {
            val result = runCatching { presetRepository.importFile(uri) }
            result.onSuccess { imported ->
                refreshPresetLibrary()
                val message = if (imported.addedCount > 0) {
                    buildString {
                        append("${imported.addedCount} preset(s) importado(s)")
                        if (imported.partial) append(" · parcial")
                        imported.warnings.firstOrNull()?.let { append(" · $it") }
                    }
                } else {
                    imported.warnings.firstOrNull() ?: "Nenhum preset importado"
                }
                showToast(message.take(180))
            }.onFailure { error ->
                showToast("Falha ao importar: ${error.message ?: "arquivo inválido"}".take(180))
            }
        }
    }

    internal fun CameraViewModel.saveCurrentRecipeToLibrary(name: String) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            showToast("Informe um nome para o preset")
            return
        }
        val recipe = _state.value.studioRecipe
        val cubeText = if (studioLut != null) studioLutCubeText else null
        val lutTitle = studioLut?.title
        val lutIntensity = _state.value.studioLutIntensity
        viewModelScope.launch {
            val result = runCatching {
                presetRepository.saveRecipe(
                    name = cleanName,
                    recipe = recipe,
                    attachedCubeText = cubeText,
                    attachedLutTitle = lutTitle,
                    attachedLutIntensity = lutIntensity
                )
            }
            result.onSuccess { saved ->
                _state.update {
                    it.copy(
                        studioSavedPresetId = saved.id,
                        studioSavedFeedback = "Preset salvo: ${saved.name}"
                    )
                }
                refreshPresetLibrary()
                showToast("Preset salvo: ${saved.name}")
                hapticTick()
            }.onFailure { error ->
                showToast(error.message ?: "Falha ao salvar preset")
            }
        }
    }

    internal fun CameraViewModel.renameSavedPreset(id: String, name: String) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            showToast("Informe um nome para o preset")
            return
        }
        viewModelScope.launch {
            val result = runCatching { presetRepository.renamePreset(id, cleanName) }
            result.onSuccess { renamed ->
                refreshPresetLibrary()
                showToast("Preset renomeado: ${renamed.name}")
            }.onFailure { error ->
                showToast(error.message ?: "Falha ao renomear preset")
            }
        }
    }

    internal fun CameraViewModel.deleteSavedPreset(id: String) {
        viewModelScope.launch {
            val result = runCatching { presetRepository.deletePreset(id) }
            result.onSuccess { removed ->
                if (removed) {
                    _state.update { state ->
                        if (state.studioSavedPresetId == id) {
                            state.copy(studioSavedPresetId = null)
                        } else state
                    }
                    refreshPresetLibrary()
                    showToast("Preset excluído")
                } else {
                    showToast("Preset não encontrado")
                }
            }.onFailure { error ->
                showToast(error.message ?: "Falha ao excluir preset")
            }
        }
    }

    internal suspend fun CameraViewModel.exportSavedPresetJson(id: String): String =
        presetRepository.exportPreset(id)

    internal fun CameraViewModel.exportSavedPresetToUri(
        presetId: String,
        uri: Uri,
        format: PresetExportFormat = PresetExportFormat.JSON
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val content = when (format) {
                        PresetExportFormat.JSON -> presetRepository.exportPreset(presetId)
                        PresetExportFormat.XMP -> presetRepository.exportPresetXmp(presetId)
                        PresetExportFormat.CUBE -> presetRepository.exportPresetCube(presetId)
                    }
                    val output = getApplication<Application>().contentResolver.openOutputStream(uri)
                        ?: error("Não foi possível abrir o arquivo")
                    output.bufferedWriter().use { it.write(content) }
                }
            }
            result.onSuccess { showToast("Preset exportado (.${format.extension})") }
                .onFailure { error -> showToast("Falha ao exportar: ${error.message ?: "arquivo inválido"}".take(180)) }
        }
    }

    internal fun CameraViewModel.saveCurrentRecipeAsFavorite() {
        saveCurrentRecipeToLibrary("Receita ${System.currentTimeMillis().toString().takeLast(4)}")
    }

    internal fun CameraViewModel.consumeToast() {
        _state.update { it.copy(toastMessage = null) }
    }

    internal fun CameraViewModel.showToast(msg: String) {
        _state.update { it.copy(toastMessage = msg) }
    }

    internal fun CameraViewModel.hapticTick() {
        if (!_state.value.settings.hapticFeedback) return
        vibrate(14L, 90)
    }

    internal fun CameraViewModel.hapticClick() {
        if (!_state.value.settings.hapticFeedback) return
        vibrate(28L, 180)
    }

    internal fun CameraViewModel.vibrate(durationMs: Long, amplitude: Int) {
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
