package br.com.camera.app.ui

import android.app.Application
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.viewModelScope
import br.com.camera.app.model.EnhancementRecipe
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

    internal fun CameraViewModel.openTipsLibrary() {
        if (_state.value.isRecording) {
            showToast("Pare a gravação antes de abrir as dicas")
            return
        }
        _state.update { it.copy(screen = AppScreen.TIPS_LIBRARY, showCoachExpanded = false) }
    }

    internal fun CameraViewModel.openCameraScreen() {
        _state.update { it.copy(screen = AppScreen.CAMERA) }
        updateHandsFree()
    }

    internal fun CameraViewModel.openVideoShortcut() {
        if (_state.value.isRecording) return
        _state.update {
            it.copy(
                screen = AppScreen.CAMERA,
                mode = br.com.camera.app.model.CameraMode.VIDEO,
                showCoachExpanded = false,
                showPresetStrip = false,
                showProSliders = false
            )
        }
        rebindCamera()
        updateHandsFree()
    }

    internal suspend fun CameraViewModel.exportFavoritesBackup(): String = settingsStore.exportFavoritesJson()

    internal suspend fun CameraViewModel.importFavoritesBackup(json: String): Int = settingsStore.importFavoritesJson(json)

    internal fun CameraViewModel.openGallery() {
        if (_state.value.isRecording) {
            showToast("Pare a gravação antes de abrir a galeria")
            return
        }
        _state.update { it.copy(screen = AppScreen.GALLERY, showCoachExpanded = false) }
    }

    internal fun CameraViewModel.saveCurrentRecipeAsFavorite() {
        val r = _state.value.studioRecipe
        if (r == EnhancementRecipe()) {
            showToast("Ajuste algo primeiro para salvar uma receita")
            return
        }
        viewModelScope.launch {
            val name = "Receita ${System.currentTimeMillis().toString().takeLast(4)}"
            settingsStore.saveFavoriteRecipe(name, r)
            loadFavoriteRecipes()
            showToast("Receita salva: $name")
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
