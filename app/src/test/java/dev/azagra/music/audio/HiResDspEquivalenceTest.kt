package dev.azagra.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Bit-for-bit equivalence tests comparing the Phase 4 flat-array / bulk-buffer
 * [HiResDspAudioProcessor] against the verbatim pre-Phase-4 reference implementation
 * across all encodings (FLOAT, 32-bit, 24-bit, 16-bit), channel counts (1, 2, 6),
 * gain-only, EQ, BS2B crossfeed, ReplayGain, and 16-bit TPDF dither.
 */
@OptIn(UnstableApi::class)
class HiResDspEquivalenceTest {

    @Test
    fun bitExactEquivalence_floatGainOnlyAndStereoEqAndCrossfeed() {
        val gains = ParametricEqPresets.findById("car_android_auto").gainsDb.toFloatArray()
        for (channels in intArrayOf(1, 2, 6)) {
            // Gain-only FLOAT -> FLOAT (Fast Path A)
            verifyEquivalence(
                sampleRate = 48_000,
                channels = channels,
                inEncoding = C.ENCODING_PCM_FLOAT,
                route = OutputRoute.BLUETOOTH,
                btBits = 24,
                eqEnabled = false,
                gainsDb = FloatArray(10),
                crossfeedMode = HiResDspAudioProcessor.CROSSFEED_OFF,
                replayGainDb = -4.5,
                isLossy = true,
            )
            // EQ (+ BS2B on stereo) FLOAT -> FLOAT (Fast Path B on stereo, General Path on 1/6ch)
            verifyEquivalence(
                sampleRate = 44_100,
                channels = channels,
                inEncoding = C.ENCODING_PCM_FLOAT,
                route = OutputRoute.BLUETOOTH,
                btBits = 24,
                eqEnabled = true,
                gainsDb = gains,
                crossfeedMode = if (channels == 2) HiResDspAudioProcessor.CROSSFEED_GENTLE else HiResDspAudioProcessor.CROSSFEED_OFF,
                replayGainDb = -3.0,
                isLossy = false,
            )
        }
    }

    @Test
    fun bitExactEquivalence_pcm32_pcm24_pcm16_and24BitTo16BitTpdf() {
        val gains = ParametricEqPresets.findById("harman_over_ear").gainsDb.toFloatArray()

        // PCM_32BIT (2ch & 6ch)
        for (ch in intArrayOf(2, 6)) {
            verifyEquivalence(
                sampleRate = 96_000,
                channels = ch,
                inEncoding = C.ENCODING_PCM_32BIT,
                route = OutputRoute.DIRECT_USB,
                btBits = null,
                eqEnabled = true,
                gainsDb = gains,
                crossfeedMode = HiResDspAudioProcessor.CROSSFEED_OFF,
                replayGainDb = -2.0,
                isLossy = false,
            )
        }

        // PCM_24BIT -> PCM_24BIT
        verifyEquivalence(
            sampleRate = 44_100,
            channels = 2,
            inEncoding = C.ENCODING_PCM_24BIT,
            route = OutputRoute.DIRECT_USB,
            btBits = null,
            eqEnabled = true,
            gainsDb = gains,
            crossfeedMode = HiResDspAudioProcessor.CROSSFEED_STANDARD,
            replayGainDb = -1.5,
            isLossy = false,
        )

        // PCM_24BIT -> PCM_24BIT preserved without premature 16-bit truncation (Android Auto)
        verifyEquivalence(
            sampleRate = 44_100,
            channels = 2,
            inEncoding = C.ENCODING_PCM_24BIT,
            route = OutputRoute.CAR_ANDROID_AUTO,
            btBits = null,
            eqEnabled = true,
            gainsDb = gains,
            crossfeedMode = HiResDspAudioProcessor.CROSSFEED_OFF,
            replayGainDb = -3.5,
            isLossy = false,
        )

        // PCM_16BIT -> PCM_16BIT with TPDF dither (1ch & 2ch)
        for (ch in intArrayOf(1, 2)) {
            verifyEquivalence(
                sampleRate = 44_100,
                channels = ch,
                inEncoding = C.ENCODING_PCM_16BIT,
                route = OutputRoute.SPEAKER_OR_WIRED,
                btBits = null,
                eqEnabled = true,
                gainsDb = gains,
                crossfeedMode = HiResDspAudioProcessor.CROSSFEED_OFF,
                replayGainDb = 0.0,
                isLossy = false,
            )
        }
    }

