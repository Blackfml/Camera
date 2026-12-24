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
import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.GridOverlayType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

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
        val MIRROR_FRONT = booleanPreferencesKey("mirror_front")
        val SIGNATURE_STAMP = booleanPreferencesKey("signature_stamp")
        val VOICE_COACHING = booleanPreferencesKey("voice_coaching")
        val AUTO_LEVEL_CAPTURE = booleanPreferencesKey("auto_level_capture")
        val SMART_AUTO_CAPTURE = booleanPreferencesKey("smart_auto_capture")
        val PORTRAIT_FX = intPreferencesKey("portrait_fx")
        val FAVORITE_RECIPES = stringPreferencesKey("favorite_recipes")
    }

    private data class FavoriteEntry(val name: String, val recipe: EnhancementRecipe)

    private fun serializeRecipe(r: EnhancementRecipe): String = listOf(
        r.exposureEv, r.contrast, r.highlights, r.shadows, r.saturation,
        r.vibrance, r.temperature, r.tint, r.sharpness, r.vignette,
        r.grain, r.dehaze, r.clarity, r.hueTarget, r.hueSat, r.hueLum,
        r.noiseReduction, r.portraitFx.toFloat()
    ).joinToString(",") { String.format("%.4f", it) }

    private fun deserializeRecipe(s: String): EnhancementRecipe? {
        val parts = s.split(",").mapNotNull { it.trim().toFloatOrNull() }
        if (parts.size < 16) return null
        return EnhancementRecipe(
            exposureEv = parts[0], contrast = parts[1], highlights = parts[2],
            shadows = parts[3], saturation = parts[4], vibrance = parts[5],
            temperature = parts[6], tint = parts[7], sharpness = parts[8],
            vignette = parts[9], grain = parts[10], dehaze = parts[11],
            clarity = parts[12], hueTarget = parts[13], hueSat = parts[14],
            hueLum = parts[15], noiseReduction = parts.getOrNull(16) ?: 0f,
            portraitFx = parts.getOrNull(17)?.roundToInt() ?: 0
        )
    }

    private fun serializeFavorites(entries: List<FavoriteEntry>): String =
        entries.joinToString("||") { entry ->
            "${entry.name}::${serializeRecipe(entry.recipe)}"
        }

    private fun deserializeFavorites(s: String): List<FavoriteEntry> =
        if (s.isBlank()) emptyList()
        else s.split("||").mapNotNull { raw ->
            val idx = raw.indexOf("::")
            if (idx <= 0) return@mapNotNull null
            val name = raw.substring(0, idx)
            val recipe = deserializeRecipe(raw.substring(idx + 2))
            if (recipe == null) null else FavoriteEntry(name, recipe)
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
            jpegQuality = prefs[Keys.JPEG_QUALITY] ?: 100,
            autoOpenStudio = prefs[Keys.AUTO_OPEN_STUDIO] ?: false,
            hapticFeedback = prefs[Keys.HAPTICS] ?: true,
            shutterSound = prefs[Keys.SHUTTER_SOUND] ?: false,
            mirrorFront = prefs[Keys.MIRROR_FRONT] ?: true,
            signatureStamp = prefs[Keys.SIGNATURE_STAMP] ?: false,
            voiceCoaching = prefs[Keys.VOICE_COACHING] ?: false,
            autoLevelCapture = prefs[Keys.AUTO_LEVEL_CAPTURE] ?: false,
            smartAutoCapture = prefs[Keys.SMART_AUTO_CAPTURE] ?: false,
            portraitFx = (prefs[Keys.PORTRAIT_FX] ?: 10).coerceIn(0, 16)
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
            prefs[Keys.MIRROR_FRONT] = settings.mirrorFront
            prefs[Keys.SIGNATURE_STAMP] = settings.signatureStamp
            prefs[Keys.VOICE_COACHING] = settings.voiceCoaching
            prefs[Keys.AUTO_LEVEL_CAPTURE] = settings.autoLevelCapture
            prefs[Keys.SMART_AUTO_CAPTURE] = settings.smartAutoCapture
            prefs[Keys.PORTRAIT_FX] = settings.portraitFx.coerceIn(0, 16)
        }
    }

    /** Persists a named favorite recipe, dropping the oldest if over the limit. */
    suspend fun saveFavoriteRecipe(name: String, recipe: EnhancementRecipe) {
        context.settingsDataStore.edit { prefs ->
            val current = deserializeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty())
            val updated = (listOf(FavoriteEntry(name, recipe)) + current.filter { it.name != name })
                .take(6)
            prefs[Keys.FAVORITE_RECIPES] = serializeFavorites(updated)
        }
    }

    /** Loads saved favorite recipes (name -> recipe). */
    suspend fun loadFavoriteRecipes(): List<Pair<String, EnhancementRecipe>> =
        context.settingsDataStore.data.map { prefs ->
            deserializeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty()).map { it.name to it.recipe }
        }.first()

    /** Removes a saved favorite recipe by name. */
    suspend fun deleteFavoriteRecipe(name: String) {
        context.settingsDataStore.edit { prefs ->
            val current = deserializeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty())
                .filter { it.name != name }
            prefs[Keys.FAVORITE_RECIPES] = serializeFavorites(current)
        }
    }
}
