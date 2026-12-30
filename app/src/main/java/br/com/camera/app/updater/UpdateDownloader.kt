package br.com.camera.app.updater

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import br.com.camera.app.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class UpdateDownloader(private val context: Context) {

    sealed interface DownloadResult {
        data class Success(val file: File) : DownloadResult
        data class Failure(val message: String) : DownloadResult
    }

    fun updatesDir(): File = File(context.cacheDir, "updates").apply { mkdirs() }

    fun apkFile(): File = File(updatesDir(), "update.apk")

    fun isCachedValid(info: UpdateInfo): Boolean {
        val file = apkFile()
        if (!file.isFile) return false
        if (info.size != null && file.length() != info.size) return false
        return runCatching { sha256(file) == info.sha256 }.getOrDefault(false)
    }

    fun download(info: UpdateInfo, onProgress: (downloaded: Long, total: Long?) -> Unit): DownloadResult {
        if (!UpdateParser.isTrustedUrl(info.apkUrl, info.apkName)) {
            return DownloadResult.Failure("Endereço de download inválido")
        }
        val part = File(updatesDir(), "update.apk.part")
        val target = apkFile()
        try {
            part.delete()
            val connection = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "CameraApp/${BuildConfig.VERSION_NAME}")
                instanceFollowRedirects = true
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) return DownloadResult.Failure("Download falhou (HTTP $code)")
                val headerTotal = connection.contentLengthLong.takeIf { it > 0L }
                val total = info.size ?: headerTotal
                if (total != null && total > MAX_BYTES) return DownloadResult.Failure("Arquivo de atualização muito grande")
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastReported = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(part).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            if (downloaded > MAX_BYTES) throw IOException("Arquivo muito grande")
                            if (downloaded - lastReported >= 128 * 1024 || downloaded == total) {
                                lastReported = downloaded
                                onProgress(downloaded, total)
                            }
                        }
                    }
                }
                onProgress(downloaded, total)
                if (info.size != null && downloaded != info.size) {
                    part.delete()
                    return DownloadResult.Failure("Tamanho do arquivo não confere")
                }
                val hash = digest.digest().toHexString()
                if (hash != info.sha256) {
                    part.delete()
                    return DownloadResult.Failure("Integridade do arquivo não confere (SHA-256)")
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                return DownloadResult.Success(target)
            } finally {
                connection.disconnect()
            }
        } catch (e: IOException) {
            part.delete()
            return DownloadResult.Failure("Falha no download: ${e.message ?: "verifique a conexão"}")
        } catch (_: Exception) {
            part.delete()
            return DownloadResult.Failure("Falha ao baixar atualização")
        }
    }

    fun validateArchive(file: File, info: UpdateInfo): String? {
        val pm = context.packageManager
        val archive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(file.absolutePath, 0)
        } ?: return "APK inválido"
        if (archive.packageName != context.packageName) return "Pacote do APK não corresponde ao app"
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archive.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            archive.versionCode
        }
        if (code != info.versionCode) return "Versão do APK não corresponde à atualização"
        if (!sameSigningCertificate(context, file)) return "Assinatura do APK não corresponde ao app instalado"
        return null
    }

    private fun sameSigningCertificate(context: Context, apk: File): Boolean = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val current = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
            val archive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apk.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )?.signingInfo
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)?.signingInfo
            }
            val currentSigners = current?.apkContentsSigners?.map { it.toByteArray().toHexString() }?.toSet().orEmpty()
            val archiveSigners = archive?.apkContentsSigners?.map { it.toByteArray().toHexString() }?.toSet().orEmpty()
            currentSigners.isNotEmpty() && currentSigners == archiveSigners
        } else {
            @Suppress("DEPRECATION")
            val current = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            @Suppress("DEPRECATION")
            val archive = pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNATURES)?.signatures
            val currentSigners = current?.map { it.toByteArray().toHexString() }?.toSet().orEmpty()
            val archiveSigners = archive?.map { it.toByteArray().toHexString() }?.toSet().orEmpty()
            currentSigners.isNotEmpty() && currentSigners == archiveSigners
        }
    }.getOrDefault(false)

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHexString()
    }

    private companion object {
        const val MAX_BYTES = 300L * 1024 * 1024
    }
}
