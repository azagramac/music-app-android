package dev.azagra.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

@OptIn(UnstableApi::class)
class ReplayGainAndLoudnessTest {

    @Test
    fun stereo1kHzSineAtMinus23dBfsPeak_measuresMinus23LufsWithin01LuAt48kHz() {
        val sampleRate = 48_000
        val durationSec = 3
        val totalFrames = sampleRate * durationSec
        val amplitude = 10.0.pow(-23.0 / 20.0)
        val analyzer = LoudnessAnalyzer(sampleRateHz = sampleRate, channelCount = 2)

        val chunkFrames = 4096
        val buf = FloatArray(chunkFrames * 2)
        var frameIdx = 0
        while (frameIdx < totalFrames) {
            val count = minOf(chunkFrames, totalFrames - frameIdx)
            for (i in 0 until count) {
                val s = (amplitude * sin(2.0 * PI * 1000.0 * (frameIdx + i) / sampleRate.toDouble())).toFloat()
                buf[i * 2] = s
                buf[i * 2 + 1] = s
            }
            analyzer.processInterleavedFloat(buf, count)
            frameIdx += count
        }

        val result = analyzer.finish()
        assertNotNull(result)
        assertEquals(-23.0, result!!.integratedLoudnessLufs, 0.1)
        assertEquals(-23.0, result.truePeakDbtp, 0.25)
    }

    @Test
    fun stereo1kHzSineAtMinus23dBfsPeak_measuresMinus23LufsWithin01LuAt44100Hz() {
        val sampleRate = 44_100
        val durationSec = 3
        val totalFrames = sampleRate * durationSec
        val amplitude = 10.0.pow(-23.0 / 20.0)
        val analyzer = LoudnessAnalyzer(sampleRateHz = sampleRate, channelCount = 2)

        val buf = FloatArray(4096 * 2)
        var frameIdx = 0
        while (frameIdx < totalFrames) {
            val count = minOf(4096, totalFrames - frameIdx)
            for (i in 0 until count) {
                val s = (amplitude * sin(2.0 * PI * 1000.0 * (frameIdx + i) / sampleRate.toDouble())).toFloat()
                buf[i * 2] = s
                buf[i * 2 + 1] = s
            }
            analyzer.processInterleavedFloat(buf, count)
            frameIdx += count
        }

        val result = analyzer.finish()
        assertNotNull(result)
        assertEquals(-23.0, result!!.integratedLoudnessLufs, 0.1)
    }

    @Test
    fun oversampledTruePeakDetectsInterSampleOversAbove0dBfs() {
        val analyzer = LoudnessAnalyzer(sampleRateHz = 44_100, channelCount = 1)
        // Classic fs/4 sine at 45° phase: samples are +/-0.7071? No, at peak amplitude 1.0 scaled by sqrt(2)
        // With sample values [+1.0, +1.0, -1.0, -1.0], the reconstructed continuous wave peaks at ~+1.414 (+3 dBTP)
        val pattern = floatArrayOf(1.0f, 1.0f, -1.0f, -1.0f)
        val buf = FloatArray(4096) { pattern[it % 4] }
        analyzer.processInterleavedFloat(buf, buf.size)
        val result = analyzer.finish()
        assertNotNull(result)
        assertTrue(
            "Expected 4x true peak > +1.0 dBTP for inter-sample over pattern, got ${result!!.truePeakDbtp}",
            result.truePeakDbtp > 1.0,
        )
    }

