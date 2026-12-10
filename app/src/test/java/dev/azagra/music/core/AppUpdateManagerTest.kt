package dev.azagra.music.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun isNewerVersion_comparesSemanticVersionsCorrectly() {
        assertTrue(AppUpdateManager.isNewerVersion("v2.2.0", "2.1.1"))
        assertTrue(AppUpdateManager.isNewerVersion("2.1.10", "2.1.2"))
        assertTrue(AppUpdateManager.isNewerVersion("v3.0.0", "2.9.9"))
        assertFalse(AppUpdateManager.isNewerVersion("v2.1.1", "2.1.1"))
        assertFalse(AppUpdateManager.isNewerVersion("2.1.0", "2.1.1"))
        assertFalse(AppUpdateManager.isNewerVersion("1.9.9", "2.0.0"))
    }

    @Test
    fun parseReleaseJson_extractsChangelogAndMatchingFlavorApk() {
        val json = """
            {
              "tag_name": "v2.2.0",
              "name": "Music v2.2.0",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/azagramac/music-app-android/releases/tag/v2.2.0",
              "body": "## What's New\n- Unified Hi-Res audio tier\n- Adaptive 16-bit TPDF dithering\n- **ReplayGain** ITU-R BS.1770-4",
              "assets": [
                {
                  "name": "Music-v2.2.0-foss-release.apk",
                  "browser_download_url": "https://github.com/azagramac/music-app-android/releases/download/v2.2.0/Music-v2.2.0-foss-release.apk",
                  "size": 25000000
                },
                {
                  "name": "Music-v2.2.0-full-release.apk",
                  "browser_download_url": "https://github.com/azagramac/music-app-android/releases/download/v2.2.0/Music-v2.2.0-full-release.apk",
                  "size": 27000000
                }
              ]
            }
        """.trimIndent()

        val fullRelease = AppUpdateManager.parseReleaseJson(json, flavor = "full")
        assertNotNull(fullRelease)
        assertEquals("v2.2.0", fullRelease!!.tagName)
        assertEquals("2.2.0", fullRelease.versionName)
        assertEquals("Music-v2.2.0-full-release.apk", fullRelease.apkFileName)
        assertEquals(27_000_000L, fullRelease.apkSizeBytes)
        assertEquals(3, fullRelease.changelogLines.size)
        assertEquals("ReplayGain ITU-R BS.1770-4", fullRelease.changelogLines[2])

        val fossRelease = AppUpdateManager.parseReleaseJson(json, flavor = "foss")
        assertNotNull(fossRelease)
        assertEquals("Music-v2.2.0-foss-release.apk", fossRelease!!.apkFileName)
    }

    @Test
    fun parseReleaseJson_ignoresDraftsAndPrereleases() {
        val draftJson = """{"tag_name":"v2.3.0","draft":true,"prerelease":false,"assets":[]}"""
        val preJson = """{"tag_name":"v2.3.0-beta1","draft":false,"prerelease":true,"assets":[]}"""
        assertNull(AppUpdateManager.parseReleaseJson(draftJson))
        assertNull(AppUpdateManager.parseReleaseJson(preJson))
    }

    @Test
    fun selectApkAsset_distinguishesFdroidAndReleaseApks() {
        val assets = listOf(
            AppUpdateManager.ReleaseAsset("music-v2.3.0-arm64-v8a-fdroid.apk", "https://example.com/fdroid.apk", 20_000_000L),
            AppUpdateManager.ReleaseAsset("music-v2.3.0-arm64-v8a-release.apk", "https://example.com/release.apk", 22_000_000L),
        )
        assertEquals("music-v2.3.0-arm64-v8a-release.apk", AppUpdateManager.selectApkAsset(assets, "full")?.name)
        assertEquals("music-v2.3.0-arm64-v8a-fdroid.apk", AppUpdateManager.selectApkAsset(assets, "foss")?.name)
    }
}
