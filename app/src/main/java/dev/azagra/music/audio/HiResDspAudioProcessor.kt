package dev.azagra.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * High-precision internal 64-bit floating-point DSP [AudioProcessor] supporting:
 * - 10-band ISO biquad parametric EQ with automatic headroom preamp & soft anti-clipping limiter
 * - BS2B headphone crossfeed (automatically bypassed when Android Auto / Car Mode is active)
 * - TPDF dithering when outputting to 16-bit PCM
 *
 * When EQ is disabled (or flat) and Crossfeed is off, [onConfigure] returns
 * [AudioProcessor.AudioFormat.NOT_SET] so ExoPlayer bypasses it completely in Bit-Perfect mode.
 */
@OptIn(UnstableApi::class)
class HiResDspAudioProcessor : BaseAudioProcessor() {

    private class BiquadCoeffs(
        @JvmField var b0: Double = 1.0,
        @JvmField var b1: Double = 0.0,
        @JvmField var b2: Double = 0.0,
        @JvmField var a1: Double = 0.0,
        @JvmField var a2: Double = 0.0,
    )

    private class BiquadState {
        @JvmField var z1: Double = 0.0
        @JvmField var z2: Double = 0.0

        fun reset() {
            z1 = 0.0
            z2 = 0.0
        }
    }

    @Volatile private var eqEnabled: Boolean = false
    @Volatile private var bandGainsDb: FloatArray = FloatArray(BAND_COUNT)
    @Volatile private var autoPreampEnabled: Boolean = true
    @Volatile private var crossfeedMode: Int = CROSSFEED_OFF
    @Volatile private var carModeBypassCrossfeed: Boolean = false
    @Volatile private var ditherEnabled: Boolean = true

    @Volatile private var preampLinear: Double = 1.0
    @Volatile private var activeEqMask: Int = 0

    // One BiquadCoeffs per band (shared across channels)
    @Volatile private var bandCoeffs: Array<BiquadCoeffs> = Array(BAND_COUNT) { BiquadCoeffs() }
    private var channelBandStates: Array<Array<BiquadState>> = emptyArray()

    // BS2B 1st-order low-pass + high-shelf state per stereo channel
    @Volatile private var bs2bA0Lo: Double = 0.0
    @Volatile private var bs2bB1Lo: Double = 0.0
    @Volatile private var bs2bA0Hi: Double = 1.0
    @Volatile private var bs2bA1Hi: Double = 0.0
    @Volatile private var bs2bB1Hi: Double = 0.0
    private var xfeedLoL = 0.0
    private var xfeedLoR = 0.0
    private var xfeedHiZ1L = 0.0
    private var xfeedHiZ1R = 0.0

    private var currentSampleRateHz: Int = 48000
    private var lastEffectiveActive: Boolean = false

    fun isProcessingActive(): Boolean = isEffectiveEqActive() || isEffectiveCrossfeedActive()

    private fun isEffectiveEqActive(): Boolean {
        if (!eqEnabled) return false
        val gains = bandGainsDb
        for (i in 0 until minOf(gains.size, BAND_COUNT)) {
            if (abs(gains[i]) > 0.05f) return true
        }
        return false
    }

    private fun isEffectiveCrossfeedActive(): Boolean =
        crossfeedMode != CROSSFEED_OFF && !carModeBypassCrossfeed

    @Synchronized
    fun configureSettings(
        eqEnabled: Boolean,
        gainsDb: FloatArray,
        autoPreamp: Boolean,
        crossfeedMode: Int,
        carModeBypassCrossfeed: Boolean,
        ditherEnabled: Boolean,
    ): Boolean {
        this.eqEnabled = eqEnabled
        val copy = FloatArray(BAND_COUNT)
        for (i in 0 until minOf(gainsDb.size, BAND_COUNT)) {
            copy[i] = gainsDb[i].coerceIn(-12f, 12f)
        }
        this.bandGainsDb = copy
        this.autoPreampEnabled = autoPreamp
        this.crossfeedMode = crossfeedMode.coerceIn(0, 3)
        this.carModeBypassCrossfeed = carModeBypassCrossfeed
        this.ditherEnabled = ditherEnabled

        recalculateCoefficients(currentSampleRateHz)

        val nowActive = isProcessingActive()
        val bypassChanged = nowActive != lastEffectiveActive
        lastEffectiveActive = nowActive
        return bypassChanged
    }

