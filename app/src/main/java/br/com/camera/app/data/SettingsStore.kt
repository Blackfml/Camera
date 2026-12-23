package br.com.camera.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import br.com.camera.app.model.CameraSettings
import br.com.camera.app.model.CaptureAspectRatio
import br.com.camera.app.model.GridOverlayType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "camera_settings")

class SettingsStore(private val context: Context) {

    private object Keys {
        val GRID = stringPreferencesKey("grid_overlay")
        val LEVEL = booleanPreferencesKey("show_level")
        val HISTOGRAM = booleanPreferencesKey("show_histogram")
        val SMART_AUTO_EV = booleanPreferencesKey("smart_auto_ev")
        val SMART_POST = booleanPreferencesKey("smart_post_process")
        val SAVE_ORIGINAL = booleanPreferencesKey("save_original")
        val COACHING = booleanPreferencesKey("coaching_enabled")
        val ASPECT_RATIO = stringPreferencesKey("aspect_ratio")
        val JPEG_QUALITY = intPreferencesKey("jpeg_quality")
        val AUTO_OPEN_STUDIO = booleanPreferencesKey("auto_open_studio")
        val HAPTICS = booleanPreferencesKey("haptic_feedback")
        val SHUTTER_SOUND = booleanPreferencesKey("shutter_sound")
    }

    val settingsFlow: Flow<CameraSettings> = context.settingsDataStore.data.map { prefs ->
        CameraSettings(
            gridOverlay = prefs[Keys.GRID]?.let { runCatching { GridOverlayType.valueOf(it) }.getOrNull() }
                ?: GridOverlayType.THIRDS,
            showLevel = prefs[Keys.LEVEL] ?: true,
            showHistogram = prefs[Keys.HISTOGRAM] ?: false,
            smartAutoEv = prefs[Keys.SMART_AUTO_EV] ?: true,
            smartPostProcess = prefs[Keys.SMART_POST] ?: true,
            saveOriginalToo = prefs[Keys.SAVE_ORIGINAL] ?: false,
            coachingEnabled = prefs[Keys.COACHING] ?: true,
            aspectRatio = prefs[Keys.ASPECT_RATIO]?.let { runCatching { CaptureAspectRatio.valueOf(it) }.getOrNull() }
                ?: CaptureAspectRatio.RATIO_4_3,
            jpegQuality = prefs[Keys.JPEG_QUALITY] ?: 98,
            autoOpenStudio = prefs[Keys.AUTO_OPEN_STUDIO] ?: false,
            hapticFeedback = prefs[Keys.HAPTICS] ?: true,
            shutterSound = prefs[Keys.SHUTTER_SOUND] ?: false
        )
    }

    suspend fun update(settings: CameraSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.GRID] = settings.gridOverlay.name
            prefs[Keys.LEVEL] = settings.showLevel
            prefs[Keys.HISTOGRAM] = settings.showHistogram
            prefs[Keys.SMART_AUTO_EV] = settings.smartAutoEv
            prefs[Keys.SMART_POST] = settings.smartPostProcess
            prefs[Keys.SAVE_ORIGINAL] = settings.saveOriginalToo
            prefs[Keys.COACHING] = settings.coachingEnabled
            prefs[Keys.ASPECT_RATIO] = settings.aspectRatio.name
            prefs[Keys.JPEG_QUALITY] = settings.jpegQuality
            prefs[Keys.AUTO_OPEN_STUDIO] = settings.autoOpenStudio
            prefs[Keys.HAPTICS] = settings.hapticFeedback
            prefs[Keys.SHUTTER_SOUND] = settings.shutterSound
        }
    }
}
