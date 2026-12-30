package dev.azagra.music.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicFolderScopeTest {

    private val primaryRoot = "/storage/emulated/0"
    private val defaultMusic = "/storage/emulated/0/Music"

    @Test
    fun defaultsToStandardMusicDirectoryWhenUnconfigured() {
        assertEquals(
            "/storage/emulated/0/Music",
            MusicFolderScope.resolveActiveRootPath(null, primaryRoot, defaultMusic),
        )
        assertEquals(
            "/storage/emulated/0/Music",
            MusicFolderScope.resolveActiveRootPath("   ", primaryRoot, defaultMusic),
        )
    }

    @Test
    fun resolvesDirectAbsolutePathAndFileUri() {
        assertEquals(
            "/storage/emulated/0/Audio/FLAC",
            MusicFolderScope.resolveActiveRootPath("/storage/emulated/0/Audio/FLAC/", primaryRoot, defaultMusic),
        )
        assertEquals(
            "/storage/emulated/0/Mi Musica/HiRes",
            MusicFolderScope.resolveActiveRootPath("file:///storage/emulated/0/Mi%20Musica/HiRes", primaryRoot, defaultMusic),
        )
    }

    @Test
    fun resolvesSafPrimaryAndExternalSdTreeUris() {
        val primarySaf = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FHiRes"
        assertEquals(
            "/storage/emulated/0/Music/HiRes",
            MusicFolderScope.resolveActiveRootPath(primarySaf, primaryRoot, defaultMusic),
        )

        val sdSaf = "content://com.android.externalstorage.documents/tree/9016-4EF8%3AFLAC%20Library"
        assertEquals(
            "/storage/9016-4EF8/FLAC Library",
            MusicFolderScope.resolveActiveRootPath(sdSaf, primaryRoot, defaultMusic),
        )
    }

    @Test
    fun strictlyAllowsOnlyFilesInsideConfiguredDirectoryAndSubdirectories() {
        val root = "/storage/emulated/0/Music"

        assertTrue(MusicFolderScope.isPathAllowed("/storage/emulated/0/Music/track.flac", root))
        assertTrue(MusicFolderScope.isPathAllowed("/storage/emulated/0/Music/Album/01.mp3", root))
        assertTrue(MusicFolderScope.isPathAllowed("/storage/emulated/0/music/sub/02.m4a", root))

        assertFalse(MusicFolderScope.isPathAllowed("/storage/emulated/0/Music2/track.flac", root))
        assertFalse(MusicFolderScope.isPathAllowed("/storage/emulated/0/Download/track.mp3", root))
        assertFalse(MusicFolderScope.isPathAllowed("/storage/emulated/0/Documents/track.flac", root))
        assertFalse(MusicFolderScope.isPathAllowed("/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/AUD.opus", root))
        assertFalse(MusicFolderScope.isPathAllowed("", root))
        assertFalse(MusicFolderScope.isPathAllowed(null, root))
    }
}
