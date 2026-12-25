package br.com.camera.app.processing

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MediaStoreHelper {

    fun generateFileName(suffix: String = ""): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        return if (suffix.isNotEmpty()) "CAM_${stamp}_${suffix}.jpg" else "CAM_${stamp}.jpg"
    }

    fun saveJpegFileToGallery(
        context: Context,
        sourceFile: File,
        displayName: String
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/camera")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        }.getOrElse {
            resolver.delete(uri, null, null)
            null
        }
    }

    fun saveBitmapToGallery(
        context: Context,
        bitmap: Bitmap,
        displayName: String,
        quality: Int = 98,
        exifSourcePath: String? = null,
        exifSourceUri: Uri? = null,
        description: String = "camera"
    ): Uri? {
        val tempFile = File.createTempFile("export_", ".jpg", context.cacheDir)
        var uriExifCopy: File? = null
        return try {
            FileOutputStream(tempFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(85, 100), out)
            }
            val metadataSource = when {
                !exifSourcePath.isNullOrBlank() && File(exifSourcePath).exists() -> exifSourcePath
                exifSourceUri != null -> exportUriToTemp(context, exifSourceUri).also { uriExifCopy = it }?.absolutePath
                else -> null
            }
            if (metadataSource != null) {
                ImageEnhancer.copyExif(metadataSource, tempFile.absolutePath, description)
            } else {
                ImageEnhancer.writeDescription(tempFile.absolutePath, description)
            }
            saveJpegFileToGallery(context, tempFile, displayName)
        } finally {
            tempFile.delete()
            uriExifCopy?.delete()
        }
    }

    private fun exportUriToTemp(context: Context, uri: Uri): File? {
        return runCatching {
            val tmp = File.createTempFile("exif_src_", ".jpg", context.cacheDir)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { out -> input.copyTo(out) }
            } ?: return null
            tmp
        }.getOrNull()
    }

    fun loadSampledBitmap(context: Context, uri: Uri, maxDim: Int = 1920): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            // Check orientation from temp copy if possible
            val temp = File(context.cacheDir, "orient_check.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp).use { out -> input.copyTo(out) }
            }
            val oriented = ImageEnhancer.applyExifOrientation(raw, temp.absolutePath)
            temp.delete()
            if (oriented !== raw) raw.recycle()
            oriented
        }.getOrNull()
    }

    /**
     * Overwrites an existing MediaStore image in place (used by Studio auto-save so edits
     * never spam the gallery with duplicate copies).
     */
    fun overwriteJpegInGallery(
        context: Context,
        uri: Uri,
        bitmap: Bitmap,
        quality: Int = 98,
        exifSourcePath: String? = null,
        description: String? = null
    ): Boolean {
        val tempFile = File.createTempFile("overwrite_", ".jpg", context.cacheDir)
        var oldExifFile: File? = null
        return runCatching {
            FileOutputStream(tempFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(85, 100), out)
            }
            val hasExplicitSource = !exifSourcePath.isNullOrBlank() && File(exifSourcePath).exists()
            val metadataSource = when {
                hasExplicitSource -> exifSourcePath!!
                // Preserve metadata already stored in the gallery item before overwriting it.
                else -> exportUriToTemp(context, uri).also { oldExifFile = it }?.absolutePath
            }
            val desc = description ?: "camera"
            if (metadataSource != null) {
                ImageEnhancer.copyExif(metadataSource, tempFile.absolutePath, desc)
            } else {
                ImageEnhancer.writeDescription(tempFile.absolutePath, desc)
            }
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                FileInputStream(tempFile).use { input -> input.copyTo(out) }
            } != null
        }.getOrDefault(false).also {
            tempFile.delete()
            oldExifFile?.delete()
        }
    }

    fun loadSampledBitmapFromFile(path: String, maxDim: Int = 1920): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeFile(path, opts) ?: return null
            val oriented = ImageEnhancer.applyExifOrientation(raw, path)
            if (oriented !== raw) raw.recycle()
            oriented
        }.getOrNull()
    }

    fun loadLatestGalleryThumbnail(context: Context): Pair<Uri, Bitmap>? {
        return runCatching {
            val projection = arrayOf(MediaStore.Images.Media._ID)
            val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID))
                    val uri = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id.toString())
                    val thumb = loadSampledBitmap(context, uri, maxDim = 256)
                    if (thumb != null) return uri to thumb
                }
            }
            null
        }.getOrNull()
    }

    fun loadVideoThumbnail(context: Context, uri: Uri, maxDim: Int = 180): Bitmap? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(uri, android.util.Size(maxDim, maxDim), null)
            } else {
                val retriever = android.media.MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    retriever.getFrameAtTime(0L)
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }.getOrNull()
    }

    fun createShareUri(context: Context, bitmap: Bitmap): Uri? {
        return runCatching {
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val file = File(dir, "camera_share_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 96, out)
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }

    fun saveRawFileToGallery(context: android.content.Context, file: java.io.File, displayName: String): android.net.Uri? {
        return runCatching {
            val resolver = context.contentResolver
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/camera/RAW")
                }
            }
            val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: return null
            uri
        }.getOrNull()
    }
}
