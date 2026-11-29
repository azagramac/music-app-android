package dev.azagra.music.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class HiResDspAudioProcessorTest {

    @Test
    fun bypassedWhenEqOffAndCrossfeedOff() {
        val processor = HiResDspAudioProcessor()
        processor.configureSettings(
            eqEnabled = false,
            gainsDb = FloatArray(10) { 6f },
            autoPreamp = true,
            crossfeedMode = HiResDspAudioProcessor.CROSSFEED_OFF,
            carModeBypassCrossfeed = false,
            ditherEnabled = true,
        )
        val outFormat = processor.configure(AudioProcessor.AudioFormat(96000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, outFormat)
        assertFalse(processor.isActive)
    }

    @Test
    fun carModeBypassesCrossfeedCompletelyWhenEqOff() {
        val processor = HiResDspAudioProcessor()
        processor.configureSettings(
            eqEnabled = false,
            gainsDb = FloatArray(10),
            autoPreamp = true,
            crossfeedMode = HiResDspAudioProcessor.CROSSFEED_STANDARD,
            carModeBypassCrossfeed = true,
            ditherEnabled = true,
        )
        val outFormat = processor.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, outFormat)
        assertFalse(processor.isActive)
    }

    @Test
    fun activeEqProcessesFloatAudioWithBoundedSoftLimiter() {
        val processor = HiResDspAudioProcessor()
        processor.configureSettings(
            eqEnabled = true,
            gainsDb = FloatArray(10) { 12f },
            autoPreamp = true,
            crossfeedMode = HiResDspAudioProcessor.CROSSFEED_OFF,
            carModeBypassCrossfeed = false,
            ditherEnabled = true,
        )
        val format = AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_FLOAT)
        val configured = processor.configure(format)
        assertEquals(format, configured)
        assertTrue(processor.isActive)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val frames = 1024
        val input = ByteBuffer.allocateDirect(frames * 2 * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val sample = (0.9 * sin(2.0 * PI * 1000.0 * i / 48000.0)).toFloat()
            input.putFloat(sample)
            input.putFloat(sample)
        }
        input.flip()

        processor.queueInput(input)
        val out = processor.output
        assertEquals(frames * 2 * 4, out.remaining())

        var maxAbs = 0f
        while (out.hasRemaining()) {
            val s = out.float
            assertFalse("DSP produced NaN", s.isNaN())
            assertFalse("DSP produced Infinity", s.isInfinite())
            maxAbs = maxOf(maxAbs, abs(s))
        }
        assertTrue("Expected non-silent output", maxAbs > 0.05f)
        assertTrue("Expected soft limiter + auto-preamp to prevent clipping <= 1.0, got $maxAbs", maxAbs <= 1.0f)
    }

    @Test
    fun bs2bCrossfeedBlendsLowFrequencyFromLeftToRight() {
        val processor = HiResDspAudioProcessor()
        processor.configureSettings(
            eqEnabled = false,
            gainsDb = FloatArray(10),
            autoPreamp = true,
            crossfeedMode = HiResDspAudioProcessor.CROSSFEED_CMOY,
            carModeBypassCrossfeed = false,
            ditherEnabled = false,
        )
        val format = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_FLOAT)
        val configured = processor.configure(format)
        assertNotEquals(AudioProcessor.AudioFormat.NOT_SET, configured)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val frames = 2048
        val input = ByteBuffer.allocateDirect(frames * 2 * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            // Pure left-channel low bass 100 Hz, completely silent right channel
            val left = (0.5 * sin(2.0 * PI * 100.0 * i / 44100.0)).toFloat()
            input.putFloat(left)
            input.putFloat(0f)
        }
        input.flip()

        processor.queueInput(input)
        val out = processor.output
        var rightEnergy = 0.0
        while (out.remaining() >= 8) {
            out.float // skip left
            val r = out.float.toDouble()
            rightEnergy += r * r
        }
        val rightRms = sqrt(rightEnergy / frames)
        assertTrue("Expected BS2B crossfeed energy in right channel, rms=$rightRms", rightRms > 0.02)
    }

    @Test
    fun tpdfDitherOn16BitPcmRemainsValidAndBounded() {
        val processor = HiResDspAudioProcessor()
        processor.configureSettings(
            eqEnabled = true,
            gainsDb = ParametricEqPresets.findById("harman_over_ear").gainsDb.toFloatArray(),
            autoPreamp = true,
            crossfeedMode = HiResDspAudioProcessor.CROSSFEED_GENTLE,
            carModeBypassCrossfeed = false,
            ditherEnabled = true,
        )
        val format = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        assertEquals(format, processor.configure(format))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val frames = 512
        val input = ByteBuffer.allocateDirect(frames * 2 * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (16000.0 * sin(2.0 * PI * 440.0 * i / 44100.0)).toInt().toShort()
            input.putShort(s)
            input.putShort(s)
        }
        input.flip()

        processor.queueInput(input)
        val out = processor.output
        assertEquals(frames * 2 * 2, out.remaining())
    }

    @Test
    fun balanceAudioProcessorSupports24BitAnd32BitPcm() {
        val processor = BalanceAudioProcessor(initialBalance = 0.0f) // Full Left -> mutes Right
        val format32 = AudioProcessor.AudioFormat(96000, 2, C.ENCODING_PCM_32BIT)
        assertEquals(format32, processor.configure(format32))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val input32 = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
        input32.putInt(1_000_000)
        input32.putInt(1_000_000)
        input32.flip()

        processor.queueInput(input32)
        val out32 = processor.output
        assertEquals(1_000_000, out32.int)
        assertEquals(0, out32.int)

        val format24 = AudioProcessor.AudioFormat(96000, 2, C.ENCODING_PCM_24BIT)
        assertEquals(format24, processor.configure(format24))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val input24 = ByteBuffer.allocateDirect(6).order(ByteOrder.nativeOrder())
        // Left: 0x010203, Right: 0x040506 (little-endian 24-bit)
        input24.put(0x03.toByte()).put(0x02.toByte()).put(0x01.toByte())
        input24.put(0x06.toByte()).put(0x05.toByte()).put(0x04.toByte())
        input24.flip()

        processor.queueInput(input24)
        val out24 = processor.output
        assertEquals(0x03.toByte(), out24.get())
        assertEquals(0x02.toByte(), out24.get())
        assertEquals(0x01.toByte(), out24.get())
        assertEquals(0.toByte(), out24.get())
        assertEquals(0.toByte(), out24.get())
        assertEquals(0.toByte(), out24.get())
    }
}