    @Test
    fun computedGainRespectsTruePeakLimitAndNormalizesLoudAndQuietTracksWithin1Lu() {
        // Track A: loud master at -9.5 LUFS, peak -0.2 dBTP
        val gainA = ReplayGainCalculator.computeGainDb(
            mode = ReplayGainMode.TRACK,
            targetLufs = -18.0,
            preventClipping = true,
            trackLoudnessLufs = -9.5,
            trackTruePeakDbtp = -0.2,
        )
        assertEquals(-8.5, gainA, 1e-6)
        assertTrue("Track A peak after gain must stay <= -1.0 dBTP", -0.2 + gainA <= -1.0 + 1e-6)

        // Track B: quiet classical master at -26.0 LUFS, peak -12.0 dBTP (plenty of headroom)
        val gainB = ReplayGainCalculator.computeGainDb(
            mode = ReplayGainMode.TRACK,
            targetLufs = -18.0,
            preventClipping = true,
            trackLoudnessLufs = -26.0,
            trackTruePeakDbtp = -12.0,
        )
        assertEquals(+8.0, gainB, 1e-6)
        val normalizedA = -9.5 + gainA
        val normalizedB = -26.0 + gainB
        assertTrue("Normalized loudness difference must be < 1 LU", abs(normalizedA - normalizedB) < 0.1)

        // Track C: dynamic classical track at -26.0 LUFS with high peak -2.0 dBTP -> capped to +1.0 dB so peak <= -1.0 dBTP
        val gainC = ReplayGainCalculator.computeGainDb(
            mode = ReplayGainMode.TRACK,
            targetLufs = -18.0,
            preventClipping = true,
            trackLoudnessLufs = -26.0,
            trackTruePeakDbtp = -2.0,
        )
        assertEquals(+1.0, gainC, 1e-6)
        assertTrue("Track C peak after gain must not exceed -1.0 dBTP", -2.0 + gainC <= -1.0 + 1e-6)

        // OFF mode always returns 0 dB
        assertEquals(
            0.0,
            ReplayGainCalculator.computeGainDb(
                mode = ReplayGainMode.OFF,
                trackLoudnessLufs = -9.5,
                trackTruePeakDbtp = -0.2,
            ),
            1e-9,
        )
    }

    @Test
    fun replayGainTagReaderParsesStandardAndOpusR128Formats() {
        val rgTags = ReplayGainTagReader.parseTags(
            mapOf(
                "REPLAYGAIN_TRACK_GAIN" to "-6.42 dB",
                "REPLAYGAIN_TRACK_PEAK" to "0.988553",
                "REPLAYGAIN_ALBUM_GAIN" to "+1,25 dB",
                "REPLAYGAIN_ALBUM_PEAK" to "-0.10 dB",
            )
        )
        assertNotNull(rgTags)
        assertEquals("TAG_RG", rgTags!!.source)
        assertEquals(-18.0 - (-6.42), rgTags.trackLoudnessLufs!!, 1e-4)
        assertEquals(-0.10, rgTags.trackTruePeakDbtp!!, 0.02)
        assertEquals(-18.0 - 1.25, rgTags.albumLoudnessLufs!!, 1e-4)
        assertEquals(-0.10, rgTags.albumTruePeakDbtp!!, 1e-4)

        val opusTags = ReplayGainTagReader.parseTags(
            mapOf(
                "R128_TRACK_GAIN" to "-512", // -2.0 dB relative to -23 LUFS -> -21.0 LUFS
                "R128_ALBUM_GAIN" to "256", // +1.0 dB relative to -23 LUFS -> -24.0 LUFS
            )
        )
        assertNotNull(opusTags)
        assertEquals("TAG_R128", opusTags!!.source)
        assertEquals(-21.0, opusTags.trackLoudnessLufs!!, 1e-4)
        assertEquals(-24.0, opusTags.albumLoudnessLufs!!, 1e-4)

        assertNull(ReplayGainTagReader.parseTags(mapOf("TITLE" to "No RG Tags")))
    }

    @Test
    fun dspProcessorAppliesReplayGainWithSmoothRampOnGaplessUpdate() {
        val processor = HiResDspAudioProcessor()
        processor.updateRouteContext(route = OutputRoute.BLUETOOTH, bluetoothBitsPerSample = 24, bluetoothCodecName = "LDAC")
        processor.updateReplayGainDb(-6.0, rampMs = 10.0)

        val fmt = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT)
        assertEquals(fmt, processor.configure(fmt))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT) // snaps to -6 dB

        // Now trigger a gapless transition to 0 dB with a 10 ms ramp (480 frames at 48 kHz)
        processor.updateReplayGainDb(0.0, rampMs = 10.0)

        val frames = 960
        val input = ByteBuffer.allocateDirect(frames * 2 * 4).order(ByteOrder.nativeOrder())
        repeat(frames * 2) { input.putFloat(0.5f) }
        input.flip()

        processor.queueInput(input)
        val out = processor.output.order(ByteOrder.nativeOrder())
        val firstSample = out.float
        out.float // skip R
        var lastSample = firstSample
        for (f in 1 until frames) {
            lastSample = out.float
            out.float
        }

        val startExpected = (0.5 * 10.0.pow(-6.0 / 20.0)).toFloat()
        assertTrue("First sample should start near -6 dB ($startExpected), got $firstSample", abs(firstSample - startExpected) < 0.01f)
        assertTrue("Last sample after 10 ms ramp should reach 0 dB (0.5), got $lastSample", abs(lastSample - 0.5f) < 1e-4f)
    }
}
