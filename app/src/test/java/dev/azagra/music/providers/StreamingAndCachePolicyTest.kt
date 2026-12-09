package dev.azagra.music.providers

import dev.azagra.music.audio.AdaptiveLoadControlFactory
import dev.azagra.music.core.PowerPolicyState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingAndCachePolicyTest {

    @Test
    fun stableCacheKey_ignoresRotatingSubsonicAndJellyfinAuthTokens() {
        val sub1 = "https://nas.local:4533/rest/stream.view?id=tr-42&format=raw&u=jose&t=aaaa1111&s=salt1&v=1.16.1&c=Music&f=json"
        val sub2 = "https://nas.local:4533/rest/stream.view?id=tr-42&format=raw&u=jose&t=bbbb2222&s=salt2&v=1.16.1&c=Music&f=json"
        assertEquals(
            StableAudioCacheKey.buildStableCacheKey(sub1, "prov1", "tr-42"),
            StableAudioCacheKey.buildStableCacheKey(sub2, "prov1", "tr-42"),
        )

        val jf1 = "https://jellyfin.local/Audio/999/stream?static=true&api_key=tokenA"
        val jf2 = "https://jellyfin.local/Audio/999/stream?static=true&api_key=tokenB"
        assertEquals(
            StableAudioCacheKey.buildStableCacheKey(jf1, "jf1", "999"),
            StableAudioCacheKey.buildStableCacheKey(jf2, "jf1", "999"),
        )
    }

    @Test
    fun stableCacheKey_distinguishesDifferentQualityOrFormatParameters() {
        val rawFlac = "https://nas.local/rest/stream.view?id=tr-42&format=raw&t=aaa&s=111"
        val mp3Transcode = "https://nas.local/rest/stream.view?id=tr-42&format=mp3&maxBitRate=128&t=aaa&s=111"
        assertNotEquals(
            StableAudioCacheKey.buildStableCacheKey(rawFlac, "prov1", "tr-42"),
            StableAudioCacheKey.buildStableCacheKey(mp3Transcode, "prov1", "tr-42"),
        )
    }

    @Test
    fun adaptiveLoadControl_selectsSafeRamBoundedProfiles() {
        val mb = 1024 * 1024
        val local = AdaptiveLoadControlFactory.selectBufferProfile(
            isLocalSource = true,
            isLowRamDevice = false,
            memoryClassMb = 512,
            isCarMode = false,
            isScreenInteractive = false,
            isMeteredNetwork = false,
        )
        assertEquals(16 * mb, local.targetBufferBytes)
        assertEquals(120_000, local.maxBufferMs)

        val remoteWifi = AdaptiveLoadControlFactory.selectBufferProfile(
            isLocalSource = false,
            isLowRamDevice = false,
            memoryClassMb = 512,
            isCarMode = false,
            isScreenInteractive = false,
            isMeteredNetwork = false,
        )
        assertEquals(48 * mb, remoteWifi.targetBufferBytes)
        assertEquals(240_000, remoteWifi.maxBufferMs)

        val remoteAuto = AdaptiveLoadControlFactory.selectBufferProfile(
            isLocalSource = false,
            isLowRamDevice = false,
            memoryClassMb = 512,
            isCarMode = true,
            isScreenInteractive = true,
            isMeteredNetwork = false,
        )
        assertEquals(64 * mb, remoteAuto.targetBufferBytes)
        assertEquals(300_000, remoteAuto.maxBufferMs)

        val remoteMetered = AdaptiveLoadControlFactory.selectBufferProfile(
            isLocalSource = false,
            isLowRamDevice = false,
            memoryClassMb = 512,
            isCarMode = true,
            isScreenInteractive = true,
            isMeteredNetwork = true,
        )
        assertEquals(24 * mb, remoteMetered.targetBufferBytes)
    }

    @Test
    fun powerPolicy_blocksPrefetchOnMeteredOrDataSaverUnlessOptIn() {
        val wifi = PowerPolicyState(isMeteredNetwork = false, isDataSaverActive = false)
        assertTrue(wifi.canPrefetchRemoteAudio(allowOnMeteredSetting = false))

        val metered = PowerPolicyState(isMeteredNetwork = true, isDataSaverActive = false)
        assertFalse(metered.canPrefetchRemoteAudio(allowOnMeteredSetting = false))
        assertTrue(metered.canPrefetchRemoteAudio(allowOnMeteredSetting = true))

        val dataSaver = PowerPolicyState(isMeteredNetwork = false, isDataSaverActive = true)
        assertFalse(dataSaver.canPrefetchRemoteAudio(allowOnMeteredSetting = false))
        assertTrue(dataSaver.canPrefetchRemoteAudio(allowOnMeteredSetting = true))
    }

    @Test
    fun scrobbleBatchBuilders_formatListenBrainzImportAndCapLastFmAt50() {
        val items = (1..55).map { i ->
            PendingScrobble(
                artist = "Artist $i",
                title = "Track $i",
                album = "Album",
                durationMs = 200_000L,
                trackNumber = i,
                listenedAtSec = 1_700_000_000L + i * 200L,
            )
        }
        val lbJson = ScrobbleManager.buildListenBrainzImportPayloadJson(items.take(3))
        assertTrue(lbJson.contains("\"listen_type\":\"import\""))
        assertTrue(lbJson.contains("Track 1"))
        assertTrue(lbJson.contains("Track 3"))

        val lfmParams = ScrobbleManager.buildLastFmBatchScrobbleParams("key", "sess", items)
        assertEquals("track.scrobble", lfmParams["method"])
        assertEquals("Artist 1", lfmParams["artist[0]"])
        assertEquals("Artist 50", lfmParams["artist[49]"])
        assertFalse(lfmParams.containsKey("artist[50]"))
    }
}
