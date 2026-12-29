package br.com.camera.app.processing

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MediaStoreHelper {

    private val portraitFxMarkerRegex = Regex("""\s*\|\s*fx:\d+""")
    private val portraitFxValueRegex = Regex("""(?:^|\|)\s*fx:(\d+)""")

    fun portraitFxFromDescription(description: String?): Int {
        if (description.isNullOrBlank()) return 0
        return portraitFxValueRegex.find(description)?.groupValues?.getOrNull(1)
            ?.toIntOrNull()?.coerceIn(0, 16) ?: 0
    }

    fun withPortraitFxMarker(description: String, portraitFx: Int): String {
        val clean = description.replace(portraitFxMarkerRegex, "").trimEnd()
        val fx = portraitFx.coerceIn(0, 16)
        return when {
            fx <= 0 -> clean
            clean.isEmpty() -> "fx:$fx"
            else -> "$clean | fx:$fx"
        }
    }

    fun readDescription(context: Context, uri: Uri): String? {
        val column = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.Images.Media.DESCRIPTION),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
        } else null
        if (!column.isNullOrBlank()) return column
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION)
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun resolutionLabel(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return "-"
        val mp = (width.toLong() * height.toLong()) / 1_000_000.0
        return String.format(Locale.US, "%.1f MP • %d×%d", mp, width, height)
    }

    fun resolutionFromFile(path: String?): String? {
        if (path.isNullOrBlank()) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        return if (opts.outWidth > 0 && opts.outHeight > 0) resolutionLabel(opts.outWidth, opts.outHeight) else null
    }

    fun resolutionFromUri(context: Context, uri: Uri): String? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }
        return if (opts.outWidth > 0 && opts.outHeight > 0) resolutionLabel(opts.outWidth, opts.outHeight) else null
    }

    fun generateFileName(suffix: String = ""): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        return if (suffix.isNotEmpty()) "CAM_${stamp}_${suffix}.jpg" else "CAM_${stamp}.jpg"
    }

    fun saveJpegFileToGallery(
        context: Context,
        sourceFile: File,
        displayName: String,
        description: String? = null
    ): Uri? {
        val resolver = context.contentResolver
        val desc = description?.trim()?.takeIf { it.isNotEmpty() }
        if (desc != null) {
            runCatching {
                val exif = ExifInterface(sourceFile.absolutePath)
                exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, desc)
                exif.saveAttributes()
            }
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/camera")
                put(MediaStore.Images.Media.IS_PENDING, 1)
                if (desc != null) put(MediaStore.Images.Media.DESCRIPTION, desc)
            }
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            } ?: error("openOutputStream retornou null")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                if (desc != null) values.put(MediaStore.Images.Media.DESCRIPTION, desc)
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
            saveJpegFileToGallery(context, tempFile, displayName, description)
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

            val orientation = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    ExifInterface(input).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            val oriented = applyOrientation(raw, orientation)
            if (oriented !== raw) raw.recycle()
            oriented
        }.getOrNull()
    }

    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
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
        var backupFile: File? = null
        return runCatching {
            FileOutputStream(tempFile).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(85, 100), out)) {
                    error("Falha ao comprimir JPEG")
                }
            }
            if (tempFile.length() <= 0L) error("JPEG temporário vazio")
            val backup = exportUriToTemp(context, uri)
                ?: error("Não foi possível fazer backup da imagem original")
            backupFile = backup
            val hasExplicitSource = !exifSourcePath.isNullOrBlank() && File(exifSourcePath).exists()
            val metadataSource = if (hasExplicitSource) exifSourcePath!! else backup.absolutePath
            val desc = description ?: "camera"
            ImageEnhancer.copyExif(metadataSource, tempFile.absolutePath, desc)
            if (tempFile.length() <= 0L) error("JPEG temporário vazio")
            val output = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("openOutputStream retornou null")
            try {
                output.use { out ->
                    FileInputStream(tempFile).use { input -> input.copyTo(out) }
                }
            } catch (t: Throwable) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        FileInputStream(backup).use { input -> input.copyTo(out) }
                    } ?: error("openOutputStream retornou null ao restaurar")
                }
                throw t
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching {
                    context.contentResolver.update(
                        uri,
                        ContentValues().apply { put(MediaStore.Images.Media.DESCRIPTION, desc) },
                        null,
                        null
                    )
                }
            }
            true
        }.getOrDefault(false).also {
            tempFile.delete()
            backupFile?.delete()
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

    fun saveRawFileToGallery(
        context: android.content.Context,
        file: java.io.File,
        displayName: String,
        description: String? = null
    ): android.net.Uri? {
        val resolver = context.contentResolver
        val desc = description?.trim()?.takeIf { it.isNotEmpty() }
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/camera/RAW")
                put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
                if (desc != null) put(android.provider.MediaStore.Images.Media.DESCRIPTION, desc)
            }
        }
        val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            } ?: error("openOutputStream retornou null")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                resolver.update(
                    uri,
                    android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
                        if (desc != null) put(android.provider.MediaStore.Images.Media.DESCRIPTION, desc)
                    },
                    null,
                    null
                )
            }
            uri
        }.getOrElse {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }
}
