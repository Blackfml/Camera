package br.com.camera.app.updater

import org.json.JSONArray
import org.json.JSONObject

const val UPDATE_RELEASE_API = "https://api.github.com/repos/Blackfml/Camera/releases/latest"
const val UPDATE_REPO_PREFIX = "https://github.com/Blackfml/Camera/releases/download/"
const val UPDATE_MANIFEST_ASSET = "update.json"

data class UpdateAsset(
    val name: String,
    val url: String,
    val size: Long = 0L
)

data class ReleaseInfo(
    val tagName: String,
    val body: String,
    val assets: List<UpdateAsset>
)

data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apk: String,
    val sha256: String,
    val size: Long?,
    val notes: String?
)

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkName: String,
    val apkUrl: String,
    val sha256: String,
    val size: Long?,
    val notes: String
)

internal fun ByteArray.toHexString(): String {
    val digits = "0123456789abcdef"
    val out = StringBuilder(size * 2)
    for (byte in this) {
        val value = byte.toInt() and 0xFF
        out.append(digits[value ushr 4])
        out.append(digits[value and 0x0F])
    }
    return out.toString()
}

object UpdateParser {
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
    private val VERSION_NAME_REGEX = Regex("^[0-9A-Za-z._+-]{1,32}$")

    fun parseRelease(json: String): ReleaseInfo? = runCatching {
        val obj = JSONObject(json)
        if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) return null
        val tag = obj.stringOrEmpty("tag_name")
        if (tag.isEmpty()) return null
        val body = obj.stringOrEmpty("body")
        val assetsJson = obj.optJSONArray("assets") ?: JSONArray()
        val assets = buildList {
            for (i in 0 until assetsJson.length()) {
                val asset = assetsJson.optJSONObject(i) ?: continue
                val name = asset.stringOrEmpty("name")
                val url = asset.stringOrEmpty("browser_download_url")
                if (name.isNotEmpty() && url.isNotEmpty()) {
                    add(UpdateAsset(name, url, asset.optLong("size", 0L)))
                }
            }
        }
        ReleaseInfo(tag, body, assets)
    }.getOrNull()

    fun parseManifest(json: String): UpdateManifest? = runCatching {
        val obj = JSONObject(json)
        val versionCode = obj.optInt("versionCode", 0)
        val versionName = obj.stringOrEmpty("versionName")
        val apk = obj.stringOrEmpty("apk")
        val sha256 = obj.stringOrEmpty("sha256").lowercase()
        val size = if (obj.has("size") && !obj.isNull("size")) {
            obj.optLong("size", 0L).takeIf { it > 0L }
        } else null
        val notes = obj.stringOrEmpty("notes").takeIf { it.isNotEmpty() }
        if (versionCode <= 0) return null
        if (!VERSION_NAME_REGEX.matches(versionName)) return null
        if (apk.isEmpty() || !apk.endsWith(".apk") || apk.contains('/') || apk.contains('\\') || apk.contains("..")) return null
        if (!SHA256_REGEX.matches(sha256)) return null
        UpdateManifest(versionCode, versionName, apk, sha256, size, notes)
    }.getOrNull()

    fun findManifestAsset(release: ReleaseInfo): UpdateAsset? =
        release.assets.firstOrNull { it.name == UPDATE_MANIFEST_ASSET }

    fun isTrustedUrl(url: String, expectedSuffix: String): Boolean =
        url.startsWith(UPDATE_REPO_PREFIX) && url.endsWith("/$expectedSuffix")

    fun resolveUpdate(release: ReleaseInfo, manifest: UpdateManifest, currentVersionCode: Int): UpdateInfo? {
        if (manifest.versionCode <= currentVersionCode) return null
        val asset = release.assets.firstOrNull { it.name == manifest.apk } ?: return null
        if (!isTrustedUrl(asset.url, manifest.apk)) return null
        return UpdateInfo(
            versionCode = manifest.versionCode,
            versionName = manifest.versionName,
            apkName = manifest.apk,
            apkUrl = asset.url,
            sha256 = manifest.sha256,
            size = manifest.size ?: asset.size.takeIf { it > 0L },
            notes = manifest.notes ?: release.body
        )
    }

    private fun JSONObject.stringOrEmpty(key: String): String {
        val value = opt(key)
        return if (value == null || value == JSONObject.NULL) "" else value.toString().trim()
    }
}
