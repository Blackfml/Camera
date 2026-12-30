package br.com.camera.app.model

enum class PresetType {
    RECIPE,
    CUBE_LUT
}

enum class PresetExportFormat(val extension: String, val mimeType: String) {
    JSON("json", "application/json"),
    XMP("xmp", "application/xml"),
    CUBE("cube", "application/octet-stream")
}

data class NamedRecipe(
    val name: String,
    val recipe: EnhancementRecipe
)

data class SavedPreset(
    val id: String,
    val name: String,
    val type: PresetType,
    val recipe: EnhancementRecipe? = null,
    val filePath: String? = null,
    val lutTitle: String? = null,
    val lutSize: Int? = null,
    val lutIntensity: Float = 1f,
    val createdAt: Long = 0L
) {
    val hasAttachedLut: Boolean get() = type == PresetType.RECIPE && !filePath.isNullOrBlank()
}

data class PortablePreset(
    val name: String,
    val type: PresetType = PresetType.RECIPE,
    val recipe: EnhancementRecipe? = null,
    val cubeText: String? = null,
    val lutTitle: String? = null,
    val lutIntensity: Float = 1f
)

data class PresetImportResult(
    val added: List<SavedPreset> = emptyList(),
    val skipped: Int = 0,
    val partial: Boolean = false,
    val warnings: List<String> = emptyList()
) {
    val addedCount: Int get() = added.size
}
