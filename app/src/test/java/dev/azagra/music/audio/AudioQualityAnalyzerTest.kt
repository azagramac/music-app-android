package dev.azagra.music.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AudioQualityAnalyzerTest {

    @Test
    fun padded24BitSamplesWithZeroLow8Bits_detectedAs16BitEffectiveDepth() {
        // 16-bit audio shifted left by 8 bits into 24-bit container
        val padded = IntArray(8192) { i -> ((i * 137) and 0xFFFF) shl 8 }
        assertEquals(16, AudioQualityAnalyzer.analyzeEffectiveBitDepth24(padded))

        val verdict = AudioQualityAnalyzer.classifyQuality(
            sampleRateHz = 44_100,
            declaredBitDepth = 24,
            isLosslessContainer = true,
            effectiveBitDepth = 16,
            spectralCutoffHz = 22_050,
        )
        assertEquals(RealQualityVerdict.PADDED_BIT_DEPTH, verdict)
    }

    @Test
    fun genuine24BitSamplesWithActiveLowBits_detectedAs24BitEffectiveDepth() {
        val genuine = IntArray(8192) { i -> (i * 137) and 0xFFFFFF }
        assertEquals(24, AudioQualityAnalyzer.analyzeEffectiveBitDepth24(genuine))
    }

    @Test
    fun synthetic44100HzSignalBandLimitedAt16kHz_detectedAsSuspectTranscode() {
        val sr = 44_100
        val samples = buildMultiToneSignal(
            sampleRateHz = sr,
            durationSamples = 32_768,
            maxFreqHz = 16_000,
        )
        val cutoff = AudioQualityAnalyzer.detectSpectralCutoffFromMono(samples, sr)
        assertNotNull(cutoff)
        assertTrue("Expected cutoff around 16 kHz (< 19 kHz), got $cutoff Hz", cutoff!! in 15_000..18_500)

        val verdict = AudioQualityAnalyzer.classifyQuality(
            sampleRateHz = sr,
            declaredBitDepth = 16,
            isLosslessContainer = true,
            effectiveBitDepth = 16,
            spectralCutoffHz = cutoff,
        )
        assertEquals(RealQualityVerdict.SUSPECT_TRANSCODE, verdict)
    }

    @Test
    fun synthetic44100HzFullBandwidthSignal_detectedAsGenuine() {
        val sr = 44_100
        val samples = buildMultiToneSignal(
            sampleRateHz = sr,
            durationSamples = 32_768,
            maxFreqHz = 21_500,
        )
        val cutoff = AudioQualityAnalyzer.detectSpectralCutoffFromMono(samples, sr)
        assertNotNull(cutoff)
        assertTrue("Expected full-band cutoff >= 19 kHz, got $cutoff Hz", cutoff!! >= 19_000)

        val verdict = AudioQualityAnalyzer.classifyQuality(
            sampleRateHz = sr,
            declaredBitDepth = 16,
            isLosslessContainer = true,
            effectiveBitDepth = 16,
            spectralCutoffHz = cutoff,
        )
        assertEquals(RealQualityVerdict.GENUINE, verdict)
    }

    @Test
    fun synthetic96000HzSignalBandLimitedAt20kHz_detectedAsUpsampledSuspect() {
        val sr = 96_000
        val samples = buildMultiToneSignal(
            sampleRateHz = sr,
            durationSamples = 32_768,
            maxFreqHz = 20_000,
        )
        val cutoff = AudioQualityAnalyzer.detectSpectralCutoffFromMono(samples, sr)
        assertNotNull(cutoff)
        assertTrue("Expected cutoff < 24 kHz for upsampled 96k signal, got $cutoff Hz", cutoff!! < 24_000)

        val verdict = AudioQualityAnalyzer.classifyQuality(
            sampleRateHz = sr,
            declaredBitDepth = 24,
            isLosslessContainer = true,
            effectiveBitDepth = 24,
            spectralCutoffHz = cutoff,
        )
        assertEquals(RealQualityVerdict.UPSAMPLED_SUSPECT, verdict)
    }

    @Test
    fun lossySourceAlwaysReturnsLossySourceVerdict() {
        val verdict = AudioQualityAnalyzer.classifyQuality(
            sampleRateHz = 44_100,
            declaredBitDepth = 16,
            isLosslessContainer = false,
            effectiveBitDepth = 16,
            spectralCutoffHz = 16_000,
        )
        assertEquals(RealQualityVerdict.LOSSY_SOURCE, verdict)
    }

    private fun buildMultiToneSignal(
        sampleRateHz: Int,
        durationSamples: Int,
        maxFreqHz: Int,
    ): FloatArray {
        val out = FloatArray(durationSamples)
        // Sum of evenly spaced tones every 250 Hz from 500 Hz up to maxFreqHz
        val freqs = ArrayList<Double>()
        var f = 500
        while (f <= maxFreqHz) {
            freqs.add(f.toDouble())
            f += 250
        }
        val amp = (0.7 / freqs.size.toDouble())
        for (n in 0 until durationSamples) {
            var acc = 0.0
            val t = n.toDouble() / sampleRateHz.toDouble()
            for (i in freqs.indices) {
                acc += sin(2.0 * PI * freqs[i] * t + (i * 0.7))
            }
            out[n] = (acc * amp).toFloat()
        }
        return out
    }
}
