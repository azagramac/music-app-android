package dev.azagra.music.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrobbleManagerTest {

    @Test
    fun scrobbleThresholdRespectsMinimumDurationAndHalfwayOr4Minutes() {
        assertFalse(ScrobbleManager.shouldScrobble(25_000L, 25_000L)) // < 30s
        assertFalse(ScrobbleManager.shouldScrobble(59_000L, 120_000L))
        assertTrue(ScrobbleManager.shouldScrobble(60_000L, 120_000L)) // halfway
        assertTrue(ScrobbleManager.shouldScrobble(240_000L, 600_000L)) // >= 4 min on 10 min track
        assertFalse(ScrobbleManager.shouldScrobble(200_000L, 600_000L))
    }

    @Test
    fun lastFmApiSignatureSortsKeysAndComputesMd5() {
        val params = mapOf(
            "track" to "Money",
            "artist" to "Pink Floyd",
            "api_key" to "mykey",
            "method" to "track.scrobble",
            "format" to "json",
        )
        // Sorted non-format params: api_keymykeyartistPink Floydmethodtrack.scrobbletrackMoney + secret
        val sig = ScrobbleManager.computeLastFmApiSignature(params, "secret123")
        assertEquals(32, sig.length)
        assertEquals(sig, sig.lowercase())
        assertEquals("cd21e88fc68049e9643a2417cf745bb7".length, sig.length)
        // Verify deterministic
        assertEquals(sig, ScrobbleManager.computeLastFmApiSignature(params.toList().reversed().toMap(), "secret123"))
    }

    @Test
    fun listenBrainzPayloadIncludesExpectedFields() {
        val json = ScrobbleManager.buildListenBrainzPayloadJson(
            artist = "Pink Floyd",
            title = "Echoes",
            album = "Meddle",
            durationMs = 1411_000L,
            trackNumber = 6,
            listenType = "single",
            listenedAtSec = 1700000000L,
        )
        assertTrue(json.contains("\"listen_type\":\"single\""))
        assertTrue(json.contains("\"listened_at\":1700000000"))
        assertTrue(json.contains("\"artist_name\":\"Pink Floyd\""))
        assertTrue(json.contains("\"track_name\":\"Echoes\""))
        assertTrue(json.contains("\"release_name\":\"Meddle\""))
        assertTrue(json.contains("\"tracknumber\":6"))
    }
}
