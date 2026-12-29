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
import br.com.camera.app.model.VideoStabilizationMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "camera_settings")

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

internal fun recipeToJson(r: EnhancementRecipe): JSONObject = JSONObject().apply {
    put("exposureEv", r.exposureEv.toDouble())
    put("contrast", r.contrast.toDouble())
    put("highlights", r.highlights.toDouble())
    put("shadows", r.shadows.toDouble())
    put("saturation", r.saturation.toDouble())
    put("vibrance", r.vibrance.toDouble())
    put("temperature", r.temperature.toDouble())
    put("tint", r.tint.toDouble())
    put("sharpness", r.sharpness.toDouble())
    put("vignette", r.vignette.toDouble())
    put("grain", r.grain.toDouble())
    put("dehaze", r.dehaze.toDouble())
    put("clarity", r.clarity.toDouble())
    put("hueTarget", r.hueTarget.toDouble())
    put("hueSat", r.hueSat.toDouble())
    put("hueLum", r.hueLum.toDouble())
    put("noiseReduction", r.noiseReduction.toDouble())
    put("portraitFx", r.portraitFx)
    put("splitShadowHue", r.splitShadowHue.toDouble())
    put("splitShadowSat", r.splitShadowSat.toDouble())
    put("splitHighlightHue", r.splitHighlightHue.toDouble())
    put("splitHighlightSat", r.splitHighlightSat.toDouble())
    put("curveShadows", r.curveShadows.toDouble())
    put("curveMids", r.curveMids.toDouble())
    put("curveHighlights", r.curveHighlights.toDouble())
}

internal fun recipeFromJson(o: JSONObject): EnhancementRecipe = EnhancementRecipe(
    exposureEv = o.optDouble("exposureEv", 0.0).toFloat(),
    contrast = o.optDouble("contrast", 0.0).toFloat(),
    highlights = o.optDouble("highlights", 0.0).toFloat(),
    shadows = o.optDouble("shadows", 0.0).toFloat(),
    saturation = o.optDouble("saturation", 0.0).toFloat(),
    vibrance = o.optDouble("vibrance", 0.0).toFloat(),
    temperature = o.optDouble("temperature", 0.0).toFloat(),
    tint = o.optDouble("tint", 0.0).toFloat(),
    sharpness = o.optDouble("sharpness", 0.0).toFloat(),
    vignette = o.optDouble("vignette", 0.0).toFloat(),
    grain = o.optDouble("grain", 0.0).toFloat(),
    dehaze = o.optDouble("dehaze", 0.0).toFloat(),
    clarity = o.optDouble("clarity", 0.0).toFloat(),
    hueTarget = o.optDouble("hueTarget", 0.0).toFloat(),
    hueSat = o.optDouble("hueSat", 0.0).toFloat(),
    hueLum = o.optDouble("hueLum", 0.0).toFloat(),
    noiseReduction = o.optDouble("noiseReduction", 0.0).toFloat(),
    portraitFx = o.optInt("portraitFx", 0).coerceIn(0, 16),
    splitShadowHue = o.optDouble("splitShadowHue", 0.55).toFloat(),
    splitShadowSat = o.optDouble("splitShadowSat", 0.0).toFloat(),
    splitHighlightHue = o.optDouble("splitHighlightHue", 0.09).toFloat(),
    splitHighlightSat = o.optDouble("splitHighlightSat", 0.0).toFloat(),
    curveShadows = o.optDouble("curveShadows", 0.0).toFloat(),
    curveMids = o.optDouble("curveMids", 0.0).toFloat(),
    curveHighlights = o.optDouble("curveHighlights", 0.0).toFloat()
)

private fun serializeRecipeLegacy(r: EnhancementRecipe): String = listOf(
    r.exposureEv, r.contrast, r.highlights, r.shadows, r.saturation,
    r.vibrance, r.temperature, r.tint, r.sharpness, r.vignette,
    r.grain, r.dehaze, r.clarity, r.hueTarget, r.hueSat, r.hueLum,
    r.noiseReduction, r.portraitFx.toFloat()
).joinToString(",") { String.format("%.4f", it) }

