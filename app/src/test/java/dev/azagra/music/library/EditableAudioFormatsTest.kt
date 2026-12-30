package dev.azagra.music.library

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditableAudioFormatsTest {

    @Test
    fun allowsSupportedAudioFormats() {
        val allowedPaths = listOf(
            "/storage/emulated/0/Music/track.mp3",
            "/storage/emulated/0/Music/track.FLAC",
            "/storage/emulated/0/Music/track.m4a",
            "/storage/emulated/0/Music/track.aac",
            "/storage/emulated/0/Music/track.ogg",
            "/storage/emulated/0/Music/track.opus",
            "/storage/emulated/0/Music/track.aiff",
            "/storage/emulated/0/Music/track.wma",
            "/storage/emulated/0/Music/track.dsf",
            "/storage/emulated/0/Music/track.ape",
            "/storage/emulated/0/Music/track.wv",
        )
        allowedPaths.forEach { path ->
            assertTrue("Expected $path to be editable", EditableAudioFormats.canEditPath(path))
        }
    }

    @Test
    fun strictlyBlocksWavByExtensionAndMimeType() {
        assertFalse(EditableAudioFormats.canEditPath("/storage/emulated/0/Music/master.wav"))
        assertFalse(EditableAudioFormats.canEditPath("/storage/emulated/0/Music/MASTER.WAV"))
        assertFalse(EditableAudioFormats.canEditPath("/storage/emulated/0/Music/master.wave"))
        assertFalse(EditableAudioFormats.canEdit("wav", "audio/wav"))
        assertFalse(EditableAudioFormats.canEdit("mp3", "audio/wav"))
        assertFalse(EditableAudioFormats.canEdit("flac", "audio/x-wav"))
        assertFalse(EditableAudioFormats.canEdit(null, "audio/wave"))
        assertFalse(EditableAudioFormats.canEdit(null, "audio/vnd.wave"))
    }

    @Test
    fun blocksUnknownOrBlankPaths() {
        assertFalse(EditableAudioFormats.canEditPath(""))
        assertFalse(EditableAudioFormats.canEditPath(null))
        assertFalse(EditableAudioFormats.canEditPath("/storage/emulated/0/Music/song.mid"))
        assertFalse(EditableAudioFormats.canEditPath("/storage/emulated/0/Music/cover.jpg"))
    }
}
