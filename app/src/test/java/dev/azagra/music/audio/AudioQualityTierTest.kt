package dev.azagra.music.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioQualityTierTest {

    @Test
    fun flac24Bit44100Hz1605kbps_strictIsHiFi_catalogIsHiRes() {
        val strictTier = AudioQualityTier.classify(
            format = "FLAC",
            sampleRate = 44_100,
            bitDepth = 24,
            bitrate = 1_605_000,
            isLossless = true,
            extension = "flac",
            criterion = HiResCriterion.STRICT,
        )
        val catalogTier = AudioQualityTier.classify(
            format = "FLAC",
            sampleRate = 44_100,
            bitDepth = 24,
            bitrate = 1_605_000,
            isLossless = true,
            extension = "flac",
            criterion = HiResCriterion.CATALOG,
        )

        assertEquals(AudioQualityTier.HI_FI, strictTier)
        assertEquals(AudioQualityTier.HI_RES, catalogTier)
    }

    @Test
    fun flac16Bit44100Hz1079kbps_isHiFiInBothCriteria() {
        val strictTier = AudioQualityTier.classify(
            format = "FLAC",
            sampleRate = 44_100,
            bitDepth = 16,
            bitrate = 1_079_000,
            isLossless = true,
            extension = "flac",
            criterion = HiResCriterion.STRICT,
        )
        val catalogTier = AudioQualityTier.classify(
            format = "FLAC",
            sampleRate = 44_100,
            bitDepth = 16,
            bitrate = 1_079_000,
            isLossless = true,
            extension = "flac",
            criterion = HiResCriterion.CATALOG,
        )

        assertEquals(AudioQualityTier.HI_FI, strictTier)
        assertEquals(AudioQualityTier.HI_FI, catalogTier)
    }

    @Test
    fun mp3320kbps44100Hz_isHqInBothCriteria() {
        val strictTier = AudioQualityTier.classify(
            format = "MP3",
            sampleRate = 44_100,
            bitDepth = null,
            bitrate = 320_000,
            isLossless = false,
            extension = "mp3",
            criterion = HiResCriterion.STRICT,
        )
        val catalogTier = AudioQualityTier.classify(
            format = "MP3",
            sampleRate = 44_100,
            bitDepth = null,
            bitrate = 320_000,
            isLossless = false,
            extension = "mp3",
            criterion = HiResCriterion.CATALOG,
        )

        assertEquals(AudioQualityTier.HQ, strictTier)
        assertEquals(AudioQualityTier.HQ, catalogTier)
    }

    @Test
    fun flac24Bit48000Hz_isHiResInBothCriteria() {
        assertEquals(
            AudioQualityTier.HI_RES,
            AudioQualityTier.classify("FLAC", 48_000, 24, 1_536_000, true, "flac", HiResCriterion.STRICT),
        )
        assertEquals(
            AudioQualityTier.HI_RES,
            AudioQualityTier.classify("FLAC", 48_000, 24, 1_536_000, true, "flac", HiResCriterion.CATALOG),
        )
    }

    @Test
    fun flac16Bit88200Hz_isHiResInBothCriteria() {
        assertEquals(
            AudioQualityTier.HI_RES,
            AudioQualityTier.classify("FLAC", 88_200, 16, 1_900_000, true, "flac", HiResCriterion.STRICT),
        )
        assertEquals(
            AudioQualityTier.HI_RES,
            AudioQualityTier.classify("FLAC", 88_200, 16, 1_900_000, true, "flac", HiResCriterion.CATALOG),
        )
    }

    @Test
    fun dsdFormatsAndExtensions_areAlwaysHiRes() {
        assertEquals(
            AudioQualityTier.HI_RES,
            AudioQualityTier.classify("DSD", null, null, null, null, "dsf", HiResCriterion.STRICT),
        )
        assertEquals(
            AudioQualityTier.HI_RES,
            AudioQualityTier.classify(null, null, null, null, null, ".dff", HiResCriterion.STRICT),
        )
    }

    @Test
    fun highBitrateLosslessAbove2304kbps_isHiRes() {
        assertEquals(
            AudioQualityTier.HI_RES,
            AudioQualityTier.classify("WAV", 44_100, 16, 2_304_000, true, "wav", HiResCriterion.STRICT),
        )
    }

    @Test
    fun lossyFormats_neverBecomeHiResEvenInCatalogMode() {
        assertEquals(
            AudioQualityTier.HQ,
            AudioQualityTier.classify("AAC", 48_000, 24, 256_000, false, "m4a", HiResCriterion.CATALOG),
        )
        assertEquals(
            AudioQualityTier.NONE,
            AudioQualityTier.classify("MP3", 44_100, null, 128_000, false, "mp3", HiResCriterion.STRICT),
        )
    }

    @Test
    fun hiResCriterionFromId_defaultsToStrictOnUnknown() {
        assertEquals(HiResCriterion.STRICT, HiResCriterion.fromId(0))
        assertEquals(HiResCriterion.CATALOG, HiResCriterion.fromId(1))
        assertEquals(HiResCriterion.STRICT, HiResCriterion.fromId(99))
    }
}
