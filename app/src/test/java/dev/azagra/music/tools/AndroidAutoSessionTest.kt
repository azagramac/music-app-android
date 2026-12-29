package dev.azagra.music.tools

import dev.azagra.music.library.CharsetUtils
import dev.azagra.music.library.normalizeForSearch
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.SessionCommand
import dev.azagra.music.hardware.NothingGlyphController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class AndroidAutoSessionTest {

    @Test
    fun androidAutoRootHasFourCleanTabsInExpectedOrder() {
        assertEquals(listOf("recents", "all_songs", "library", "playlists"), MusicService.ANDROID_AUTO_ROOT_TAB_IDS)
    }

    @Test
    fun requiredAndroidAutoLibraryCommandCodesAreDeclared() {
        val codes = MusicService.REQUIRED_ANDROID_AUTO_LIBRARY_COMMAND_CODES.toSet()
        assertTrue(SessionCommand.COMMAND_CODE_LIBRARY_GET_LIBRARY_ROOT in codes)
        assertTrue(SessionCommand.COMMAND_CODE_LIBRARY_GET_CHILDREN in codes)
        assertTrue(SessionCommand.COMMAND_CODE_LIBRARY_GET_ITEM in codes)
        assertTrue(SessionCommand.COMMAND_CODE_LIBRARY_SUBSCRIBE in codes)
        assertTrue(SessionCommand.COMMAND_CODE_LIBRARY_UNSUBSCRIBE in codes)
        assertTrue(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH in codes)
        assertTrue(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT in codes)
    }

    @Test
    fun voiceSearchNormalizesSpanishAndEnglishPrefixes() {
        assertEquals("pink floyd", MusicService.normalizeVoiceQuery("Pon Pink Floyd"))
        assertEquals("daft punk", MusicService.normalizeVoiceQuery("Reproduce Daft Punk"))
        assertEquals("tiesto", MusicService.normalizeVoiceQuery("Play Tiësto"))
        assertEquals("mötley crüe".let { CharsetUtils.normalizeForSearch(it) }, MusicService.normalizeVoiceQuery("Escuchar Mötley Crüe"))
    }

    @Test
    fun extractSongIdHandlesAllAndroidAutoBrowseNamespaces() {
        assertEquals(42L, MusicService.extractSongIdFromMediaId("song_recents_42"))
        assertEquals(77L, MusicService.extractSongIdFromMediaId("song_mostplayed_77"))
        assertEquals(123L, MusicService.extractSongIdFromMediaId("song_remote_subsonic1_123"))
        assertEquals(-999L, MusicService.extractSongIdFromMediaId("song_folder_HiRes_-999"))
        assertEquals(55L, MusicService.extractSongIdFromMediaId("song_album_DarkSide_55"))
        assertEquals(10L, MusicService.extractSongIdFromMediaId("song_allsongs_10"))
    }

    @Test
    fun artworkContentProviderBuildsAndParsesSongPathsStrictly() {
        assertEquals("content://dev.azagra.music.artwork/song/123", ArtworkContentProvider.buildSongArtworkUriString(123L))
        assertEquals("content://dev.azagra.music.artwork/song/-456", ArtworkContentProvider.buildSongArtworkUriString(-456L))
        assertEquals(123L, ArtworkContentProvider.parseSongIdFromPath("/song/123"))
        assertEquals(-456L, ArtworkContentProvider.parseSongIdFromPath("/song/-456"))
        assertNull(ArtworkContentProvider.parseSongIdFromPath(null))
        assertNull(ArtworkContentProvider.parseSongIdFromPath(""))
        assertNull(ArtworkContentProvider.parseSongIdFromPath("/song/"))
        assertNull(ArtworkContentProvider.parseSongIdFromPath("/song/abc"))
        assertNull(ArtworkContentProvider.parseSongIdFromPath("/song/123/extra"))
        assertNull(ArtworkContentProvider.parseSongIdFromPath("/song/../secret"))
        assertNull(ArtworkContentProvider.parseSongIdFromPath("/album/123"))
    }

    @Test
    fun qualityBadgeFormatsHiResHiFiAndSkipsLossy() {
        assertEquals(
            "HI-RES FLAC 24/96",
            MusicService.formatAndroidAutoQualityBadge(true, true, "flac", 24, 96000, detailed = true),
        )
        assertEquals(
            "HI-RES FLAC 24/192",
            MusicService.formatAndroidAutoQualityBadge(true, true, "FLAC", 24, 192000, detailed = true),
        )
        assertEquals(
            "HI-FI FLAC 16/44.1",
            MusicService.formatAndroidAutoQualityBadge(false, true, "flac", 16, 44100, detailed = true),
        )
        assertEquals(
            "HI-RES DSD64",
            MusicService.formatAndroidAutoQualityBadge(true, true, "dsd", 1, 2822400, detailed = true),
        )
        assertEquals(
            "HI-RES FLAC",
            MusicService.formatAndroidAutoQualityBadge(true, true, "flac", 24, 96000, detailed = false),
        )
        assertEquals(
            "HI-FI ALAC",
            MusicService.formatAndroidAutoQualityBadge(false, true, "alac", 16, 44100, detailed = false),
        )
        assertNull(
            MusicService.formatAndroidAutoQualityBadge(false, false, "mp3", 16, 44100, detailed = true),
        )
        assertNull(
            MusicService.formatAndroidAutoQualityBadge(false, false, "aac", 16, 48000, detailed = false),
        )
    }

    @Test
    fun resolveAndroidAutoQualityBadgeClassifiesFromRealSpecsEvenWhenCachedFlagsDisabled() {
        assertEquals(
            "HI-FI FLAC 16/44.1",
            MusicService.resolveAndroidAutoQualityBadgeFromSpecs(
                cachedIsHiRes = false,
                cachedIsHiFi = false,
                format = "FLAC",
                path = "/storage/emulated/0/Music/Time.flac",
                sampleRate = 44_100,
                bitDepth = 16,
                bitrate = 950_000,
                detailed = true,
            ),
        )
        assertEquals(
            "HI-FI FLAC",
            MusicService.resolveAndroidAutoQualityBadgeFromSpecs(
                cachedIsHiRes = false,
                cachedIsHiFi = false,
                format = "FLAC",
                path = "/storage/emulated/0/Music/Time.flac",
                sampleRate = 44_100,
                bitDepth = 16,
                bitrate = 950_000,
                detailed = false,
            ),
        )
        assertEquals(
            "HI-RES FLAC 24/96",
            MusicService.resolveAndroidAutoQualityBadgeFromSpecs(
                cachedIsHiRes = false,
                cachedIsHiFi = false,
                format = "",
                path = "/storage/emulated/0/Music/Master.flac",
                sampleRate = 96_000,
                bitDepth = 24,
                bitrate = 2_800_000,
                detailed = true,
            ),
        )
        assertNull(
            MusicService.resolveAndroidAutoQualityBadgeFromSpecs(
                cachedIsHiRes = false,
                cachedIsHiFi = false,
                format = "MP3",
                path = "/storage/emulated/0/Music/Track.mp3",
                sampleRate = 44_100,
                bitDepth = null,
                bitrate = 320_000,
                detailed = true,
            )
        )
    }

    @Test
    fun albumAndSubtitleFormatPreserveMetadataWhenNoBadge() {
        assertEquals("Animals • HI-RES FLAC 24/96", MusicService.formatAndroidAutoAlbumWithBadge("Animals", "HI-RES FLAC 24/96"))
        assertEquals("Animals", MusicService.formatAndroidAutoAlbumWithBadge("Animals", null))
        assertEquals("HI-RES FLAC 24/96", MusicService.formatAndroidAutoAlbumWithBadge("", "HI-RES FLAC 24/96"))

        assertEquals("Pink Floyd • HI-FI FLAC", MusicService.formatAndroidAutoSubtitleWithBadge("Pink Floyd", "HI-FI FLAC"))
        assertEquals("Pink Floyd", MusicService.formatAndroidAutoSubtitleWithBadge("Pink Floyd", null))
    }

    @Test
    fun androidAutoPackageDetectionMatchesCarAndIgnoresUnrelatedPackages() {
        assertTrue(MusicService.isAndroidAutoPackage("com.google.android.projection.gearhead"))
        assertTrue(MusicService.isAndroidAutoPackage("com.google.android.gms.car"))
        assertTrue(MusicService.isAndroidAutoPackage("com.google.android.apps.auto"))
        assertFalse(MusicService.isAndroidAutoPackage("com.example.cardreader"))
        assertFalse(MusicService.isAndroidAutoPackage("com.android.bluetooth"))
        assertFalse(MusicService.isAndroidAutoPackage("dev.azagra.music"))
    }

    @Test
    fun nothingGlyphSuppressionOnlyBlocksDuringAndroidAuto() {
        assertTrue(NothingGlyphController.shouldIlluminate(enabled = true, suppressedByAndroidAuto = false, isPlaying = true))
        assertFalse(NothingGlyphController.shouldIlluminate(enabled = true, suppressedByAndroidAuto = true, isPlaying = true))
        assertFalse(NothingGlyphController.shouldIlluminate(enabled = true, suppressedByAndroidAuto = false, isPlaying = false))
        assertFalse(NothingGlyphController.shouldIlluminate(enabled = false, suppressedByAndroidAuto = false, isPlaying = true))

        // Transition: Android Auto active -> car exit + Bluetooth headphones connected
        val suppressedInCar = true
        assertFalse(NothingGlyphController.shouldIlluminate(enabled = true, suppressedByAndroidAuto = suppressedInCar, isPlaying = true))
        val suppressedOnHeadphones = false
        assertTrue(NothingGlyphController.shouldIlluminate(enabled = true, suppressedByAndroidAuto = suppressedOnHeadphones, isPlaying = true))
    }

    @Test
    fun nothingGlyphRespectsFlipToGlyphBatterySaverAndLowBattery() {
        // Flip-to-Glyph face-down orientation check (z <= -7.5 m/s²)
        assertTrue(NothingGlyphController.isFaceDown(-9.81f))
        assertTrue(NothingGlyphController.isFaceDown(-7.5f))
        assertFalse(NothingGlyphController.isFaceDown(-7.4f))
        assertFalse(NothingGlyphController.isFaceDown(0f))
        assertFalse(NothingGlyphController.isFaceDown(9.81f))

        // Must be face-down
        assertFalse(
            NothingGlyphController.shouldIlluminate(
                enabled = true,
                suppressedByAndroidAuto = false,
                isPlaying = true,
                isFaceDown = false,
                isPowerSaveMode = false,
                batteryPercent = 85,
            )
        )
        // Blocked in Battery Saver
        assertFalse(
            NothingGlyphController.shouldIlluminate(
                enabled = true,
                suppressedByAndroidAuto = false,
                isPlaying = true,
                isFaceDown = true,
                isPowerSaveMode = true,
                batteryPercent = 85,
            )
        )
        // Blocked below 20% battery (and unknown -1)
        assertFalse(
            NothingGlyphController.shouldIlluminate(
                enabled = true,
                suppressedByAndroidAuto = false,
                isPlaying = true,
                isFaceDown = true,
                isPowerSaveMode = false,
                batteryPercent = 19,
            )
        )
        assertFalse(
            NothingGlyphController.shouldIlluminate(
                enabled = true,
                suppressedByAndroidAuto = false,
                isPlaying = true,
                isFaceDown = true,
                isPowerSaveMode = false,
                batteryPercent = -1,
            )
        )
        // Allowed at exactly 20% when face-down and not in Battery Saver
        assertTrue(
            NothingGlyphController.shouldIlluminate(
                enabled = true,
                suppressedByAndroidAuto = false,
                isPlaying = true,
                isFaceDown = true,
                isPowerSaveMode = false,
                batteryPercent = 20,
            )
        )
    }

    @Test
    fun androidAutoStateClearsOnExitOrBluetoothHeadsetWhenUiModeCarIsFalse() {
        assertTrue(MusicService.resolveAndroidAutoActive(uiModeCar = true, hasLiveCarControllers = false, clearedByExitOrHeadset = false))
        assertTrue(MusicService.resolveAndroidAutoActive(uiModeCar = false, hasLiveCarControllers = true, clearedByExitOrHeadset = false))
        assertFalse(MusicService.resolveAndroidAutoActive(uiModeCar = false, hasLiveCarControllers = true, clearedByExitOrHeadset = true))
        assertTrue(MusicService.resolveAndroidAutoActive(uiModeCar = true, hasLiveCarControllers = false, clearedByExitOrHeadset = true))
    }

    @Test
    fun mediaSessionControllerAccessAllowsTrustedAndRejectsUnknownThirdParty() {
        assertTrue(
            MusicService.isAllowedController(
                ownPackage = "dev.azagra.music",
                callerPackage = "dev.azagra.music",
                isTrusted = false,
                isSystemOrAutoController = false,
            )
        )
        assertTrue(
            MusicService.isAllowedController(
                ownPackage = "dev.azagra.music",
                callerPackage = "com.google.android.projection.gearhead",
                isTrusted = false,
                isSystemOrAutoController = true,
            )
        )
        assertTrue(
            MusicService.isAllowedController(
                ownPackage = "dev.azagra.music",
                callerPackage = "com.android.systemui",
                isTrusted = true,
                isSystemOrAutoController = false,
            )
        )
        assertFalse(
            MusicService.isAllowedController(
                ownPackage = "dev.azagra.music",
                callerPackage = "com.malicious.thirdparty",
                isTrusted = false,
                isSystemOrAutoController = false,
            )
        )
    }

    @Test
    fun artworkProviderAccessAllowsOwnAppSystemAndAutoButRejectsThirdParty() {
        assertTrue(
            ArtworkContentProvider.isAllowedCaller(
                ownPackage = "dev.azagra.music",
                ownUid = 10200,
                callingUid = 10200,
                callingPackage = null,
            )
        )
        assertTrue(
            ArtworkContentProvider.isAllowedCaller(
                ownPackage = "dev.azagra.music",
                ownUid = 10200,
                callingUid = 1000,
                callingPackage = null,
            )
        )
        assertTrue(
            ArtworkContentProvider.isAllowedCaller(
                ownPackage = "dev.azagra.music",
                ownUid = 10200,
                callingUid = 10300,
                callingPackage = "com.google.android.projection.gearhead",
            )
        )
        assertFalse(
            ArtworkContentProvider.isAllowedCaller(
                ownPackage = "dev.azagra.music",
                ownUid = 10200,
                callingUid = 10400,
                callingPackage = "com.random.scraper",
            )
        )
        assertFalse(
            ArtworkContentProvider.isAllowedCaller(
                ownPackage = "dev.azagra.music",
                ownUid = 10200,
                callingUid = 10400,
                callingPackage = null,
            )
        )
    }
}
