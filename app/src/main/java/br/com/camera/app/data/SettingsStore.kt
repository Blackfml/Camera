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
import br.com.camera.app.model.FipStyle
import br.com.camera.app.model.GridOverlayType
import br.com.camera.app.model.NamedRecipe
import br.com.camera.app.model.VideoStabilizationMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "camera_settings")

internal const val MAX_PRESET_LIBRARY = 100

internal fun normalizeVideoFps(value: Int): Int = when {
    value == 24 || value == 30 || value == 60 -> value
    value > 60 -> 60
    else -> 30
}

internal data class FavoriteEntry(val name: String, val recipe: EnhancementRecipe)

internal sealed interface FavoritesImportOutcome {
    data class Imported(val count: Int) : FavoritesImportOutcome
    object Empty : FavoritesImportOutcome
    object InvalidJson : FavoritesImportOutcome
}

internal sealed interface FavoritesBackupParse {
    data class Valid(val entries: List<FavoriteEntry>) : FavoritesBackupParse
    object Invalid : FavoritesBackupParse
}

internal fun uniqueFavoriteName(baseName: String, existingNames: Collection<String>): String {
    if (baseName !in existingNames) return baseName
    var suffix = 2
    while ("$baseName ($suffix)" in existingNames) suffix++
    return "$baseName ($suffix)"
}

internal fun serializeFavorites(entries: List<FavoriteEntry>): String =
    PresetJsonCodec.encodeRecipeBackup(entries.map { NamedRecipe(it.name, it.recipe) })

internal fun deserializeFavorites(s: String): List<FavoriteEntry> =
    runCatching { PresetJsonCodec.decodeRecipeBackup(s) }
        .getOrDefault(emptyList())
        .map { FavoriteEntry(it.name, it.recipe) }

