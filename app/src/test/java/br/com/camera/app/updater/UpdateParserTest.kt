package br.com.camera.app.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateParserTest {

    private val sha = "a".repeat(64)

    private fun releaseJson(
        tag: String = "v1.9.3",
        body: String = "Notas da release",
        prerelease: Boolean = false,
        manifestUrl: String = "https://github.com/Blackfml/Camera/releases/download/$tag/update.json",
        apkUrl: String = "https://github.com/Blackfml/Camera/releases/download/$tag/camera-release.apk",
        apkSize: Long = 25_000_000L,
        includeManifest: Boolean = true,
        includeApk: Boolean = true
    ): String {
        val assets = buildList {
            if (includeManifest) {
                add("""{"name":"update.json","browser_download_url":"$manifestUrl","size":300}""")
            }
            if (includeApk) {
                add("""{"name":"camera-release.apk","browser_download_url":"$apkUrl","size":$apkSize}""")
            }
        }.joinToString(",")
        return """{"tag_name":"$tag","body":"$body","draft":false,"prerelease":$prerelease,"assets":[$assets]}"""
    }

    private fun manifestJson(
        versionCode: Int = 19,
        versionName: String = "1.9.3",
        apk: String = "camera-release.apk",
        sha256: String = sha,
        size: Long? = 25_000_000L,
        notes: String? = "Correções e melhorias"
    ): String {
        val fields = mutableListOf(
            """"versionCode":$versionCode""",
            """"versionName":"$versionName"""",
            """"apk":"$apk"""",
            """"sha256":"$sha256""""
        )
        if (size != null) fields.add(""""size":$size""")
        if (notes != null) fields.add(""""notes":"$notes"""")
        return "{${fields.joinToString(",")}}"
    }

    @Test
    fun resolveUpdateReturnsAvailableForNewerVersion() {
        val release = UpdateParser.parseRelease(releaseJson())
        assertNotNull(release)
        val manifestAsset = UpdateParser.findManifestAsset(release!!)
        assertEquals("update.json", manifestAsset?.name)
        assertTrue(UpdateParser.isTrustedUrl(manifestAsset!!.url, UPDATE_MANIFEST_ASSET))

        val manifest = UpdateParser.parseManifest(manifestJson())
        assertNotNull(manifest)
        val info = UpdateParser.resolveUpdate(release, manifest!!, currentVersionCode = 18)
        assertNotNull(info)
        assertEquals(19, info!!.versionCode)
        assertEquals("1.9.3", info.versionName)
        assertEquals("camera-release.apk", info.apkName)
        assertEquals(sha, info.sha256)
        assertEquals(25_000_000L, info.size)
        assertEquals("Correções e melhorias", info.notes)
    }

    @Test
    fun sameOrOlderVersionCodeIsNotAnUpdate() {
        val release = UpdateParser.parseRelease(releaseJson())!!
        val same = UpdateParser.parseManifest(manifestJson(versionCode = 18))!!
        val older = UpdateParser.parseManifest(manifestJson(versionCode = 17))!!
        assertNull(UpdateParser.resolveUpdate(release, same, currentVersionCode = 18))
        assertNull(UpdateParser.resolveUpdate(release, older, currentVersionCode = 18))
    }

    @Test
    fun rejectsInvalidSha256() {
        assertNull(UpdateParser.parseManifest(manifestJson(sha256 = "abc")))
        assertNull(UpdateParser.parseManifest(manifestJson(sha256 = "z".repeat(64))))
    }

    @Test
    fun acceptsUppercaseSha256AndNormalizes() {
        val manifest = UpdateParser.parseManifest(manifestJson(sha256 = "A".repeat(64)))
        assertNotNull(manifest)
        assertEquals("a".repeat(64), manifest!!.sha256)
    }

    @Test
    fun rejectsPathTraversalApkName() {
        assertNull(UpdateParser.parseManifest(manifestJson(apk = "../camera-release.apk")))
        assertNull(UpdateParser.parseManifest(manifestJson(apk = "sub/camera-release.apk")))
        assertNull(UpdateParser.parseManifest(manifestJson(apk = "camera-release.bin")))
    }

    @Test
    fun rejectsUntrustedDownloadHosts() {
        val release = UpdateParser.parseRelease(
            releaseJson(apkUrl = "https://evil.example/v1.9.3/camera-release.apk")
        )!!
        val manifest = UpdateParser.parseManifest(manifestJson())!!
        assertNull(UpdateParser.resolveUpdate(release, manifest, currentVersionCode = 18))

        val otherRepo = UpdateParser.parseRelease(
            releaseJson(apkUrl = "https://github.com/Other/Camera/releases/download/v1.9.3/camera-release.apk")
        )!!
        assertNull(UpdateParser.resolveUpdate(otherRepo, manifest, currentVersionCode = 18))
    }

    @Test
    fun rejectsReleaseWithoutMatchingApkAsset() {
        val release = UpdateParser.parseRelease(releaseJson(includeApk = false))!!
        val manifest = UpdateParser.parseManifest(manifestJson())!!
        assertNull(UpdateParser.resolveUpdate(release, manifest, currentVersionCode = 18))
    }

    @Test
    fun rejectsDraftAndPrerelease() {
        assertNull(UpdateParser.parseRelease(releaseJson(prerelease = true)))
        val draft = releaseJson().replace("\"draft\":false", "\"draft\":true")
        assertNull(UpdateParser.parseRelease(draft))
    }

    @Test
    fun fallsBackToReleaseBodyWhenManifestHasNoNotes() {
        val release = UpdateParser.parseRelease(releaseJson(body = "Notas do GitHub"))!!
        val manifest = UpdateParser.parseManifest(manifestJson(notes = null))!!
        val info = UpdateParser.resolveUpdate(release, manifest, currentVersionCode = 18)!!
        assertEquals("Notas do GitHub", info.notes)
    }

    @Test
    fun fallsBackToAssetSizeWhenManifestHasNoSize() {
        val release = UpdateParser.parseRelease(releaseJson(apkSize = 123456L))!!
        val manifest = UpdateParser.parseManifest(manifestJson(size = null))!!
        val info = UpdateParser.resolveUpdate(release, manifest, currentVersionCode = 18)!!
        assertEquals(123456L, info.size)
    }

    @Test
    fun findManifestAssetReturnsNullWhenMissing() {
        val release = UpdateParser.parseRelease(releaseJson(includeManifest = false))!!
        assertNull(UpdateParser.findManifestAsset(release))
    }

    @Test
    fun invalidManifestJsonIsRejected() {
        assertNull(UpdateParser.parseManifest(""))
        assertNull(UpdateParser.parseManifest("{}"))
        assertNull(UpdateParser.parseManifest("""{"versionCode":0,"versionName":"1.9.3","apk":"camera-release.apk","sha256":"$sha"}"""))
        assertFalse(UpdateParser.isTrustedUrl("http://github.com/Blackfml/Camera/releases/download/v1/update.json", "update.json"))
    }
}
