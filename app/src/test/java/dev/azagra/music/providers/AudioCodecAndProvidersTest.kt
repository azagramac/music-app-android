package dev.azagra.music.providers

import dev.azagra.music.audio.AudioCodecInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioCodecAndProvidersTest {
    @Test
    fun parseDiscAndTrackHandlesEncodedAndExplicitDiscNumbers() {
        val encoded = AudioCodecInspector.parseDiscAndTrack(rawTrack = 2005)
        assertEquals(2, encoded.discNumber)
        assertEquals(5, encoded.trackNumber)

        val tagged = AudioCodecInspector.parseDiscAndTrack(rawTrack = 7, tagDisc = "3/4")
        assertEquals(3, tagged.discNumber)
        assertEquals(7, tagged.trackNumber)

        val mediaStore = AudioCodecInspector.parseDiscAndTrack(rawTrack = 1004, mediaStoreDisc = 2, tagDisc = "1")
        assertEquals(2, mediaStore.discNumber)
        assertEquals(4, mediaStore.trackNumber)
    }

    @Test
    fun subsonicMd5TokenAndAmpacheSha256PassphraseMatchSpec() {
        // Subsonic spec: md5(password + salt) -> md5("sesamec19b2d") = "26719a1196d2a940705a59634eb18eab"
        val token = SubsonicClient.md5SaltedToken("sesame", "c19b2d")
        assertEquals(32, token.length)
        assertEquals("26719a1196d2a940705a59634eb18eab", token)

        val p1 = AmpacheClient.calculatePassphrase("secret", 1700000000L)
        val p2 = AmpacheClient.calculatePassphrase("secret", 1700000000L)
        assertEquals(64, p1.length)
        assertEquals(p1, p2)
    }

    @Test
    fun stableRemoteSongIdIsAlwaysNegativeAndDeterministic() {
        val idA1 = ProvidersManager.stableRemoteSongId("srv-1", "track-42")
        val idA2 = ProvidersManager.stableRemoteSongId("srv-1", "track-42")
        val idB = ProvidersManager.stableRemoteSongId("srv-1", "track-43")
        assertTrue(idA1 < 0L)
        assertTrue(idB < 0L)
        assertEquals(idA1, idA2)
        assertNotEquals(idA1, idB)
    }
}
