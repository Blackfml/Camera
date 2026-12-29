package br.com.camera.app.processing

enum class StudioExportSource {
    FULL_FILE,
    FULL_URI,
    PREVIEW_BITMAP
}

object StudioExportPolicy {
    fun candidates(
        hasOriginalFile: Boolean,
        hasSourceUri: Boolean,
        hasPreviewBitmap: Boolean
    ): List<StudioExportSource> {
        val out = ArrayList<StudioExportSource>(2)
        when {
            hasOriginalFile -> out.add(StudioExportSource.FULL_FILE)
            hasSourceUri -> out.add(StudioExportSource.FULL_URI)
        }
        if (hasPreviewBitmap) out.add(StudioExportSource.PREVIEW_BITMAP)
        return out
    }

    fun isFullResolutionSource(source: StudioExportSource): Boolean =
        source != StudioExportSource.PREVIEW_BITMAP
}