internal fun parseFavoritesBackup(raw: String): FavoritesBackupParse {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return FavoritesBackupParse.Invalid
    if (!trimmed.startsWith("[") && !trimmed.startsWith("{")) {
        val entries = runCatching { PresetJsonCodec.decodeRecipeBackup(trimmed) }
            .getOrDefault(emptyList())
            .map { FavoriteEntry(it.name, it.recipe) }
        return if (entries.isEmpty()) FavoritesBackupParse.Invalid else FavoritesBackupParse.Valid(entries)
    }
    return runCatching {
        val arr = MiniJson.parse(trimmed) as? List<*> ?: return FavoritesBackupParse.Invalid
        val parsed = ArrayList<FavoriteEntry>(arr.size)
        for (item in arr) {
            val obj = item as? Map<*, *> ?: return FavoritesBackupParse.Invalid
            val name = (obj["name"] as? String)?.trim().orEmpty()
            if (name.isEmpty()) return FavoritesBackupParse.Invalid
            val recipeObj = obj["recipe"] as? Map<*, *> ?: return FavoritesBackupParse.Invalid
            val recipeMap = LinkedHashMap<String, Any?>()
            for ((k, v) in recipeObj) if (k is String) recipeMap[k] = v
            parsed += FavoriteEntry(name, PresetJsonCodec.recipeFromMap(recipeMap))
        }
        FavoritesBackupParse.Valid(parsed)
    }.getOrElse { FavoritesBackupParse.Invalid }
}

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
        val COLOR_PROFILE = stringPreferencesKey("color_profile")
        val FIP_STYLE = stringPreferencesKey("fip_style")
        val AUTO_OPEN_STUDIO = booleanPreferencesKey("auto_open_studio")
        val HAPTICS = booleanPreferencesKey("haptic_feedback")
        val SHUTTER_SOUND = booleanPreferencesKey("shutter_sound")
        val MIRROR_FRONT = booleanPreferencesKey("mirror_front")
        val SIGNATURE_STAMP = booleanPreferencesKey("signature_stamp")
        val VOICE_COACHING = booleanPreferencesKey("voice_coaching")
        val AUTO_LEVEL_CAPTURE = booleanPreferencesKey("auto_level_capture")
        val SMART_AUTO_CAPTURE = booleanPreferencesKey("smart_auto_capture")
        val PORTRAIT_FX = intPreferencesKey("portrait_fx")
        val VIDEO_FPS = intPreferencesKey("video_fps")
        val VIDEO_STABILIZATION = stringPreferencesKey("video_stabilization_mode")
        val VIDEO_HEVC = booleanPreferencesKey("video_hevc")
        val VIDEO_MUTED = booleanPreferencesKey("video_muted")
        val TORCH_STRENGTH = intPreferencesKey("torch_strength")
        val AGSL_PREVIEW = booleanPreferencesKey("agsl_preview")
        val HDR_PLUS = booleanPreferencesKey("hdr_plus_multiframe_enabled")
        val NIGHT_MULTIFRAME = booleanPreferencesKey("night_multiframe_enabled")
        val RAW_DNG = booleanPreferencesKey("raw_dng_enabled")
        val ONE_HAND = booleanPreferencesKey("one_hand_mode")
        val ZEBRA = booleanPreferencesKey("show_zebra_stripes")
        val PEAKING = booleanPreferencesKey("show_focus_peaking")
        val HANDS_FREE = booleanPreferencesKey("hand_free_capture")
        val VOICE_COMMANDS = booleanPreferencesKey("voice_commands")
        val GPS_EXIF = booleanPreferencesKey("save_location_exif")
        val FACE_TRACKING = booleanPreferencesKey("face_tracking_enabled")
        val FACE_AUTO_FOCUS = booleanPreferencesKey("face_auto_focus")
        val FAVORITE_RECIPES = stringPreferencesKey("favorite_recipes")
        val PRESET_LIBRARY_MIGRATED = booleanPreferencesKey("preset_library_migrated")
    }

    private fun encodeFavorites(entries: List<NamedRecipe>): String =
        PresetJsonCodec.encodeRecipeBackup(entries)

    private fun decodeFavorites(raw: String): List<NamedRecipe> =
        runCatching { PresetJsonCodec.decodeRecipeBackup(raw) }.getOrDefault(emptyList())

    suspend fun exportFavoritesJson(): String = withContext(Dispatchers.IO) {
        val prefs = context.settingsDataStore.data.first()
        encodeFavorites(decodeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty()))
    }

    suspend fun importFavoritesJson(json: String): Int = withContext(Dispatchers.IO) {
        val incoming = when (val parsed = parseFavoritesBackup(json)) {
            is FavoritesBackupParse.Valid -> parsed.entries
            FavoritesBackupParse.Invalid -> return@withContext 0
        }
        if (incoming.isEmpty()) return@withContext 0
        var count = 0
        context.settingsDataStore.edit { prefs ->
            val current = decodeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty())
            var merged = current
            for (entry in incoming) {
                val named = NamedRecipe(entry.name, entry.recipe)
                val replacing = merged.any { it.name == named.name }
                if (!replacing && merged.size >= MAX_PRESET_LIBRARY) continue
                merged = (listOf(named) + merged.filter { it.name != named.name })
                    .take(MAX_PRESET_LIBRARY)
                count++
            }
            prefs[Keys.FAVORITE_RECIPES] = encodeFavorites(merged)
        }
        count
    }

    suspend fun legacyFavoritesForMigration(): List<Pair<String, EnhancementRecipe>>? {
        val prefs = context.settingsDataStore.data.first()
        if (prefs[Keys.PRESET_LIBRARY_MIGRATED] == true) return null
        return decodeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty())
            .map { it.name to it.recipe }
    }

    suspend fun markPresetLibraryMigrated() {
        context.settingsDataStore.edit { it[Keys.PRESET_LIBRARY_MIGRATED] = true }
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
            jpegQuality = prefs[Keys.JPEG_QUALITY] ?: 95,
            colorProfile = runCatching { br.com.camera.app.processing.ColorProfile.valueOf(prefs[Keys.COLOR_PROFILE] ?: "SRGB") }.getOrDefault(br.com.camera.app.processing.ColorProfile.SRGB),
            fipStyle = prefs[Keys.FIP_STYLE]?.let { runCatching { FipStyle.valueOf(it) }.getOrNull() }
                ?: FipStyle.DEFAULT,
            autoOpenStudio = prefs[Keys.AUTO_OPEN_STUDIO] ?: false,
            hapticFeedback = prefs[Keys.HAPTICS] ?: true,
            shutterSound = prefs[Keys.SHUTTER_SOUND] ?: false,
            mirrorFront = prefs[Keys.MIRROR_FRONT] ?: true,
            signatureStamp = prefs[Keys.SIGNATURE_STAMP] ?: false,
            voiceCoaching = prefs[Keys.VOICE_COACHING] ?: false,
            autoLevelCapture = prefs[Keys.AUTO_LEVEL_CAPTURE] ?: false,
            smartAutoCapture = prefs[Keys.SMART_AUTO_CAPTURE] ?: false,
            portraitFx = (prefs[Keys.PORTRAIT_FX] ?: 10).coerceIn(0, 16),
            videoFps = normalizeVideoFps(prefs[Keys.VIDEO_FPS] ?: 30),
            videoStabilization = prefs[Keys.VIDEO_STABILIZATION]?.let {
                runCatching { VideoStabilizationMode.valueOf(it) }.getOrNull()
            } ?: VideoStabilizationMode.OIS_EIS,
            videoHevc = prefs[Keys.VIDEO_HEVC] ?: false,
            videoMuted = prefs[Keys.VIDEO_MUTED] ?: false,
            torchStrengthLevel = (prefs[Keys.TORCH_STRENGTH] ?: 2).coerceIn(1, 3),
            agslPreview = prefs[Keys.AGSL_PREVIEW] ?: true,
            hdrPlusEnabled = prefs[Keys.HDR_PLUS] ?: false,
            nightMultiFrameEnabled = prefs[Keys.NIGHT_MULTIFRAME] ?: true,
            rawDngEnabled = prefs[Keys.RAW_DNG] ?: false,
            oneHandMode = prefs[Keys.ONE_HAND] ?: false,
            showZebraStripes = prefs[Keys.ZEBRA] ?: false,
            showFocusPeaking = prefs[Keys.PEAKING] ?: false,
            handFreeCapture = prefs[Keys.HANDS_FREE] ?: false,
            voiceCommands = prefs[Keys.VOICE_COMMANDS] ?: false,
            saveLocationExif = prefs[Keys.GPS_EXIF] ?: false,
            faceTrackingEnabled = prefs[Keys.FACE_TRACKING] ?: true,
            faceAutoFocus = prefs[Keys.FACE_AUTO_FOCUS] ?: true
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
            prefs[Keys.COLOR_PROFILE] = settings.colorProfile.name
            prefs[Keys.FIP_STYLE] = settings.fipStyle.name
            prefs[Keys.AUTO_OPEN_STUDIO] = settings.autoOpenStudio
            prefs[Keys.HAPTICS] = settings.hapticFeedback
            prefs[Keys.SHUTTER_SOUND] = settings.shutterSound
            prefs[Keys.MIRROR_FRONT] = settings.mirrorFront
            prefs[Keys.SIGNATURE_STAMP] = settings.signatureStamp
            prefs[Keys.VOICE_COACHING] = settings.voiceCoaching
            prefs[Keys.AUTO_LEVEL_CAPTURE] = settings.autoLevelCapture
            prefs[Keys.SMART_AUTO_CAPTURE] = settings.smartAutoCapture
            prefs[Keys.PORTRAIT_FX] = settings.portraitFx.coerceIn(0, 16)
            prefs[Keys.VIDEO_FPS] = normalizeVideoFps(settings.videoFps)
            prefs[Keys.VIDEO_STABILIZATION] = settings.videoStabilization.name
            prefs[Keys.VIDEO_HEVC] = settings.videoHevc
            prefs[Keys.VIDEO_MUTED] = settings.videoMuted
            prefs[Keys.TORCH_STRENGTH] = settings.torchStrengthLevel.coerceIn(1, 3)
            prefs[Keys.AGSL_PREVIEW] = settings.agslPreview
            prefs[Keys.HDR_PLUS] = settings.hdrPlusEnabled
            prefs[Keys.NIGHT_MULTIFRAME] = settings.nightMultiFrameEnabled
            prefs[Keys.RAW_DNG] = settings.rawDngEnabled
            prefs[Keys.ONE_HAND] = settings.oneHandMode
            prefs[Keys.ZEBRA] = settings.showZebraStripes
            prefs[Keys.PEAKING] = settings.showFocusPeaking
            prefs[Keys.HANDS_FREE] = settings.handFreeCapture
            prefs[Keys.VOICE_COMMANDS] = settings.voiceCommands
            prefs[Keys.GPS_EXIF] = settings.saveLocationExif
            prefs[Keys.FACE_TRACKING] = settings.faceTrackingEnabled
            prefs[Keys.FACE_AUTO_FOCUS] = settings.faceAutoFocus
        }
    }

    suspend fun saveFavoriteRecipe(name: String, recipe: EnhancementRecipe): String {
        var savedName = name
        context.settingsDataStore.edit { prefs ->
            val current = decodeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty())
            savedName = uniqueFavoriteName(name, current.map { it.name })
            val updated = (listOf(NamedRecipe(savedName, recipe)) + current).take(MAX_PRESET_LIBRARY)
            prefs[Keys.FAVORITE_RECIPES] = encodeFavorites(updated)
        }
        return savedName
    }

    suspend fun loadFavoriteRecipes(): List<Pair<String, EnhancementRecipe>> {
        val prefs = context.settingsDataStore.data.first()
        val raw = prefs[Keys.FAVORITE_RECIPES].orEmpty()
        val entries = decodeFavorites(raw)
        val trimmed = raw.trimStart()
        if (raw.isNotBlank() && !trimmed.startsWith("[") && !trimmed.startsWith("{")) {
            context.settingsDataStore.edit { editable ->
                editable[Keys.FAVORITE_RECIPES] = encodeFavorites(entries)
            }
        }
        return entries.map { it.name to it.recipe }
    }

    suspend fun deleteFavoriteRecipe(name: String) {
        context.settingsDataStore.edit { prefs ->
            val current = decodeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty())
                .filter { it.name != name }
            prefs[Keys.FAVORITE_RECIPES] = encodeFavorites(current)
        }
    }
}
