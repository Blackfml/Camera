package br.com.camera.app.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewModelScope
import br.com.camera.app.data.FavoritesImportOutcome
import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.EnhancementRecipe
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

    internal suspend fun CameraViewModel.exportFavoritesBackup(): String = settingsStore.exportFavoritesJson()

    internal suspend fun CameraViewModel.importFavoritesBackup(json: String): FavoritesImportOutcome {
        val outcome = settingsStore.importFavoritesJson(json)
        if (outcome is FavoritesImportOutcome.Imported) loadFavoriteRecipes()
        return outcome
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

    internal fun CameraViewModel.saveCurrentRecipeAsFavorite() {
        val r = _state.value.studioRecipe
        if (r == EnhancementRecipe()) {
            showToast("Ajuste algo primeiro para salvar uma receita")
            return
        }
        viewModelScope.launch {
            val name = "Receita ${System.currentTimeMillis().toString().takeLast(4)}"
            val savedName = settingsStore.saveFavoriteRecipe(name, r)
            loadFavoriteRecipes()
            showToast("Receita salva: $savedName")
        }
    }

    internal fun CameraViewModel.applyFavoriteRecipe(name: String, recipe: EnhancementRecipe) {
        _state.update { it.copy(studioRecipe = recipe, studioPreset = null, studioSavedFeedback = null) }
        renderStudioPreview(recipe)
        showToast("Aplicado: $name")
        hapticTick()
    }

    internal fun CameraViewModel.deleteFavoriteRecipe(name: String) {
        viewModelScope.launch {
            settingsStore.deleteFavoriteRecipe(name)
            loadFavoriteRecipes()
            showToast("Receita removida")
        }
    }

    private fun CameraViewModel.loadFavoriteRecipes() {
        viewModelScope.launch {
            favoriteRecipesFlow.value = settingsStore.loadFavoriteRecipes()
        }
    }

    internal fun CameraViewModel.refreshFavoriteRecipes() = loadFavoriteRecipes()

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
