package dev.azagra.music.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun isNewerVersion_comparesSemanticAndPrereleaseVersionsCorrectly() {
        assertTrue(AppUpdateManager.isNewerVersion("v2.2.0", "2.1.1"))
        assertTrue(AppUpdateManager.isNewerVersion("2.1.10", "2.1.2"))
        assertTrue(AppUpdateManager.isNewerVersion("v3.0.0", "2.9.9"))
        assertTrue(AppUpdateManager.isNewerVersion("v2.4.1", "2.4.1-testing.15"))
        assertTrue(AppUpdateManager.isNewerVersion("v2.4.1-testing.16", "2.4.1-testing.15"))
        assertTrue(AppUpdateManager.isNewerVersion("v2.4.1-develop.20", "2.4.1-testing.15"))
        assertFalse(AppUpdateManager.isNewerVersion("v2.1.1", "2.1.1"))
        assertFalse(AppUpdateManager.isNewerVersion("2.1.0", "2.1.1"))
        assertFalse(AppUpdateManager.isNewerVersion("1.9.9", "2.0.0"))
        assertFalse(AppUpdateManager.isNewerVersion("v2.4.1-testing.5", "2.4.1"))
    }

    @Test
    fun otaVersion_ordersPrereleaseAndStableChannelsDeterministically() {
        val alpha = OtaVersion.parse("v2.4.1-alpha.1")!!
        val beta = OtaVersion.parse("v2.4.1-beta.2")!!
        val rc = OtaVersion.parse("v2.4.1-rc1")!!
        val testing1 = OtaVersion.parse("v2.4.1-testing.10")!!
        val testing2 = OtaVersion.parse("v2.4.1-testing.11")!!
        val stable = OtaVersion.parse("v2.4.1")!!

        assertTrue(alpha.isPreRelease)
        assertFalse(stable.isPreRelease)
        assertTrue(alpha < beta)
        assertTrue(beta < rc)
        assertTrue(rc < testing1)
        assertTrue(testing1 < testing2)
        assertTrue(testing2 < stable)
    }

    @Test
    fun otaReleaseSelector_selectsStableOnlyForStableInstallations() {
        val installed = OtaVersion.parse("2.4.0")!!
        val releases = listOf(
            releaseInfo("v2.4.1-testing.4", isPre = true),
            releaseInfo("v2.4.0", isPre = false),
        )
        assertNull(OtaReleaseSelector.select(installed, releases))

        val withNewStable = releases + releaseInfo("v2.4.1", isPre = false)
        val selected = OtaReleaseSelector.select(installed, withNewStable)
        assertNotNull(selected)
        assertEquals("v2.4.1", selected!!.tagName)
        assertNull(selected.stableSwitchOption)
    }

    @Test
    fun otaReleaseSelector_preventsDowngradeAndOffersNonDowngradeStableSwitchOnPrerelease() {
        val installedPre = OtaVersion.parse("2.4.1-testing.5")!!
        val olderStable = releaseInfo("v2.4.0", isPre = false)
        val newerPreSameBase = releaseInfo("2.4.1-testing.6", isPre = true)

        // Older stable v2.4.0 must NOT be offered as stableSwitchOption (prevents versionCode downgrade)
        val step1 = OtaReleaseSelector.select(installedPre, listOf(olderStable, newerPreSameBase))
        assertNotNull(step1)
        assertEquals("2.4.1-testing.6", step1!!.tagName)
        assertNull(step1.stableSwitchOption)

        // Once v2.4.1 stable is published (same base 2.4.1 -> compatible versionCode), pre-release graduates cleanly
        val graduatedStable = releaseInfo("v2.4.1", isPre = false)
        val step2 = OtaReleaseSelector.select(OtaVersion.parse("2.4.1-testing.6")!!, listOf(olderStable, graduatedStable))
        assertNotNull(step2)
        assertEquals("v2.4.1", step2!!.tagName)
        assertFalse(step2.isPrerelease)

        // If user is on 2.4.1-testing.6 and both v2.4.1 stable and v2.4.2-testing.1 exist, offer 2.4.2-testing.1 + Switch to v2.4.1 stable
        val nextBasePre = releaseInfo("v2.4.2-testing.1", isPre = true)
        val step3 = OtaReleaseSelector.select(
            OtaVersion.parse("2.4.1-testing.6")!!,
            listOf(graduatedStable, nextBasePre),
        )
        assertNotNull(step3)
        assertEquals("v2.4.2-testing.1", step3!!.tagName)
        assertEquals("v2.4.1", step3.stableSwitchOption?.tagName)
    }

    @Test
    fun otaVersionFileState_enforces48hSnoozeAndAvoidsRedundantNandWrites() {
        val t0 = 1_700_000_000_000L
        val state = OtaVersionFileState(
            installedVersion = "2.4.0",
            checkedAtMs = t0,
            updateAvailable = true,
            remoteVersion = "2.4.1",
            dismissed = true,
            dismissedAtMs = t0,
        )
        val roundTrip = OtaVersionFileState.parse(state.serialize())
        assertEquals(state, roundTrip)

        // Suppressed within 48 hours for the same remoteVersion
        assertFalse(
            OtaVersionFileState.shouldShowDialog(
                existing = roundTrip,
                installedVersion = "2.4.0",
                remoteVersion = "2.4.1",
                nowMs = t0 + 24L * 3600_000L,
            )
        )
        // Re-shown after 48 hours
        assertTrue(
            OtaVersionFileState.shouldShowDialog(
                existing = roundTrip,
                installedVersion = "2.4.0",
                remoteVersion = "2.4.1",
                nowMs = t0 + OtaVersionFileState.DISMISS_DURATION_MS + 1L,
            )
        )
        // Re-shown immediately when a newer remote version arrives
        assertTrue(
            OtaVersionFileState.shouldShowDialog(
                existing = roundTrip,
                installedVersion = "2.4.0",
                remoteVersion = "2.4.2",
                nowMs = t0 + 1_000L,
            )
        )

        // Only checkedAtMs changed -> zero NAND write
        val onlyTimestampChanged = state.copy(checkedAtMs = t0 + 60_000L)
        assertFalse(OtaVersionFileState.hasSignificantChange(state, onlyTimestampChanged))
        assertTrue(OtaVersionFileState.hasSignificantChange(state, state.copy(dismissed = false)))
    }

    @Test
    fun parseReleaseJson_extractsChangelogSha256AndMatchingFlavorApk() {
        val json = """
            {
              "tag_name": "v2.4.1",
              "name": "Music v2.4.1",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/azagramac/music-app-android/releases/tag/v2.4.1",
              "body": "## What's Changed\n- Unified Hi-Res audio tier\n- Adaptive 16-bit TPDF dithering\n- **ReplayGain** ITU-R BS.1770-4\n\n**Full Changelog**: https://github.com/azagramac/music-app-android/compare/v2.4.0...v2.4.1",
              "assets": [
                {
                  "name": "music-v2.4.1-arm64-v8a-fdroid.apk",
                  "browser_download_url": "https://example.com/music-v2.4.1-arm64-v8a-fdroid.apk",
                  "size": 25000000
                },
                {
                  "name": "music-v2.4.1-arm64-v8a-fdroid.apk.sha256",
                  "browser_download_url": "https://example.com/music-v2.4.1-arm64-v8a-fdroid.apk.sha256",
                  "size": 98
                },
                {
                  "name": "music-v2.4.1-arm64-v8a-release.apk",
                  "browser_download_url": "https://example.com/music-v2.4.1-arm64-v8a-release.apk",
                  "size": 27000000
                },
                {
                  "name": "music-v2.4.1-arm64-v8a-release.apk.sha256",
                  "browser_download_url": "https://example.com/music-v2.4.1-arm64-v8a-release.apk.sha256",
                  "size": 99
                }
              ]
            }
        """.trimIndent()

        val fullRelease = AppUpdateManager.parseReleaseJson(json, flavor = "full")
        assertNotNull(fullRelease)
        assertEquals("v2.4.1", fullRelease!!.tagName)
        assertEquals("2.4.1", fullRelease.versionName)
        assertEquals("music-v2.4.1-arm64-v8a-release.apk", fullRelease.apkFileName)
        assertEquals("https://example.com/music-v2.4.1-arm64-v8a-release.apk.sha256", fullRelease.sha256DownloadUrl)
        assertEquals(27_000_000L, fullRelease.apkSizeBytes)
        assertEquals(3, fullRelease.changelogLines.size)
        assertEquals("ReplayGain ITU-R BS.1770-4", fullRelease.changelogLines[2])

        val fossRelease = AppUpdateManager.parseReleaseJson(json, flavor = "foss")
        assertNotNull(fossRelease)
        assertEquals("music-v2.4.1-arm64-v8a-fdroid.apk", fossRelease!!.apkFileName)
        assertEquals("https://example.com/music-v2.4.1-arm64-v8a-fdroid.apk.sha256", fossRelease.sha256DownloadUrl)
    }

    @Test
    fun parseReleaseJson_ignoresDraftsAndPrereleasesUnlessAllowed() {
        val draftJson = """{"tag_name":"v2.4.1","draft":true,"prerelease":false,"assets":[]}"""
        val preJson = """{"tag_name":"v2.4.1-testing.3","draft":false,"prerelease":true,"assets":[{"name":"music-v2.4.1-arm64-v8a-develop-3.apk","browser_download_url":"https://example.com/dev.apk","size":100}]}"""
        assertNull(AppUpdateManager.parseReleaseJson(draftJson))
        assertNull(AppUpdateManager.parseReleaseJson(preJson, allowPrerelease = false))

        val allowedPre = AppUpdateManager.parseReleaseJson(preJson, allowPrerelease = true)
        assertNotNull(allowedPre)
        assertTrue(allowedPre!!.isPrerelease)
    }

    @Test
    fun sha256Helpers_parseSha256SumFormatAndVerifyConstantTime() {
        val digest = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        val sha256FileLine = "$digest  music-v2.4.1-arm64-v8a-release.apk\n"
        assertEquals(digest, AppUpdateManager.parseSha256Text(sha256FileLine))
        assertTrue(AppUpdateManager.verifySha256Match(sha256FileLine, digest.uppercase()))
        assertFalse(AppUpdateManager.verifySha256Match(sha256FileLine, digest.replaceRange(0, 1, "f")))
        assertNull(AppUpdateManager.parseSha256Text("not-a-valid-sha256"))
    }

    private fun releaseInfo(tag: String, isPre: Boolean): GitHubReleaseInfo = GitHubReleaseInfo(
        tagName = tag,
        versionName = tag.removePrefix("v"),
        releaseTitle = "Music $tag",
        changelogLines = listOf("Audio & OTA improvements"),
        htmlUrl = "https://github.com/azagramac/music-app-android/releases/tag/$tag",
        apkDownloadUrl = "https://example.com/$tag.apk",
        apkFileName = "music-$tag.apk",
        apkSizeBytes = 25_000_000L,
        isPrerelease = isPre,
        version = OtaVersion.parse(tag),
    )
}
