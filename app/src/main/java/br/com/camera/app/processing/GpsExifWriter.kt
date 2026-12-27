package br.com.camera.app.processing

import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.util.Locale

/** Writes GPS coordinates and manual camera metadata into a JPEG EXIF block. */
object GpsExifWriter {
    fun write(file: File, latitude: Double, longitude: Double): Boolean = runCatching {
        val exif = ExifInterface(file.absolutePath)
        exif.setLatLong(latitude, longitude)
        exif.saveAttributes()
        true
    }.getOrDefault(false)

    fun writeManualMetadata(
        file: File,
        iso: Int? = null,
        shutterNs: Long? = null,
        kelvin: Int? = null,
        focusDiopters: Float? = null,
        manualExposureProgram: Boolean = false
    ): Boolean = runCatching {
        if (iso == null && shutterNs == null && kelvin == null &&
            focusDiopters == null && !manualExposureProgram
        ) return@runCatching true
        val exif = ExifInterface(file.absolutePath)
        iso?.takeIf { it > 0 }?.let {
            exif.setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, it.toString())
        }
        shutterNs?.takeIf { it > 0L }?.let {
            val g = gcd(it, 1_000_000_000L)
            val value = "${it / g}/${1_000_000_000L / g}"
            exif.setAttribute(ExifInterface.TAG_EXPOSURE_TIME, value)
        }
        if (manualExposureProgram) {
            exif.setAttribute(
                ExifInterface.TAG_EXPOSURE_PROGRAM,
                ExifInterface.EXPOSURE_PROGRAM_MANUAL.toString()
            )
        }
        if (kelvin != null) {
            exif.setAttribute(
                ExifInterface.TAG_WHITE_BALANCE,
                ExifInterface.WHITE_BALANCE_MANUAL.toString()
            )
        }
        val manualBits = buildList {
            kelvin?.let { add("kelvin=${it}K") }
            focusDiopters?.let { add("focusDiopters=${String.format(Locale.US, "%.3f", it)}") }
        }
        if (manualBits.isNotEmpty()) {
            exif.setAttribute(ExifInterface.TAG_USER_COMMENT, manualBits.joinToString(";"))
        }
        exif.saveAttributes()
        true
    }.getOrDefault(false)

    private fun gcd(a: Long, b: Long): Long {
        var x = a
        var y = b
        while (y != 0L) {
            val t = x % y
            x = y
            y = t
        }
        return x.coerceAtLeast(1L)
    }
}
