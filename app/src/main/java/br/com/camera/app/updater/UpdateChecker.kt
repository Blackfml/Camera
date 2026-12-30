package br.com.camera.app.updater

import android.content.Context
import br.com.camera.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed interface UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Failure(val message: String) : UpdateCheckResult
}

class UpdateChecker(private val context: Context) {

    suspend fun check(currentVersionCode: Int): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val releaseJson = fetchText(UPDATE_RELEASE_API, MAX_JSON_BYTES)
            val release = UpdateParser.parseRelease(releaseJson)
                ?: return@withContext UpdateCheckResult.Failure("Resposta do GitHub inválida")
            val manifestAsset = UpdateParser.findManifestAsset(release)
                ?: return@withContext UpdateCheckResult.Failure("A release mais recente não possui update.json")
            if (!UpdateParser.isTrustedUrl(manifestAsset.url, UPDATE_MANIFEST_ASSET)) {
                return@withContext UpdateCheckResult.Failure("Endereço de atualização inválido")
            }
            val manifestJson = fetchText(manifestAsset.url, MAX_JSON_BYTES)
            val manifest = UpdateParser.parseManifest(manifestJson)
                ?: return@withContext UpdateCheckResult.Failure("Metadados de atualização inválidos")
            val info = UpdateParser.resolveUpdate(release, manifest, currentVersionCode)
                ?: return@withContext UpdateCheckResult.UpToDate
            UpdateCheckResult.Available(info)
        } catch (_: IOException) {
            UpdateCheckResult.Failure("Sem conexão com o GitHub")
        } catch (_: Exception) {
            UpdateCheckResult.Failure("Falha ao verificar atualização")
        }
    }

    private fun fetchText(url: String, maxBytes: Int): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "CameraApp/${BuildConfig.VERSION_NAME}")
            instanceFollowRedirects = true
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val builder = StringBuilder()
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val chunk = CharArray(4096)
                while (true) {
                    val read = reader.read(chunk)
                    if (read < 0) break
                    builder.append(chunk, 0, read)
                    if (builder.length > maxBytes) throw IOException("Resposta muito grande")
                }
            }
            return builder.toString()
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val MAX_JSON_BYTES = 256 * 1024
    }
}
