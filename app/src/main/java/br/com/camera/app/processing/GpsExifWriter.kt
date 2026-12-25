package br.com.camera.app.processing

import androidx.exifinterface.media.ExifInterface
import java.io.File

/** Writes last-known device coordinates into a JPEG EXIF block. */
object GpsExifWriter {
    fun write(file: File, latitude: Double, longitude: Double): Boolean = runCatching {
        val exif = ExifInterface(file.absolutePath)
        val lat = (kotlin.math.abs(latitude) * 10000).toInt() / 10000.0
        val lon = (kotlin.math.abs(longitude) * 10000).toInt() / 10000.0
        val latD = lat.toInt(); val latM = ((lat - latD) * 60).toInt(); val latS = (((lat - latD) * 60 - latM) * 60)
        val lonD = lon.toInt(); val lonM = ((lon - lonD) * 60).toInt(); val lonS = (((lon - lonD) * 60 - lonM) * 60)
        exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, "${latD}/1,${latM}/1,${(latS * 10000).toInt()}/10000")
        exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, if (latitude >= 0) "N" else "S")
        exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "${lonD}/1,${lonM}/1,${(lonS * 10000).toInt()}/10000")
        exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, if (longitude >= 0) "E" else "W")
        exif.saveAttributes()
        true
    }.getOrDefault(false)
}