private fun deserializeRecipeLegacy(s: String): EnhancementRecipe? {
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

internal fun serializeFavorites(entries: List<FavoriteEntry>): String {
    val arr = JSONArray()
    entries.forEach { e ->
        arr.put(JSONObject().apply {
            put("name", e.name)
            put("recipe", recipeToJson(e.recipe))
        })
    }
    return arr.toString()
}

private fun parseLegacyFavorites(s: String): List<FavoriteEntry> =
    s.split("||").mapNotNull { raw ->
        val idx = raw.indexOf("::")
        if (idx <= 0) return@mapNotNull null
        val name = raw.substring(0, idx)
        val recipe = deserializeRecipeLegacy(raw.substring(idx + 2))
        if (recipe == null) null else FavoriteEntry(name, recipe)
    }

internal fun deserializeFavorites(s: String): List<FavoriteEntry> {
    val trimmed = s.trim()
    if (trimmed.isEmpty()) return emptyList()
    if (trimmed.startsWith("[")) {
        return runCatching {
            val arr = JSONArray(trimmed)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("name")
                    val recipeObj = o.optJSONObject("recipe") ?: continue
                    if (name.isNotBlank()) add(FavoriteEntry(name, recipeFromJson(recipeObj)))
                }
            }
        }.getOrDefault(emptyList())
    }
    return parseLegacyFavorites(s)
}

internal fun parseFavoritesBackup(raw: String): FavoritesBackupParse {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return FavoritesBackupParse.Invalid
    if (trimmed.startsWith("[")) {
        val entries = runCatching {
            val arr = JSONArray(trimmed)
            val parsed = ArrayList<FavoriteEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: return@runCatching null
                val name = o.optString("name").trim()
                val recipeObj = o.optJSONObject("recipe") ?: return@runCatching null
                if (name.isEmpty()) return@runCatching null
                parsed += FavoriteEntry(name, recipeFromJson(recipeObj))
            }
            parsed
        }.getOrNull() ?: return FavoritesBackupParse.Invalid
        return FavoritesBackupParse.Valid(entries)
    }
    val legacy = runCatching { parseLegacyFavorites(trimmed) }.getOrDefault(emptyList())
    return if (legacy.isEmpty()) FavoritesBackupParse.Invalid else FavoritesBackupParse.Valid(legacy)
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
        val HDR_PLUS = booleanPreferencesKey("hdr_plus_enabled")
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
    }

    /** Exports the complete favorite recipe list as portable JSON. */
    suspend fun exportFavoritesJson(): String = withContext(Dispatchers.IO) {
        val prefs = context.settingsDataStore.data.first()
        serializeFavorites(deserializeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty()))
    }

    /** Imports JSON favorites (or legacy format), merging with existing entries (max 6). */
    internal suspend fun importFavoritesJson(json: String): FavoritesImportOutcome = withContext(Dispatchers.IO) {
        val incoming = when (val parsed = parseFavoritesBackup(json)) {
            is FavoritesBackupParse.Valid -> parsed.entries
            FavoritesBackupParse.Invalid -> return@withContext FavoritesImportOutcome.InvalidJson
        }
        if (incoming.isEmpty()) return@withContext FavoritesImportOutcome.Empty
        var count = 0
        context.settingsDataStore.edit { prefs ->
            val current = deserializeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty())
            var merged = current
            for (entry in incoming) {
                merged = (listOf(entry) + merged.filter { it.name != entry.name }).take(6)
                count++
            }
            prefs[Keys.FAVORITE_RECIPES] = serializeFavorites(merged)
        }
        FavoritesImportOutcome.Imported(count)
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
            hdrPlusEnabled = prefs[Keys.HDR_PLUS] ?: true,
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

    /** Persists a named favorite recipe as JSON, dropping the oldest if over the limit. */
    suspend fun saveFavoriteRecipe(name: String, recipe: EnhancementRecipe): String {
        var savedName = name
        context.settingsDataStore.edit { prefs ->
            val current = deserializeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty())
            savedName = uniqueFavoriteName(name, current.map { it.name })
            val updated = (listOf(FavoriteEntry(savedName, recipe)) + current).take(6)
            prefs[Keys.FAVORITE_RECIPES] = serializeFavorites(updated)
        }
        return savedName
    }

    /** Loads favorites and automatically migrates legacy delimited data to JSON. */
    suspend fun loadFavoriteRecipes(): List<Pair<String, EnhancementRecipe>> {
        val prefs = context.settingsDataStore.data.first()
        val raw = prefs[Keys.FAVORITE_RECIPES].orEmpty()
        val entries = deserializeFavorites(raw)
        if (raw.isNotBlank() && !raw.trimStart().startsWith("[")) {
            context.settingsDataStore.edit { editable ->
                editable[Keys.FAVORITE_RECIPES] = serializeFavorites(entries)
            }
        }
        return entries.map { it.name to it.recipe }
    }

    /** Removes a saved favorite recipe by name. */
    suspend fun deleteFavoriteRecipe(name: String) {
        context.settingsDataStore.edit { prefs ->
            val current = deserializeFavorites(prefs[Keys.FAVORITE_RECIPES].orEmpty())
                .filter { it.name != name }
            prefs[Keys.FAVORITE_RECIPES] = serializeFavorites(current)
        }
    }
}
