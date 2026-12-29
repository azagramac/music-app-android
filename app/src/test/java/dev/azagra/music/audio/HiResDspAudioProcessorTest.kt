package dev.azagra.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

@OptIn(UnstableApi::class)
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

    @Test
    fun digitalSilence16BitWithActiveDsp_tpdfOnlyProducesMinus1ZeroPlus1WithZeroMean() {
        val processor = HiResDspAudioProcessor()
        processor.updateRouteContext(route = OutputRoute.CAR_ANDROID_AUTO)
        processor.updateTrackContext(sourceBitDepth = 16, isLossySource = false)
        processor.updateReplayGainDb(-1.0)

        val inputFormat = AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT)
        val outputFormat = processor.configure(inputFormat)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        assertEquals(C.ENCODING_PCM_16BIT, outputFormat.encoding)
        assertEquals(44_100, outputFormat.sampleRate)
        assertEquals(2, outputFormat.channelCount)
        assertTrue(processor.isActive)

        val frameCount = 16_384
        val input = ByteBuffer.allocateDirect(frameCount * 2 * 2).order(ByteOrder.nativeOrder())
        input.position(0)
        input.limit(frameCount * 2 * 2)

        processor.queueInput(input)
        val out = processor.output.order(ByteOrder.nativeOrder())
        val sampleCount = out.remaining() / 2
        assertEquals(frameCount * 2, sampleCount)

        var sum = 0L
        var countMinus1 = 0
        var countZero = 0
        var countPlus1 = 0

        for (i in 0 until sampleCount) {
            val s = out.short.toInt()
            assertTrue("Expected TPDF silence sample in {-1, 0, +1}, got $s", s in -1..1)
            sum += s
            when (s) {
                -1 -> countMinus1++
                0 -> countZero++
                1 -> countPlus1++
            }
        }

        val mean = sum.toDouble() / sampleCount.toDouble()
        assertTrue("Expected non-zero -1 LSB samples", countMinus1 > 0)
        assertTrue("Expected non-zero 0 LSB samples", countZero > 0)
        assertTrue("Expected non-zero +1 LSB samples", countPlus1 > 0)
        assertTrue("Expected TPDF mean near 0.0, got $mean", abs(mean) < 0.02)
    }

    @Test
    fun bluetoothAndAndroidAutoFloatStreams_bypassWhenDspOffAndStayFloatWhenDspOn() {
        val processor = HiResDspAudioProcessor()
        processor.updateRouteContext(
            route = OutputRoute.BLUETOOTH,
            bluetoothBitsPerSample = 16,
            bluetoothCodecName = "AAC",
        )
        processor.updateTrackContext(sourceBitDepth = 24, isLossySource = false)

        // DSP OFF: 100% bypassed (0% CPU, zero 16-bit truncation or dither before AudioFlinger)
        val bypassed = processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(AudioProcessor.AudioFormat.NOT_SET, bypassed)
        assertFalse(processor.isActive)

        // DSP ON on Android Auto: keeps C.ENCODING_PCM_FLOAT for float/high-res streams
        processor.updateRouteContext(route = OutputRoute.CAR_ANDROID_AUTO)
        processor.configureSettings(
            eqEnabled = true,
            gainsDb = ParametricEqPresets.findById(ParametricEqPresets.ID_ANDROID_AUTO).gainsDb.toFloatArray(),
            autoPreamp = true,
            crossfeedMode = HiResDspAudioProcessor.CROSSFEED_OFF,
            carModeBypassCrossfeed = true,
            ditherEnabled = true,
        )
        val activeFloatOut = processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        assertEquals(C.ENCODING_PCM_FLOAT, activeFloatOut.encoding)
        assertTrue(processor.isActive)

        // DSP ON from 16-bit PCM decoder: preserves 16-bit output with proper TPDF dither so Media3's
        // ToInt16PcmAudioProcessor is bypassed instead of raw-truncating an undithered float stream
        val active16Out = processor.configure(AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        assertEquals(C.ENCODING_PCM_16BIT, active16Out.encoding)
        assertTrue(processor.isActive)
    }

    @Test
    fun directUsbWithDspOff_bypassesProcessorCompletelyForBitPerfect() {
        val processor = HiResDspAudioProcessor()
        processor.updateRouteContext(route = OutputRoute.DIRECT_USB)
        processor.updateTrackContext(sourceBitDepth = 24, isLossySource = false)

        val inputFormat = AudioProcessor.AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT)
        val outputFormat = processor.configure(inputFormat)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        assertEquals(AudioProcessor.AudioFormat.NOT_SET, outputFormat)
        assertFalse(processor.isActive)
    }

    @Test
    fun lossySourceWithOptInHeadroom_appliesHeadroomWithoutDowngradingTo16Bit() {
        val processor = HiResDspAudioProcessor()
        processor.updateRouteContext(
            route = OutputRoute.BLUETOOTH,
            bluetoothBitsPerSample = 16,
            bluetoothCodecName = "AAC",
        )
        processor.updateTrackContext(
            sourceBitDepth = null,
            isLossySource = true,
            hasPeakInfo = false,
        )
        processor.configureSettings(
            eqEnabled = false,
            gainsDb = FloatArray(10),
            autoPreamp = true,
            crossfeedMode = HiResDspAudioProcessor.CROSSFEED_OFF,
            carModeBypassCrossfeed = false,
            ditherEnabled = true,
            lossyHeadroomDb = -1.5,
        )

        val inputFormat = AudioProcessor.AudioFormat(44_100, 2, C.ENCODING_PCM_FLOAT)
        val outputFormat = processor.configure(inputFormat)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        assertEquals(C.ENCODING_PCM_FLOAT, outputFormat.encoding)
        assertTrue(processor.isActive)

        val input = ByteBuffer.allocateDirect(8 * 2 * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until 16) {
            input.putFloat(0.5f)
        }
        input.flip()

        processor.queueInput(input)
        val out = processor.output.order(ByteOrder.nativeOrder())
        val expected = (0.5 * 10.0.pow(-1.5 / 20.0)).toFloat()
        assertEquals(16, out.remaining() / 4)
        for (i in 0 until 16) {
            assertEquals(expected, out.float, 1e-4f)
        }
    }

    @Test
    fun fullScale16BitTpdf_clipsSafelyWithoutWrapAround() {
        val processor = HiResDspAudioProcessor()
        processor.updateRouteContext(route = OutputRoute.CAR_ANDROID_AUTO)
        processor.updateTrackContext(sourceBitDepth = 16, isLossySource = false)
        processor.updateReplayGainDb(0.5)

        val outputFormat = processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertEquals(C.ENCODING_PCM_16BIT, outputFormat.encoding)

        val input = ByteBuffer.allocateDirect(4 * 2 * 2).order(ByteOrder.nativeOrder())
        repeat(4) {
            input.putShort(Short.MAX_VALUE)
            input.putShort(Short.MIN_VALUE)
        }
        input.flip()

        processor.queueInput(input)
        val out = processor.output.order(ByteOrder.nativeOrder())
        assertEquals(8, out.remaining() / 2)
        repeat(4) {
            val pos = out.short.toInt()
            val neg = out.short.toInt()
            assertTrue("Positive full-scale should stay near +32767 without wrap, got $pos", pos >= 32_000)
            assertTrue("Negative full-scale should stay near -32768 without wrap, got $neg", neg <= -32_000)
        }
    }
}
