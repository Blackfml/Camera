package br.com.camera.app.camera

internal object RawCapabilityPolicy {

    fun lensSupportsRaw(
        hasRawCapability: Boolean,
        rawSizeCount: Int,
        maxResolutionRawSizeCount: Int
    ): Boolean = hasRawCapability && (rawSizeCount > 0 || maxResolutionRawSizeCount > 0)

    fun cameraOutputSupportsRawJpeg(
        supportedOutputFormats: Collection<Int>,
        rawJpegFormat: Int
    ): Boolean = supportedOutputFormats.contains(rawJpegFormat)

    fun shouldRequestRaw(
        rawDngEnabled: Boolean,
        deviceSupportsRaw: Boolean,
        activeLensSupportsRaw: Boolean,
        photoMode: Boolean
    ): Boolean = rawDngEnabled && deviceSupportsRaw && activeLensSupportsRaw && photoMode
}