    @Synchronized
    fun updateEqEnabled(enabled: Boolean): Boolean {
        eqEnabled = enabled
        return syncCoefficientsAndCheckBypass()
    }

    @Synchronized
    fun updateBandGains(gainsDb: FloatArray): Boolean {
        val copy = FloatArray(BAND_COUNT)
        for (i in 0 until minOf(gainsDb.size, BAND_COUNT)) {
            copy[i] = gainsDb[i].coerceIn(-12f, 12f)
        }
        bandGainsDb = copy
        return syncCoefficientsAndCheckBypass()
    }

    @Synchronized
    fun updateAutoPreampEnabled(enabled: Boolean): Boolean {
        autoPreampEnabled = enabled
        return syncCoefficientsAndCheckBypass()
    }

    @Synchronized
    fun updateCrossfeedMode(mode: Int): Boolean {
        crossfeedMode = mode.coerceIn(0, 3)
        return syncCoefficientsAndCheckBypass()
    }

    @Synchronized
    fun setCarModeBypassCrossfeed(bypass: Boolean): Boolean {
        carModeBypassCrossfeed = bypass
        return syncCoefficientsAndCheckBypass()
    }

    @Synchronized
    fun updateDitherEnabled(enabled: Boolean) {
        ditherEnabled = enabled
    }

