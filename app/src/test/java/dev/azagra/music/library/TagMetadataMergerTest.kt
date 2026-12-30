package dev.azagra.music.library

import com.kyant.taglib.AudioProperties
import com.kyant.taglib.Picture
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagMetadataMergerTest {

    @Test
    fun preservesExistingNonCoreTagsWhenUpdatingMetadata() {
        val existing = mapOf(
            "TITLE" to arrayOf("Old Title"),
            "artist" to arrayOf("Old Artist"),
            "ALBUM" to arrayOf("Old Album"),
            "GENRE" to arrayOf("Rock"),
            "TRACKNUMBER" to arrayOf("3/12"),
            "DISCNUMBER" to arrayOf("1"),
            "REPLAYGAIN_TRACK_GAIN" to arrayOf("-6.42 dB"),
            "REPLAYGAIN_TRACK_PEAK" to arrayOf("0.987654"),
            "LYRICS" to arrayOf("[00:10.00]Hello"),
        )

        val merged = TagMetadataMerger.mergeProperties(
            existing = existing,
            title = "New Title",
            artist = "New Artist",
            album = "New Album",
            genre = "Jazz",
        )

        assertArrayEquals(arrayOf("New Title"), merged["TITLE"])
        assertArrayEquals(arrayOf("New Artist"), merged["ARTIST"])
        assertArrayEquals(arrayOf("New Album"), merged["ALBUM"])
        assertArrayEquals(arrayOf("Jazz"), merged["GENRE"])
        assertNull("Lowercase duplicate key must be replaced", merged["artist"])

        // Preserved tags
        assertArrayEquals(arrayOf("3/12"), merged["TRACKNUMBER"])
        assertArrayEquals(arrayOf("1"), merged["DISCNUMBER"])
        assertArrayEquals(arrayOf("-6.42 dB"), merged["REPLAYGAIN_TRACK_GAIN"])
        assertArrayEquals(arrayOf("0.987654"), merged["REPLAYGAIN_TRACK_PEAK"])
        assertArrayEquals(arrayOf("[00:10.00]Hello"), merged["LYRICS"])
    }

    @Test
    fun replacesFrontCoverWhileKeepingSecondaryPictures() {
        val oldFront = Picture(byteArrayOf(1, 2, 3), "old", "Front Cover", "image/jpeg")
        val backCover = Picture(byteArrayOf(4, 5, 6), "back", "Back Cover", "image/png")
        val newCoverBytes = byteArrayOf(9, 8, 7, 6)

        val updated = TagMetadataMerger.replaceFrontCover(
            existingPictures = listOf(oldFront, backCover),
            newCoverData = newCoverBytes,
            mimeType = "image/jpeg",
        )

        assertEquals(2, updated.size)
        assertEquals("Front Cover", updated[0].pictureType)
        assertArrayEquals(newCoverBytes, updated[0].data)
        assertEquals("Back Cover", updated[1].pictureType)
        assertArrayEquals(byteArrayOf(4, 5, 6), updated[1].data)
    }

    @Test
    fun detectsImageMagicBytes() {
        assertEquals("image/jpeg", TagMetadataMerger.detectImageMimeType(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertEquals("image/png", TagMetadataMerger.detectImageMimeType(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertEquals("image/webp", TagMetadataMerger.detectImageMimeType("RIFF1234WEBP".toByteArray()))
        assertNull(TagMetadataMerger.detectImageMimeType(byteArrayOf(0x00, 0x01, 0x02)))
    }

    @Test
    fun verifiesAudioIntegrityBeforeAndAfterWrite() {
        val baseline = AudioProperties(length = 240_000, bitrate = 1411, sampleRate = 96_000, channels = 2)
        val intact = AudioProperties(length = 240_000, bitrate = 1411, sampleRate = 96_000, channels = 2)
        val zeroDuration = AudioProperties(length = 0, bitrate = 1411, sampleRate = 96_000, channels = 2)
        val alteredRate = AudioProperties(length = 240_000, bitrate = 1411, sampleRate = 44_100, channels = 2)
        val alteredChannels = AudioProperties(length = 240_000, bitrate = 1411, sampleRate = 96_000, channels = 1)

        assertTrue(TagMetadataMerger.isAudioIntact(baseline, intact))
        assertFalse(TagMetadataMerger.isAudioIntact(baseline, null))
        assertFalse(TagMetadataMerger.isAudioIntact(baseline, zeroDuration))
        assertFalse(TagMetadataMerger.isAudioIntact(baseline, alteredRate))
        assertFalse(TagMetadataMerger.isAudioIntact(baseline, alteredChannels))
    }
}