    @Test
    fun nullTest_24BitFlacWithDspOffOnDirectUsb_isCompletelyBypassed() {
        val processor = HiResDspAudioProcessor()
        processor.updateRouteContext(route = OutputRoute.DIRECT_USB)
        processor.updateTrackContext(sourceBitDepth = 24, isLossySource = false)
        processor.configureSettings(
            eqEnabled = false,
            gainsDb = FloatArray(10),
            autoPreamp = true,
            crossfeedMode = HiResDspAudioProcessor.CROSSFEED_OFF,
            carModeBypassCrossfeed = false,
            ditherEnabled = true,
        )
        processor.updateReplayGainDb(0.0)

        val outFmt = processor.configure(AudioProcessor.AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        assertEquals(AudioProcessor.AudioFormat.NOT_SET, outFmt)
        assertFalse(processor.isActive)
    }

    @Test
    fun microbenchmark_stereoFloatEq_documentedOnly() {
        val processor = HiResDspAudioProcessor()
        processor.updateRouteContext(route = OutputRoute.BLUETOOTH, bluetoothBitsPerSample = 24, bluetoothCodecName = "LDAC")
        processor.configureSettings(
            eqEnabled = true,
            gainsDb = ParametricEqPresets.findById("car_android_auto").gainsDb.toFloatArray(),
            autoPreamp = true,
            crossfeedMode = HiResDspAudioProcessor.CROSSFEED_OFF,
            carModeBypassCrossfeed = false,
            ditherEnabled = true,
        )
        processor.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val frames = 2048
        val raw = buildTestInputBytes(frames, 2, C.ENCODING_PCM_FLOAT)
        val input = ByteBuffer.allocateDirect(raw.size).order(ByteOrder.nativeOrder())

        // Warmup
        repeat(10) {
            input.clear(); input.put(raw); input.flip()
            processor.queueInput(input)
            processor.output
        }

        val iters = 50
        val startNs = System.nanoTime()
        repeat(iters) {
            input.clear(); input.put(raw); input.flip()
            processor.queueInput(input)
            processor.output
        }
        val elapsedNs = System.nanoTime() - startNs
        val nsPerFrame = elapsedNs.toDouble() / (iters.toDouble() * frames.toDouble())
        println("HiResDspAudioProcessor stereo FLOAT EQ microbenchmark: %.1f ns/frame".format(nsPerFrame))
    }

    private fun verifyEquivalence(
        sampleRate: Int,
        channels: Int,
        inEncoding: Int,
        route: OutputRoute,
        btBits: Int?,
        eqEnabled: Boolean,
        gainsDb: FloatArray,
        crossfeedMode: Int,
        replayGainDb: Double,
        isLossy: Boolean,
    ) {
        val frames = 512
        val rawInput = buildTestInputBytes(frames, channels, inEncoding)

        // Optimized processor
        val opt = HiResDspAudioProcessor()
        opt.updateRouteContext(route = route, bluetoothBitsPerSample = btBits)
        opt.updateTrackContext(
            sourceBitDepth = when (inEncoding) {
                C.ENCODING_PCM_24BIT -> 24
                C.ENCODING_PCM_32BIT -> 32
                C.ENCODING_PCM_16BIT -> 16
                else -> 24
            },
            isLossySource = isLossy,
        )
        opt.configureSettings(
            eqEnabled = eqEnabled,
            gainsDb = gainsDb,
            autoPreamp = true,
            crossfeedMode = crossfeedMode,
            carModeBypassCrossfeed = route == OutputRoute.CAR_ANDROID_AUTO,
            ditherEnabled = true,
        )
        opt.updateReplayGainDb(replayGainDb)
        val outFmt = opt.configure(AudioProcessor.AudioFormat(sampleRate, channels, inEncoding))
        opt.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val optBuf = ByteBuffer.allocateDirect(rawInput.size).order(ByteOrder.nativeOrder())
        optBuf.put(rawInput).flip()
        opt.queueInput(optBuf)
        val optOut = opt.output
        val optBytes = ByteArray(optOut.remaining())
        optOut.get(optBytes)

        // Pre-Phase-4 reference implementation
        val refBytes = ReferenceHiResDsp.process(
            rawInput = rawInput,
            sampleRate = sampleRate,
            channels = channels,
            inEncoding = inEncoding,
            outEncoding = outFmt.encoding,
            eqEnabled = eqEnabled,
            gainsDb = gainsDb,
            crossfeedMode = if (route == OutputRoute.CAR_ANDROID_AUTO) HiResDspAudioProcessor.CROSSFEED_OFF else crossfeedMode,
            replayGainDb = replayGainDb,
            headroomDb = opt.currentDecision().headroomDb,
            applyDither = opt.currentDecision().applyDither,
        )

        assertArrayEquals(
            "Bit-exact mismatch for inEnc=$inEncoding outEnc=${outFmt.encoding} ch=$channels eq=$eqEnabled xfeed=$crossfeedMode",
            refBytes,
            optBytes,
        )
    }

    private fun buildTestInputBytes(frames: Int, channels: Int, encoding: Int): ByteArray {
        val bps = when (encoding) {
            C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_16BIT -> 2
            else -> error("Unsupported encoding")
        }
        val buf = ByteBuffer.allocate(frames * channels * bps).order(ByteOrder.nativeOrder())
        var noiseState = 0x123456789ABCDEF1L
        for (f in 0 until frames) {
            for (ch in 0 until channels) {
                noiseState = noiseState xor (noiseState shl 13)
                noiseState = noiseState xor (noiseState ushr 7)
                noiseState = noiseState xor (noiseState shl 17)
                val noise = ((noiseState ushr 11) * (1.0 / (1L shl 53).toDouble()) - 0.5) * 0.4
                val sine = 0.5 * sin(2.0 * PI * (440.0 + ch * 110.0) * f / 48000.0)
                val sample = (sine + noise).coerceIn(-0.99, 0.99)
                when (encoding) {
                    C.ENCODING_PCM_FLOAT -> buf.putFloat(sample.toFloat())
                    C.ENCODING_PCM_32BIT -> buf.putInt((sample * 2147483648.0).roundToInt())
                    C.ENCODING_PCM_24BIT -> {
                        val v = (sample * 8388608.0).roundToInt().coerceIn(-8388608, 8388607)
                        buf.put((v and 0xFF).toByte())
                        buf.put(((v ushr 8) and 0xFF).toByte())
                        buf.put(((v ushr 16) and 0xFF).toByte())
                    }
                    C.ENCODING_PCM_16BIT -> buf.putShort((sample * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort())
                }
            }
        }
        return buf.array()
    }

    /**
     * Verbatim copy of pre-Phase-4 [HiResDspAudioProcessor] arithmetic for bit-exact regression verification.
     */
    private object ReferenceHiResDsp {
        private class Coeff(val b0: Double = 1.0, val b1: Double = 0.0, val b2: Double = 0.0, val a1: Double = 0.0, val a2: Double = 0.0)
        private class State(var z1: Double = 0.0, var z2: Double = 0.0)

        fun process(
            rawInput: ByteArray,
            sampleRate: Int,
            channels: Int,
            inEncoding: Int,
            outEncoding: Int,
            eqEnabled: Boolean,
            gainsDb: FloatArray,
            crossfeedMode: Int,
            replayGainDb: Double,
            headroomDb: Double,
            applyDither: Boolean,
        ): ByteArray {
            val sr = sampleRate.toDouble()
            val coeffs = Array(10) { Coeff() }
            var mask = 0
            var maxBoost = 0f
            for (i in 0 until 10) {
                val g = gainsDb[i]
                if (g > maxBoost) maxBoost = g
                if (abs(g) <= 0.05f) continue
                val fc = ParametricEqPresets.FREQUENCIES_HZ[i].toDouble()
                if (fc >= sr * 0.45) continue
                mask = mask or (1 shl i)
                coeffs[i] = when (i) {
                    0 -> designLowShelf(sr, fc, g.toDouble(), 0.9)
                    9 -> designHighShelf(sr, fc, g.toDouble(), 0.9)
                    else -> designPeaking(sr, fc, g.toDouble(), 1.41)
                }
            }
            val eqOn = eqEnabled && mask != 0
            val preamp = if (eqOn && maxBoost > 0.2f) 10.0.pow(-maxBoost.toDouble() / 20.0) else 1.0
            val rgGain = 10.0.pow(replayGainDb / 20.0)
            val headroom = 10.0.pow(headroomDb / 20.0)

            var loA0 = 0.0; var loB1 = 0.0; var hiA0 = 1.0; var hiA1 = 0.0; var hiB1 = 0.0
            if (crossfeedMode != 0) {
                val (fcut, feedDb) = when (crossfeedMode) {
                    1 -> 700.0 to -6.0
                    2 -> 700.0 to -4.5
                    else -> 650.0 to -3.0
                }
                val levelDb = 10.0.pow(feedDb / 20.0)
                val x = exp(-2.0 * PI * fcut / sr)
                loB1 = -x
                loA0 = levelDb * (1.0 - x)
                hiB1 = -exp(-2.0 * PI * fcut * 2.1 / sr)
                hiA0 = 1.0 - levelDb * (1.0 + hiB1) * 0.5
                hiA1 = hiB1
            }
            val xfeedOn = crossfeedMode != 0 && channels == 2

            val states = Array(channels) { Array(10) { State() } }
            var xLoL = 0.0; var xLoR = 0.0; var xHiL = 0.0; var xHiR = 0.0
            var rng = 0x9E3779B97F4A7C15UL.toLong()
            val inv2Pow53 = 1.0 / (1L shl 53).toDouble()
            fun nextUniform(): Double {
                var x = rng; x = x xor (x shl 13); x = x xor (x ushr 7); x = x xor (x shl 17); rng = x
                return (x ushr 11) * inv2Pow53
            }

            val inBps = when (inEncoding) { C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4; C.ENCODING_PCM_24BIT -> 3; else -> 2 }
            val outBps = when (outEncoding) { C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4; C.ENCODING_PCM_24BIT -> 3; else -> 2 }
            val frames = rawInput.size / (inBps * channels)
            val input = ByteBuffer.wrap(rawInput).order(ByteOrder.nativeOrder())
            val output = ByteBuffer.allocate(frames * outBps * channels).order(ByteOrder.nativeOrder())
            val frameSamples = DoubleArray(channels)

            for (f in 0 until frames) {
                for (ch in 0 until channels) {
                    var s = when (inEncoding) {
                        C.ENCODING_PCM_FLOAT -> input.float.toDouble()
                        C.ENCODING_PCM_32BIT -> input.int.toDouble() / 2147483648.0
                        C.ENCODING_PCM_24BIT -> {
                            val b0 = input.get().toInt() and 0xFF
                            val b1 = input.get().toInt() and 0xFF
                            val b2 = input.get().toInt()
                            (b0 or (b1 shl 8) or (b2 shl 16)).toDouble() / 8388608.0
                        }
                        else -> input.short.toDouble() / 32768.0
                    }
                    if (rgGain != 1.0) s *= rgGain
                    if (headroom != 1.0) s *= headroom
                    if (eqOn) {
                        s *= preamp
                        for (b in 0 until 10) {
                            if ((mask and (1 shl b)) == 0) continue
                            val c = coeffs[b]
                            val st = states[ch][b]
                            val y = c.b0 * s + st.z1
                            st.z1 = c.b1 * s - c.a1 * y + st.z2
                            st.z2 = c.b2 * s - c.a2 * y
                            s = y
                        }
                    }
                    frameSamples[ch] = s
                }
                if (xfeedOn) {
                    val inL = frameSamples[0]; val inR = frameSamples[1]
                    val hiOutL = hiA0 * inL + xHiL; xHiL = hiA1 * inL - hiB1 * hiOutL
                    val hiOutR = hiA0 * inR + xHiR; xHiR = hiA1 * inR - hiB1 * hiOutR
                    xLoL = loA0 * inL - loB1 * xLoL
                    xLoR = loA0 * inR - loB1 * xLoR
                    frameSamples[0] = (hiOutL + xLoR) * 0.90
                    frameSamples[1] = (hiOutR + xLoL) * 0.90
                }
                for (ch in 0 until channels) {
                    val x = frameSamples[ch]
                    val limited = if (abs(x) <= 0.98) x else (if (x >= 0.0) 1.0 else -1.0) * (0.98 + 0.0199 * tanh((abs(x) - 0.98) / 0.02))
                    when (outEncoding) {
                        C.ENCODING_PCM_FLOAT -> output.putFloat(limited.toFloat())
                        C.ENCODING_PCM_32BIT -> output.putInt((limited * 2147483648.0).coerceIn(-2147483648.0, 2147483647.0).roundToInt())
                        C.ENCODING_PCM_24BIT -> {
                            val v = (limited * 8388608.0).coerceIn(-8388608.0, 8388607.0).roundToInt()
                            output.put((v and 0xFF).toByte()); output.put(((v ushr 8) and 0xFF).toByte()); output.put(((v ushr 16) and 0xFF).toByte())
                        }
                        C.ENCODING_PCM_16BIT -> {
                            val dither = if (applyDither) nextUniform() - nextUniform() else 0.0
                            output.putShort((limited * 32768.0 + dither).coerceIn(-32768.0, 32767.0).roundToInt().toShort())
                        }
                    }
                }
            }
            return output.array()
        }

        private fun designPeaking(sr: Double, fc: Double, gainDb: Double, q: Double): Coeff {
            val a = 10.0.pow(gainDb / 40.0); val w0 = 2.0 * PI * fc / sr; val alpha = sin(w0) / (2.0 * q); val c = cos(w0)
            val a0 = 1.0 + alpha / a
            return Coeff((1.0 + alpha * a) / a0, (-2.0 * c) / a0, (1.0 - alpha * a) / a0, (-2.0 * c) / a0, (1.0 - alpha / a) / a0)
        }
        private fun designLowShelf(sr: Double, fc: Double, gainDb: Double, slope: Double): Coeff {
            val a = 10.0.pow(gainDb / 40.0); val w0 = 2.0 * PI * fc / sr; val c = cos(w0); val s = sin(w0)
            val alpha = s / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0); val t = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1.0) + (a - 1.0) * c + t
            return Coeff(
                a * ((a + 1.0) - (a - 1.0) * c + t) / a0, 2.0 * a * ((a - 1.0) - (a + 1.0) * c) / a0,
                a * ((a + 1.0) - (a - 1.0) * c - t) / a0, -2.0 * ((a - 1.0) + (a + 1.0) * c) / a0,
                ((a + 1.0) + (a - 1.0) * c - t) / a0
            )
        }
        private fun designHighShelf(sr: Double, fc: Double, gainDb: Double, slope: Double): Coeff {
            val a = 10.0.pow(gainDb / 40.0); val w0 = 2.0 * PI * fc / sr; val c = cos(w0); val s = sin(w0)
            val alpha = s / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0); val t = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1.0) - (a - 1.0) * c + t
            return Coeff(
                a * ((a + 1.0) + (a - 1.0) * c + t) / a0, -2.0 * a * ((a - 1.0) + (a + 1.0) * c) / a0,
                a * ((a + 1.0) + (a - 1.0) * c - t) / a0, 2.0 * ((a - 1.0) - (a + 1.0) * c) / a0,
                ((a + 1.0) - (a - 1.0) * c - t) / a0
            )
        }
    }
}
