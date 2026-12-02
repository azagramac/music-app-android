package dev.azagra.music.tools

import dev.azagra.music.library.CueSheetParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CueSheetParserTest {

    @Test
    fun parseIndexTimestampConvertsFramesAt75Fps() {
        assertEquals(0L, CueSheetParser.parseIndexTimestampMs("00:00:00"))
        assertEquals(65_000L, CueSheetParser.parseIndexTimestampMs("01:05:00"))
        // 37.5 frames ~ 500ms; 15 frames = 200ms
        assertEquals(200L, CueSheetParser.parseIndexTimestampMs("00:00:15"))
        assertEquals(184_507L, CueSheetParser.parseIndexTimestampMs("03:04:38"))
        assertNull(CueSheetParser.parseIndexTimestampMs("invalid"))
    }

    @Test
    fun parseMultiTrackCueSheetExtractsMetadataAndTimestamps() {
        val sampleCue = """
            REM GENRE "Progressive Rock"
            REM DISCNUMBER 2
            PERFORMER "Pink Floyd"
            TITLE "The Dark Side of the Moon"
            FILE "AlbumImage.flac" WAVE
              TRACK 01 AUDIO
                TITLE "Speak to Me"
                PERFORMER "Pink Floyd"
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                TITLE "Breathe (In the Air)"
                INDEX 01 01:13:00
              TRACK 03 AUDIO
                TITLE "Time"
                INDEX 01 04:02:30
        """.trimIndent()

        val parsed = CueSheetParser.parseCueContent(sampleCue)
        assertEquals("The Dark Side of the Moon", parsed.albumTitle)
        assertEquals("Pink Floyd", parsed.albumPerformer)
        assertEquals("Progressive Rock", parsed.genre)
        assertEquals(2, parsed.discNumber)
        assertEquals(3, parsed.tracks.size)

        assertEquals(1, parsed.tracks[0].trackNumber)
        assertEquals("Speak to Me", parsed.tracks[0].title)
        assertEquals(0L, parsed.tracks[0].startMs)

        assertEquals(2, parsed.tracks[1].trackNumber)
        assertEquals("Breathe (In the Air)", parsed.tracks[1].title)
        assertEquals(73_000L, parsed.tracks[1].startMs)

        assertEquals(3, parsed.tracks[2].trackNumber)
        assertEquals(242_400L, parsed.tracks[2].startMs)
        assertEquals("AlbumImage.flac", parsed.tracks[2].fileName)
    }
}