    private fun syncCoefficientsAndCheckBypass(): Boolean {
        recalculateCoefficients(currentSampleRateHz)
        val nowActive = isProcessingActive()
        val bypassChanged = nowActive != lastEffectiveActive
        lastEffectiveActive = nowActive
        return bypassChanged
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val active = isProcessingActive()
        lastEffectiveActive = active
        if (!active) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        val supportedEncoding = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_FLOAT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_16BIT -> inputAudioFormat.encoding
            else -> return AudioProcessor.AudioFormat.NOT_SET
        }
        if (inputAudioFormat.channelCount !in 1..8 || inputAudioFormat.sampleRate <= 0) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        currentSampleRateHz = inputAudioFormat.sampleRate
        recalculateCoefficients(currentSampleRateHz)
        ensureChannelStates(inputAudioFormat.channelCount)
        return AudioProcessor.AudioFormat(
            inputAudioFormat.sampleRate,
            inputAudioFormat.channelCount,
            supportedEncoding,
        )
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        resetFilterStates()
    }

    override fun onReset() {
        channelBandStates = emptyArray()
        resetFilterStates()
    }

    private fun resetFilterStates() {
        for (chStates in channelBandStates) {
            for (s in chStates) s.reset()
        }
        xfeedLoL = 0.0
        xfeedLoR = 0.0
        xfeedHiZ1L = 0.0
        xfeedHiZ1R = 0.0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val chCount = inputAudioFormat.channelCount
        val encoding = inputAudioFormat.encoding
        if (chCount <= 0) return

        if (!isProcessingActive()) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        ensureChannelStates(chCount)
        val bytesPerSample = when (encoding) {
            C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_16BIT -> 2
            else -> return
        }
        val frameSize = bytesPerSample * chCount
        val frameCount = remaining / frameSize
        if (frameCount == 0) return

        val outputBuffer = replaceOutputBuffer(frameCount * frameSize)
        val coeffs = bandCoeffs
        val mask = activeEqMask
        val eqOn = eqEnabled && mask != 0
        val preamp = if (eqOn) preampLinear else 1.0
        val xfeedOn = isEffectiveCrossfeedActive() && chCount == 2

        val loA0 = bs2bA0Lo
        val loB1 = bs2bB1Lo
        val hiA0 = bs2bA0Hi
        val hiA1 = bs2bA1Hi
        val hiB1 = bs2bB1Hi
        val useDither = ditherEnabled && encoding == C.ENCODING_PCM_16BIT

        val frameSamples = DoubleArray(chCount)

        for (frame in 0 until frameCount) {
            for (ch in 0 until chCount) {
                var sample = when (encoding) {
                    C.ENCODING_PCM_FLOAT -> inputBuffer.float.toDouble()
                    C.ENCODING_PCM_32BIT -> inputBuffer.int.toDouble() / INT32_SCALE
                    C.ENCODING_PCM_24BIT -> readInt24(inputBuffer).toDouble() / INT24_SCALE
                    C.ENCODING_PCM_16BIT -> inputBuffer.short.toDouble() / INT16_SCALE
                    else -> 0.0
                }

                if (eqOn) {
                    sample *= preamp
                    val states = channelBandStates[ch]
                    for (b in 0 until BAND_COUNT) {
                        if ((mask and (1 shl b)) == 0) continue
                        val c = coeffs[b]
                        val s = states[b]
                        val y = c.b0 * sample + s.z1
                        s.z1 = c.b1 * sample - c.a1 * y + s.z2
                        s.z2 = c.b2 * sample - c.a2 * y
                        sample = y
                    }
                }
                frameSamples[ch] = sample
            }

            if (xfeedOn) {
                val inL = frameSamples[0]
                val inR = frameSamples[1]
                // Direct path passes high-shelf boost; cross-path passes low-pass attenuation
                val hiOutL = hiA0 * inL + xfeedHiZ1L
                xfeedHiZ1L = hiA1 * inL - hiB1 * hiOutL
                val hiOutR = hiA0 * inR + xfeedHiZ1R
                xfeedHiZ1R = hiA1 * inR - hiB1 * hiOutR

                xfeedLoL = loA0 * inL - loB1 * xfeedLoL
                xfeedLoR = loA0 * inR - loB1 * xfeedLoR

                frameSamples[0] = (hiOutL + xfeedLoR) * 0.90
                frameSamples[1] = (hiOutR + xfeedLoL) * 0.90
            }

            for (ch in 0 until chCount) {
                val limited = softLimit(frameSamples[ch])
                when (encoding) {
                    C.ENCODING_PCM_FLOAT -> outputBuffer.putFloat(limited.toFloat())
                    C.ENCODING_PCM_32BIT -> {
                        val v = (limited * INT32_SCALE).coerceIn(-2147483648.0, 2147483647.0).toInt()
                        outputBuffer.putInt(v)
                    }
                    C.ENCODING_PCM_24BIT -> {
                        val v = (limited * INT24_SCALE).coerceIn(-8388608.0, 8388607.0).toInt()
                        writeInt24(outputBuffer, v)
                    }
                    C.ENCODING_PCM_16BIT -> {
                        val dither = if (useDither) (Random.nextDouble() - Random.nextDouble()) * (1.0 / INT16_SCALE) else 0.0
                        val v = ((limited + dither) * INT16_SCALE).coerceIn(-32768.0, 32767.0).toInt().toShort()
                        outputBuffer.putShort(v)
                    }
                    else -> Unit
                }
            }
        }
        outputBuffer.flip()
    }

    private fun ensureChannelStates(chCount: Int) {
        if (channelBandStates.size != chCount) {
            channelBandStates = Array(chCount) { Array(BAND_COUNT) { BiquadState() } }
        }
    }

    private fun recalculateCoefficients(sampleRateHz: Int) {
        val sr = sampleRateHz.coerceAtLeast(8000).toDouble()
        val gains = bandGainsDb
        val newCoeffs = Array(BAND_COUNT) { BiquadCoeffs() }
        var mask = 0
        var maxBoostDb = 0f

        for (i in 0 until BAND_COUNT) {
            val gainDb = gains[i]
            if (gainDb > maxBoostDb) maxBoostDb = gainDb
            if (abs(gainDb) <= 0.05f) continue
            val fc = ParametricEqPresets.FREQUENCIES_HZ[i].toDouble()
            if (fc >= sr * 0.45) continue
            mask = mask or (1 shl i)
            newCoeffs[i] = when (i) {
                0 -> designLowShelf(sr, fc, gainDb.toDouble(), slope = 0.9)
                BAND_COUNT - 1 -> designHighShelf(sr, fc, gainDb.toDouble(), slope = 0.9)
                else -> designPeaking(sr, fc, gainDb.toDouble(), q = 1.41)
            }
        }
        activeEqMask = mask
        bandCoeffs = newCoeffs

        val preampDb = if (autoPreampEnabled && maxBoostDb > 0.2f) -maxBoostDb.toDouble() else 0.0
        preampLinear = 10.0.pow(preampDb / 20.0)

        recalculateCrossfeed(sr)
    }

    private fun recalculateCrossfeed(sr: Double) {
        val (fcut, feedDb) = when (crossfeedMode) {
            CROSSFEED_GENTLE -> 700.0 to -6.0
            CROSSFEED_STANDARD -> 700.0 to -4.5
            CROSSFEED_CMOY -> 650.0 to -3.0
            else -> return
        }
        val levelDb = 10.0.pow(feedDb / 20.0)
        val fc = fcut
        val x = exp(-2.0 * PI * fc / sr)
        // Standard BS2B single-pole low-pass + shelving filter equations
        val b1Lo = -x
        val a0Lo = levelDb * (1.0 - x)
        val b1Hi = -exp(-2.0 * PI * fc * 2.1 / sr)
        val a0Hi = 1.0 - levelDb * (1.0 + b1Hi) * 0.5
        val a1Hi = b1Hi

        bs2bA0Lo = a0Lo
        bs2bB1Lo = b1Lo
        bs2bA0Hi = a0Hi
        bs2bA1Hi = a1Hi
        bs2bB1Hi = b1Hi
    }

    private fun designPeaking(sr: Double, fc: Double, gainDb: Double, q: Double): BiquadCoeffs {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * fc / sr
        val alpha = sin(w0) / (2.0 * q)
        val cosW0 = cos(w0)
        val b0 = 1.0 + alpha * a
        val b1 = -2.0 * cosW0
        val b2 = 1.0 - alpha * a
        val a0 = 1.0 + alpha / a
        val a1 = -2.0 * cosW0
        val a2 = 1.0 - alpha / a
        return BiquadCoeffs(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }

    private fun designLowShelf(sr: Double, fc: Double, gainDb: Double, slope: Double): BiquadCoeffs {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * fc / sr
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
        val b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
        val b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
        val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
        val a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
        val a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
        return BiquadCoeffs(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }

    private fun designHighShelf(sr: Double, fc: Double, gainDb: Double, slope: Double): BiquadCoeffs {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * fc / sr
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val alpha = sinW0 / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
        val b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
        val b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
        val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
        val a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
        val a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
        return BiquadCoeffs(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }

    private fun softLimit(x: Double): Double {
        if (abs(x) <= 0.98) return x
        val sign = if (x >= 0.0) 1.0 else -1.0
        val excess = (abs(x) - 0.98) / 0.02
        return sign * (0.98 + 0.0199 * tanh(excess))
    }

    private fun readInt24(buf: ByteBuffer): Int {
        val b0 = buf.get().toInt() and 0xFF
        val b1 = buf.get().toInt() and 0xFF
        val b2 = buf.get().toInt()
        return b0 or (b1 shl 8) or (b2 shl 16)
    }

    private fun writeInt24(buf: ByteBuffer, value: Int) {
        buf.put((value and 0xFF).toByte())
        buf.put(((value ushr 8) and 0xFF).toByte())
        buf.put(((value ushr 16) and 0xFF).toByte())
    }

    companion object {
        const val BAND_COUNT = 10
        const val CROSSFEED_OFF = 0
        const val CROSSFEED_GENTLE = 1
        const val CROSSFEED_STANDARD = 2
        const val CROSSFEED_CMOY = 3

        private const val INT16_SCALE = 32768.0
        private const val INT24_SCALE = 8388608.0
        private const val INT32_SCALE = 2147483648.0

        fun parseBandsCsv(csv: String): FloatArray {
            val out = FloatArray(BAND_COUNT)
            val parts = csv.split(",")
            for (i in 0 until minOf(parts.size, BAND_COUNT)) {
                out[i] = parts[i].trim().toFloatOrNull()?.coerceIn(-12f, 12f) ?: 0f
            }
            return out
        }
    }
}
