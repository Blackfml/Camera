package br.com.camera.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import br.com.camera.app.model.EnhancementRecipe
import br.com.camera.app.model.NamedRecipe
import br.com.camera.app.model.PortablePreset
import br.com.camera.app.model.PresetImportResult
import br.com.camera.app.model.PresetType
import br.com.camera.app.model.SavedPreset
import br.com.camera.app.processing.CubeLut
import br.com.camera.app.processing.CubeLutParser
import br.com.camera.app.processing.XmpPresetParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

class PresetRepository(
    private val context: Context,
    private val settingsStore: SettingsStore
) {
    companion object {
        const val MAX_IMPORT_BYTES = 5 * 1024 * 1024
    }

    private val rootDir = File(context.filesDir, "presets")
    private val lutsDir = File(rootDir, "luts")
    private val libraryFile = File(rootDir, "library.json")
    private val mutex = Mutex()

    suspend fun listPresets(): List<SavedPreset> = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureMigratedLocked()
            readLibraryLocked()
        }
    }

    suspend fun saveRecipe(
        name: String,
        recipe: EnhancementRecipe,
        attachedCubeText: String? = null,
        attachedLutTitle: String? = null,
        attachedLutIntensity: Float = 1f
    ): SavedPreset {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Informe um nome para o preset" }
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureMigratedLocked()
                val current = readLibraryLocked().toMutableList()
                val existing = current.indexOfFirst { it.type == PresetType.RECIPE && it.name == cleanName }
                if (existing < 0 && current.size >= MAX_PRESET_LIBRARY) {
                    throw IllegalStateException("Limite de $MAX_PRESET_LIBRARY presets atingido")
                }
                val replacedFiles = ArrayList<File>()
                if (existing >= 0) {
                    val old = current.removeAt(existing)
                    old.filePath?.let { File(it) }?.takeIf { isInsideLuts(it) }?.let { replacedFiles += it }
                }
                val id = UUID.randomUUID().toString()
                var createdLut: File? = null
                val cube = attachedCubeText?.takeIf { it.isNotBlank() }
                val parsedLut = cube?.let {
                    runCatching { CubeLutParser.parse(it) }
                        .getOrElse { error -> throw IllegalArgumentException("LUT anexada inválida: ${error.message ?: "formato inválido"}") }
                }
                val attachedPath = if (cube != null && parsedLut != null) {
                    lutsDir.mkdirs()
                    val dest = File(lutsDir, "$id.cube")
                    dest.writeText(cube)
                    createdLut = dest
                    dest.absolutePath
                } else null
                val entry = SavedPreset(
                    id = id,
                    name = cleanName,
                    type = PresetType.RECIPE,
                    recipe = recipe,
                    filePath = attachedPath,
                    lutTitle = if (attachedPath != null) attachedLutTitle?.trim()?.ifBlank { parsedLut?.title.orEmpty() } else null,
                    lutSize = if (attachedPath != null) parsedLut?.size else null,
                    lutIntensity = if (attachedPath != null) attachedLutIntensity.coerceIn(0f, 1f) else 1f,
                    createdAt = System.currentTimeMillis()
                )
                current.add(0, entry)
                try {
                    writeLibraryLocked(current)
                } catch (error: Throwable) {
                    createdLut?.let { runCatching { it.delete() } }
                    throw error
                }
                replacedFiles.forEach { runCatching { it.delete() } }
                entry
            }
        }
    }

    suspend fun renamePreset(id: String, newName: String): SavedPreset {
        val cleanName = newName.trim()
        require(cleanName.isNotEmpty()) { "Informe um nome para o preset" }
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureMigratedLocked()
                val current = readLibraryLocked().toMutableList()
                val idx = current.indexOfFirst { it.id == id }
                require(idx >= 0) { "Preset não encontrado" }
                val updated = current[idx].copy(name = cleanName)
                current[idx] = updated
                writeLibraryLocked(current)
                updated
            }
        }
    }

    suspend fun deletePreset(id: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureMigratedLocked()
            val current = readLibraryLocked().toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            if (idx < 0) return@withLock false
            val removed = current.removeAt(idx)
            writeLibraryLocked(current)
            removed.filePath?.let { path ->
                val file = File(path)
                if (isInsideLuts(file)) runCatching { file.delete() }
            }
            true
        }
    }

    suspend fun exportPreset(id: String): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureMigratedLocked()
            val preset = readLibraryLocked().firstOrNull { it.id == id }
                ?: throw IllegalArgumentException("Preset não encontrado")
            when (preset.type) {
                PresetType.RECIPE -> {
                    if (preset.recipe == null) throw IllegalArgumentException("Receita ausente no preset")
                    val cube = if (preset.hasAttachedLut) cubFileText(preset) else null
                    PresetJsonCodec.encodePresetExport(preset, cube)
                }
                PresetType.CUBE_LUT -> {
                    val cube = cubFileText(preset)
                    PresetJsonCodec.encodePresetExport(preset, cube)
                }
            }
        }
    }

    suspend fun exportPresetXmp(id: String): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureMigratedLocked()
            val preset = readLibraryLocked().firstOrNull { it.id == id }
                ?: throw IllegalArgumentException("Preset não encontrado")
            require(preset.type == PresetType.RECIPE) { "Somente receitas podem ser exportadas em XMP" }
            val recipe = preset.recipe ?: throw IllegalArgumentException("Receita ausente no preset")
            XmpPresetParser.encode(preset.name, recipe)
        }
    }

    suspend fun exportPresetCube(id: String): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureMigratedLocked()
            val preset = readLibraryLocked().firstOrNull { it.id == id }
                ?: throw IllegalArgumentException("Preset não encontrado")
            require(!preset.filePath.isNullOrBlank()) { "Este preset não possui LUT" }
            cubFileText(preset)
        }
    }

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureMigratedLocked()
            val presets = readLibraryLocked()
            val entries = presets.mapNotNull { preset ->
                when (preset.type) {
                    PresetType.CUBE_LUT -> runCatching { cubFileText(preset) }.getOrNull()
                        ?.let { cube -> preset to cube }
                    PresetType.RECIPE -> {
                        val cube = if (preset.hasAttachedLut) {
                            runCatching { cubFileText(preset) }.getOrNull()
                        } else null
                        preset to cube
                    }
                }
            }
            PresetJsonCodec.encodePortableBackup(entries)
        }
    }

    suspend fun importBackupJson(json: String): Int {
        val portable = PresetJsonCodec.decodePortablePresets(json)
        val result = importIncoming(portableIncoming(portable, "Preset importado"), ArrayList(), false)
        return result.addedCount
    }

    suspend fun loadPresetLutText(preset: SavedPreset): String = withContext(Dispatchers.IO) {
        cubFileText(preset)
    }

    suspend fun importRecipesJson(json: String): Int {
        val portable = PresetJsonCodec.decodePortablePresets(json)
            .filter { it.type == PresetType.RECIPE && it.recipe != null }
        if (portable.isEmpty()) throw IllegalArgumentException("Nenhuma receita válida encontrada no JSON")
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureMigratedLocked()
                val current = readLibraryLocked().toMutableList()
                var imported = 0
                for (p in portable) {
                    val recipe = p.recipe ?: continue
                    val name = p.name.trim().ifBlank { "Receita importada" }
                    val existing = current.indexOfFirst { it.type == PresetType.RECIPE && it.name == name }
                    if (existing < 0 && current.size >= MAX_PRESET_LIBRARY) continue
                    if (existing >= 0) current.removeAt(existing)
                    current.add(
                        0,
                        SavedPreset(
                            id = UUID.randomUUID().toString(),
                            name = name,
                            type = PresetType.RECIPE,
                            recipe = recipe,
                            createdAt = System.currentTimeMillis()
                        )
                    )
                    imported++
                }
                if (imported > 0) writeLibraryLocked(current)
                imported
            }
        }
    }

    suspend fun exportRecipesJson(): String {
        val recipes = listPresets()
            .filter { it.type == PresetType.RECIPE && it.recipe != null }
            .map { NamedRecipe(it.name, it.recipe!!) }
        return PresetJsonCodec.encodeRecipeBackup(recipes)
    }

    suspend fun loadPresetLut(preset: SavedPreset): CubeLut = withContext(Dispatchers.IO) {
        require(preset.type == PresetType.CUBE_LUT) { "Este preset não é uma LUT" }
        CubeLutParser.parse(cubFileText(preset))
    }

    suspend fun importFile(uri: Uri): PresetImportResult = withContext(Dispatchers.IO) {
        val file = readImportFile(uri)
        val displayBase = file.displayName.substringBeforeLast('.', file.displayName)
            .trim().ifBlank { "Preset importado" }
        val ext = file.displayName.substringAfterLast('.', "").lowercase()
        val trimmed = file.text.trimStart()
        val looksCube = file.text.lineSequence().take(40).any {
            val l = it.trim().uppercase()
            l.startsWith("LUT_3D_SIZE") || l.startsWith("LUT_1D_SIZE")
        }
        val looksXmp = file.text.contains("<x:xmpmeta", ignoreCase = true) ||
            file.text.contains("<rdf:RDF", ignoreCase = true) ||
            file.text.contains("xmlns:crs", ignoreCase = true)

        val incoming = ArrayList<Incoming>()
        val warnings = ArrayList<String>()
        var partial = false

        when {
            ext == "cube" || looksCube -> {
                val parsed = runCatching { CubeLutParser.parse(file.text) }
                    .getOrElse { throw IllegalArgumentException("LUT .cube inválida: ${it.message ?: "formato inválido"}") }
                incoming += Incoming.Cube(
                    name = displayBase,
                    text = file.text,
                    title = parsed.title,
                    size = parsed.size
                )
            }
            ext == "xmp" || looksXmp -> {
                val result = XmpPresetParser.parse(file.text)
                val name = result.name?.trim()?.takeIf { it.isNotEmpty() } ?: displayBase
                incoming += Incoming.Recipe(name = name, recipe = result.recipe)
                if (result.ignored.isNotEmpty()) {
                    partial = true
                    warnings += "XMP parcial: ${result.ignored.size} ajuste(s) ignorado(s)"
                }
                result.warnings.take(3).forEach {
                    partial = true
                    warnings += it
                }
            }
            ext == "json" || trimmed.startsWith("[") || trimmed.startsWith("{") -> {
                incoming += portableIncoming(PresetJsonCodec.decodePortablePresets(file.text), displayBase)
            }
            else -> throw IllegalArgumentException("Formato não suportado. Use .json, .cube ou .xmp")
        }

        importIncoming(incoming, warnings, partial)
    }

    private fun portableIncoming(portable: List<PortablePreset>, fallbackBase: String): ArrayList<Incoming> {
        val incoming = ArrayList<Incoming>()
        for (p in portable) {
            if (p.type == PresetType.CUBE_LUT) {
                val cubeText = p.cubeText ?: continue
                val parsed = runCatching { CubeLutParser.parse(cubeText) }
                    .getOrElse { throw IllegalArgumentException("LUT no JSON inválida: ${it.message ?: "formato inválido"}") }
                incoming += Incoming.Cube(
                    name = effectiveName(p.name, fallbackBase),
                    text = cubeText,
                    title = p.lutTitle ?: parsed.title,
                    size = parsed.size
                )
            } else {
                val recipe = p.recipe ?: continue
                val cube = p.cubeText?.takeIf { it.isNotBlank() }
                val parsed = cube?.let {
                    runCatching { CubeLutParser.parse(it) }
                        .getOrElse { error -> throw IllegalArgumentException("LUT anexada inválida: ${error.message ?: "formato inválido"}") }
                }
                incoming += Incoming.Recipe(
                    name = effectiveName(p.name, fallbackBase),
                    recipe = recipe,
                    cubeText = cube,
                    lutTitle = p.lutTitle ?: parsed?.title,
                    lutSize = parsed?.size,
                    lutIntensity = p.lutIntensity.coerceIn(0f, 1f)
                )
            }
        }
        return incoming
    }

    private suspend fun importIncoming(
        incoming: List<Incoming>,
        warnings: MutableList<String>,
        initialPartial: Boolean
    ): PresetImportResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureMigratedLocked()
            val current = readLibraryLocked().toMutableList()
            val added = ArrayList<SavedPreset>()
            val replacedLutFiles = ArrayList<File>()
            val createdLutFiles = ArrayList<File>()
            var skipped = 0
            val now = System.currentTimeMillis()
            for (item in incoming) {
                when (item) {
                    is Incoming.Recipe -> {
                        val existing = current.indexOfFirst {
                            it.type == PresetType.RECIPE && it.name == item.name
                        }
                        if (existing < 0 && current.size >= MAX_PRESET_LIBRARY) {
                            skipped++
                            continue
                        }
                        if (existing >= 0) {
                            val old = current.removeAt(existing)
                            old.filePath?.let { File(it) }?.takeIf { isInsideLuts(it) }?.let { replacedLutFiles += it }
                        }
                        val id = UUID.randomUUID().toString()
                        var dest: File? = null
                        if (item.cubeText != null) {
                            lutsDir.mkdirs()
                            dest = File(lutsDir, "$id.cube")
                            dest.writeText(item.cubeText)
                            createdLutFiles += dest
                        }
                        val entry = SavedPreset(
                            id = id,
                            name = item.name,
                            type = PresetType.RECIPE,
                            recipe = item.recipe,
                            filePath = dest?.absolutePath,
                            lutTitle = if (dest != null) item.lutTitle else null,
                            lutSize = if (dest != null) item.lutSize else null,
                            lutIntensity = if (dest != null) item.lutIntensity.coerceIn(0f, 1f) else 1f,
                            createdAt = now
                        )
                        current.add(0, entry)
                        added += entry
                    }
                    is Incoming.Cube -> {
                        val existing = current.indexOfFirst {
                            it.type == PresetType.CUBE_LUT && it.name == item.name
                        }
                        if (existing < 0 && current.size >= MAX_PRESET_LIBRARY) {
                            skipped++
                            continue
                        }
                        if (existing >= 0) {
                            val old = current.removeAt(existing)
                            old.filePath?.let { File(it) }?.takeIf { isInsideLuts(it) }?.let { replacedLutFiles += it }
                        }
                        lutsDir.mkdirs()
                        val id = UUID.randomUUID().toString()
                        val dest = File(lutsDir, "$id.cube")
                        dest.writeText(item.text)
                        createdLutFiles += dest
                        val entry = SavedPreset(
                            id = id,
                            name = item.name,
                            type = PresetType.CUBE_LUT,
                            filePath = dest.absolutePath,
                            lutTitle = item.title,
                            lutSize = item.size,
                            lutIntensity = 1f,
                            createdAt = now
                        )
                        current.add(0, entry)
                        added += entry
                    }
                }
            }
            if (added.isNotEmpty()) {
                try {
                    writeLibraryLocked(current)
                } catch (error: Throwable) {
                    createdLutFiles.forEach { runCatching { it.delete() } }
                    throw error
                }
            }
            replacedLutFiles.forEach { runCatching { it.delete() } }
            if (skipped > 0) {
                warnings += if (current.size >= MAX_PRESET_LIBRARY) {
                    "Limite de $MAX_PRESET_LIBRARY presets atingido: $skipped ignorado(s)"
                } else {
                    "$skipped preset(s) ignorado(s)"
                }
            }
            PresetImportResult(
                added = added,
                skipped = skipped,
                partial = initialPartial || skipped > 0,
                warnings = warnings.toList()
            )
        }
    }

    private suspend fun ensureMigratedLocked() {
        val legacy = settingsStore.legacyFavoritesForMigration() ?: return
        if (legacy.isNotEmpty()) {
            val current = readLibraryLocked().toMutableList()
            var changed = false
            for ((name, recipe) in legacy) {
                if (current.any { it.type == PresetType.RECIPE && it.name == name }) continue
                if (current.size >= MAX_PRESET_LIBRARY) break
                current += SavedPreset(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    type = PresetType.RECIPE,
                    recipe = recipe,
                    createdAt = System.currentTimeMillis()
                )
                changed = true
            }
            if (changed) writeLibraryLocked(current)
        }
        settingsStore.markPresetLibraryMigrated()
    }

    private fun readLibraryLocked(): List<SavedPreset> {
        if (!libraryFile.exists()) return emptyList()
        return runCatching { PresetJsonCodec.decodeLibrary(libraryFile.readText()) }
            .getOrElse { throw IllegalStateException("Biblioteca de presets corrompida") }
    }

    private fun writeLibraryLocked(presets: List<SavedPreset>) {
        rootDir.mkdirs()
        val tmp = File(rootDir, "library.json.tmp")
        tmp.writeText(PresetJsonCodec.encodeLibrary(presets))
        if (!tmp.renameTo(libraryFile)) {
            tmp.copyTo(libraryFile, overwrite = true)
            tmp.delete()
        }
    }

    private fun cubFileText(preset: SavedPreset): String {
        val rawPath = preset.filePath?.trim().orEmpty()
        if (rawPath.isEmpty()) throw IllegalArgumentException("Arquivo LUT ausente")
        val file = File(rawPath)
        if (!isInsideLuts(file) || !file.exists() || !file.isFile) {
            throw IllegalArgumentException("Arquivo LUT não encontrado")
        }
        if (file.length() > MAX_IMPORT_BYTES) throw IllegalArgumentException("Arquivo LUT muito grande")
        return file.readText()
    }

    private fun isInsideLuts(file: File): Boolean {
        val root = runCatching { lutsDir.canonicalFile }.getOrNull() ?: return false
        val target = runCatching { file.canonicalFile }.getOrNull() ?: return false
        return target.path.startsWith(root.path + File.separator)
    }

    private fun effectiveName(raw: String, fallback: String): String {
        val name = raw.trim()
        return if (name.isNotEmpty() && !name.equals("Preset importado", ignoreCase = true)) name else fallback
    }

    private data class ImportFile(val displayName: String, val text: String)

    private fun readImportFile(uri: Uri): ImportFile {
        val resolver = context.contentResolver
        val displayName = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()?.trim().orEmpty().ifBlank { "preset" }

        val bytes = resolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > MAX_IMPORT_BYTES) {
                    throw IllegalArgumentException("Arquivo muito grande (máximo 5 MB)")
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        } ?: throw IllegalArgumentException("Não foi possível abrir o arquivo")

        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        if (text.isBlank()) throw IllegalArgumentException("Arquivo vazio")
        return ImportFile(displayName, text)
    }

    private sealed class Incoming {
        data class Recipe(
            val name: String,
            val recipe: EnhancementRecipe,
            val cubeText: String? = null,
            val lutTitle: String? = null,
            val lutSize: Int? = null,
            val lutIntensity: Float = 1f
        ) : Incoming()
        data class Cube(val name: String, val text: String, val title: String?, val size: Int) : Incoming()
    }
}
