package dev.azagra.music.audio

import android.content.Context
import android.media.AudioFormat
import android.net.Uri
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Heuristic verdict for real audio quality analysis.
 * Always presented in UI as a hint ("indicio"), never an absolute proof.
 */
enum class RealQualityVerdict {
    GENUINE,
    SUSPECT_TRANSCODE,
    PADDED_BIT_DEPTH,
    UPSAMPLED_SUSPECT,
    LOSSY_SOURCE,
    UNKNOWN;

    companion object {
        fun fromName(name: String?): RealQualityVerdict =
            entries.firstOrNull { it.name == name } ?: UNKNOWN
    }
}

/**
 * Output of [AudioQualityAnalyzer].
 */
data class RealQualityResult(
    val verdict: RealQualityVerdict,
    val effectiveBitDepth: Int?,
    val spectralCutoffHz: Int?,
)

/**
 * Pure-Kotlin real audio quality analyzer:
 * 1. Samples 3 × 10 s windows at 25%, 50%, and 75% of track duration (or the full track if ≤ 35 s).
 * 2. Effective bit-depth check on 24-bit sources: detects 16-bit audio zero-padded into 24-bit
 *    containers (`>= 99.9%` of samples having all 8 LSBs equal to zero -> [RealQualityVerdict.PADDED_BIT_DEPTH]).
 * 3. Spectral cutoff detection via averaged 8192-point Hann-windowed radix-2 FFT:
 *    - Abrupt > 40 dB drop within ~1 kHz below ~19 kHz on 44.1 kHz lossless -> [RealQualityVerdict.SUSPECT_TRANSCODE].
 *    - Abrupt drop below 24 kHz on >= 88.2 kHz / 24-bit lossless -> [RealQualityVerdict.UPSAMPLED_SUSPECT].
 *    - Lossy sources record the measured cutoff and return [RealQualityVerdict.LOSSY_SOURCE].
 */
object AudioQualityAnalyzer {
    const val FFT_SIZE = 8192
    private const val HOP_SIZE = FFT_SIZE / 2
    private const val WINDOW_DURATION_US = 10_000_000L // 10 seconds per window
    private const val SHORT_TRACK_THRESHOLD_US = 35_000_000L // <= 35 s -> analyze full track
    private const val PADDED_24BIT_ZERO_LSB_RATIO = 0.999
    private const val MIN_SAMPLES_FOR_BIT_DEPTH = 4096L
    private const val ABRUPT_DROP_DB = 40.0
    private const val CUTOFF_44K_THRESHOLD_HZ = 19_000
    private const val CUTOFF_HIRES_THRESHOLD_HZ = 24_000

    private val HANN_WINDOW: DoubleArray = DoubleArray(FFT_SIZE) { n ->
        0.5 * (1.0 - cos(2.0 * PI * n / (FFT_SIZE - 1).toDouble()))
    }

    /**
     * Analyzes a local audio track on disk or content URI.
     */
    fun analyzeTrack(
        context: Context,
        filePath: String?,
        contentUri: Uri?,
        durationMs: Long,
        declaredBitDepth: Int?,
        isLosslessContainer: Boolean,
        isCancelled: () -> Boolean = { false },
    ): RealQualityResult {
        val durationUs = durationMs * 1000L
        val windows: List<Pair<Long, Long>> = if (durationUs <= SHORT_TRACK_THRESHOLD_US || durationUs <= 0L) {
            listOf(0L to 0L) // full track
        } else {
            val w1 = (durationUs * 0.25).toLong().coerceAtLeast(0L)
            val w2 = (durationUs * 0.50).toLong().coerceAtLeast(0L)
            val w3 = (durationUs * 0.75).toLong().coerceAtMost((durationUs - WINDOW_DURATION_US).coerceAtLeast(0L))
            listOf(w1 to WINDOW_DURATION_US, w2 to WINDOW_DURATION_US, w3 to WINDOW_DURATION_US)
        }

        val spectrumAcc = SpectrumAccumulator()
        var detectedSampleRate = 0
        var totalBitDepthSamples = 0L
        var zeroLow8Samples = 0L
        var sawNative24Or32 = false

        for ((startUs, maxDurUs) in windows) {
            if (isCancelled()) return RealQualityResult(RealQualityVerdict.UNKNOWN, null, null)
            AudioPcmDecoder.decodeToFloatChunks(
                context = context,
                filePath = filePath,
                contentUri = contentUri,
                startUs = startUs,
                maxDurationUs = maxDurUs,
                isCancelled = isCancelled,
                onChunk = { samples, frameCount, sr, ch, pcmEncoding, rawBuffer ->
                    if (detectedSampleRate == 0) detectedSampleRate = sr
                    spectrumAcc.addInterleavedFloat(samples, frameCount, ch)

                    if (rawBuffer != null && (declaredBitDepth ?: 0) >= 24) {
                        when (pcmEncoding) {
                            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                                sawNative24Or32 = true
                                val dup = rawBuffer.duplicate()
                                val count = min(dup.remaining() / 3, frameCount * ch)
                                for (i in 0 until count) {
                                    val b0 = dup.get().toInt() and 0xFF
                                    dup.get()
                                    dup.get()
                                    totalBitDepthSamples++
                                    if (b0 == 0) zeroLow8Samples++
                                }
                            }
                            AudioFormat.ENCODING_PCM_32BIT -> {
                                sawNative24Or32 = true
                                val dup = rawBuffer.duplicate()
                                val count = min(dup.remaining() / 4, frameCount * ch)
                                for (i in 0 until count) {
                                    val v = dup.int
                                    totalBitDepthSamples++
                                    if ((v and 0xFFFF) == 0) zeroLow8Samples++
                                }
                            }
                        }
                    }
                },
            )
        }

        if (isCancelled() || detectedSampleRate <= 0) {
            return RealQualityResult(RealQualityVerdict.UNKNOWN, null, null)
        }

        val effectiveBitDepth: Int? = if (sawNative24Or32 && totalBitDepthSamples >= MIN_SAMPLES_FOR_BIT_DEPTH) {
            val ratio = zeroLow8Samples.toDouble() / totalBitDepthSamples.toDouble()
            if (ratio >= PADDED_24BIT_ZERO_LSB_RATIO) 16 else 24
        } else {
            declaredBitDepth
        }

        val avgSpectrum = spectrumAcc.averagePowerSpectrum()
        val cutoffHz = if (avgSpectrum != null) {
            detectSpectralCutoffHz(avgSpectrum, detectedSampleRate)
        } else {
            null
        }

        val verdict = classifyQuality(
            sampleRateHz = detectedSampleRate,
            declaredBitDepth = declaredBitDepth,
            isLosslessContainer = isLosslessContainer,
            effectiveBitDepth = effectiveBitDepth,
            spectralCutoffHz = cutoffHz,
        )

        return RealQualityResult(
            verdict = verdict,
            effectiveBitDepth = effectiveBitDepth,
            spectralCutoffHz = cutoffHz,
        )
    }

    /**
     * Pure helper to check whether 24-bit integer PCM samples are zero-padded 16-bit audio.
     * Returns `16` if >= 99.9% of samples have their lowest 8 bits equal to zero, else `24`.
     */
    fun analyzeEffectiveBitDepth24(samplesInt24: IntArray): Int {
        if (samplesInt24.isEmpty()) return 24
        var zeroLow8 = 0
        for (s in samplesInt24) {
            if ((s and 0xFF) == 0) zeroLow8++
        }
        val ratio = zeroLow8.toDouble() / samplesInt24.size.toDouble()
        return if (ratio >= PADDED_24BIT_ZERO_LSB_RATIO) 16 else 24
    }

    /**
     * Pure helper to detect spectral cutoff directly from a mono float signal (for tests and DSP).
     */
    fun detectSpectralCutoffFromMono(samples: FloatArray, sampleRateHz: Int): Int? {
        val acc = SpectrumAccumulator()
        acc.addInterleavedFloat(samples, samples.size, channelCount = 1)
        val avg = acc.averagePowerSpectrum() ?: return null
        return detectSpectralCutoffHz(avg, sampleRateHz)
    }

    /**
     * Detects the frequency where the averaged magnitude spectrum drops abruptly by > 40 dB
     * within ~1 kHz and stays at the noise floor up to Nyquist.
     */
    fun detectSpectralCutoffHz(avgPowerSpectrum: DoubleArray, sampleRateHz: Int): Int {
        val halfBins = avgPowerSpectrum.size
        val nyquistHz = sampleRateHz / 2
        val hzPerBin = sampleRateHz.toDouble() / FFT_SIZE.toDouble()

        // Reference level in mid-band (1 kHz .. 8 kHz)
        val refStartBin = (1000.0 / hzPerBin).toInt().coerceIn(1, halfBins - 1)
        val refEndBin = (8000.0 / hzPerBin).toInt().coerceIn(refStartBin + 1, halfBins - 1)
        var refPowerSum = 0.0
        for (b in refStartBin..refEndBin) {
            refPowerSum += avgPowerSpectrum[b]
        }
        val refMeanPower = refPowerSum / (refEndBin - refStartBin + 1).toDouble()
        if (refMeanPower <= 1e-18) return nyquistHz
        val refDb = 10.0 * log10(refMeanPower)

        // Compute band-averaged dB every 500 Hz from 10 kHz up to Nyquist
        val stepHz = 500
        val startHz = 10_000
        val bandCount = ((nyquistHz - startHz) / stepHz).coerceAtLeast(1)
        val bandDb = DoubleArray(bandCount)
        for (i in 0 until bandCount) {
            val fLo = startHz + i * stepHz
            val fHi = min(nyquistHz, fLo + stepHz)
            val bLo = (fLo / hzPerBin).toInt().coerceIn(1, halfBins - 1)
            val bHi = (fHi / hzPerBin).toInt().coerceIn(bLo, halfBins - 1)
            var sum = 0.0
            for (b in bLo..bHi) sum += avgPowerSpectrum[b]
            val meanP = max(sum / (bHi - bLo + 1).toDouble(), 1e-20)
            bandDb[i] = 10.0 * log10(meanP)
        }

        // Look for an abrupt cliff (> 40 dB drop within ~1 kHz = 2 bands) where everything above stays low
        val dropThresholdDb = refDb - ABRUPT_DROP_DB
        for (i in 0 until bandCount - 2) {
            val localDrop = bandDb[i] - bandDb[i + 2]
            val isBelowFloor = bandDb[i + 2] <= dropThresholdDb
            if (isBelowFloor && (localDrop >= ABRUPT_DROP_DB || bandDb[i] > dropThresholdDb + 10.0)) {
                // Verify all remaining bands up to near-Nyquist stay below the floor
                var staysBelow = true
                for (j in (i + 2) until bandCount) {
                    if (bandDb[j] > dropThresholdDb + 6.0) {
                        staysBelow = false
                        break
                    }
                }
                if (staysBelow) {
                    return startHz + (i + 1) * stepHz
                }
            }
        }

        // Fallback: if high bands are already uniformly below -40 dB from a lower frequency, find last active band
        var lastActiveBand = bandCount - 1
        while (lastActiveBand >= 0 && bandDb[lastActiveBand] <= dropThresholdDb) {
            lastActiveBand--
        }
        return if (lastActiveBand < bandCount - 2 && lastActiveBand >= 0) {
            startHz + (lastActiveBand + 1) * stepHz
        } else {
            nyquistHz
        }
    }

    /**
     * Pure classification rules mapping measured metrics to [RealQualityVerdict].
     */
    fun classifyQuality(
        sampleRateHz: Int,
        declaredBitDepth: Int?,
        isLosslessContainer: Boolean,
        effectiveBitDepth: Int?,
        spectralCutoffHz: Int?,
    ): RealQualityVerdict {
        if (!isLosslessContainer) {
            return RealQualityVerdict.LOSSY_SOURCE
        }
        if ((declaredBitDepth ?: 0) >= 24 && effectiveBitDepth != null && effectiveBitDepth <= 16) {
            return RealQualityVerdict.PADDED_BIT_DEPTH
        }
        if (sampleRateHz >= 88_200 && spectralCutoffHz != null && spectralCutoffHz < CUTOFF_HIRES_THRESHOLD_HZ) {
            return RealQualityVerdict.UPSAMPLED_SUSPECT
        }
        if (sampleRateHz in 40_000..50_000 && spectralCutoffHz != null && spectralCutoffHz < CUTOFF_44K_THRESHOLD_HZ) {
            return RealQualityVerdict.SUSPECT_TRANSCODE
        }
        return if (spectralCutoffHz != null) RealQualityVerdict.GENUINE else RealQualityVerdict.UNKNOWN
    }

    /**
     * Streaming accumulator that mixes channels to mono, slices into 50%-overlapping
     * 8192-sample Hann-windowed frames, and averages the FFT power spectrum.
     */
    internal class SpectrumAccumulator {
        private val monoRing = DoubleArray(FFT_SIZE)
        private var fillCount = 0
        private val real = DoubleArray(FFT_SIZE)
        private val imag = DoubleArray(FFT_SIZE)
        private val powerSum = DoubleArray(FFT_SIZE / 2 + 1)
        private var frameBlocks = 0

        fun addInterleavedFloat(samples: FloatArray, frameCount: Int, channelCount: Int) {
            val ch = channelCount.coerceAtLeast(1)
            val invCh = 1.0 / ch.toDouble()
            var idx = 0
            for (f in 0 until frameCount) {
                var mono = 0.0
                for (c in 0 until ch) {
                    mono += samples[idx++].toDouble()
                }
                monoRing[fillCount++] = mono * invCh
                if (fillCount == FFT_SIZE) {
                    accumulateCurrentFrame()
                    // 50% overlap shift
                    System.arraycopy(monoRing, HOP_SIZE, monoRing, 0, HOP_SIZE)
                    fillCount = HOP_SIZE
                }
            }
        }

        private fun accumulateCurrentFrame() {
            for (i in 0 until FFT_SIZE) {
                real[i] = monoRing[i] * HANN_WINDOW[i]
                imag[i] = 0.0
            }
            fftRadix2(real, imag)
            val half = FFT_SIZE / 2
            for (k in 0..half) {
                val r = real[k]
                val im = imag[k]
                powerSum[k] += r * r + im * im
            }
            frameBlocks++
        }

        fun averagePowerSpectrum(): DoubleArray? {
            if (frameBlocks == 0) return null
            val inv = 1.0 / frameBlocks.toDouble()
            return DoubleArray(powerSum.size) { k -> powerSum[k] * inv }
        }
    }

    /**
     * In-place iterative Cooley-Tukey radix-2 FFT (`n` must be a power of 2).
     */
    internal fun fftRadix2(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }

        var len = 2
        while (len <= n) {
            val halfLen = len shr 1
            val angle = -2.0 * PI / len.toDouble()
            val wLenR = cos(angle)
            val wLenI = sin(angle)
            var i = 0
            while (i < n) {
                var wR = 1.0
                var wI = 0.0
                for (k in 0 until halfLen) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + halfLen] * wR - imag[i + k + halfLen] * wI
                    val vI = real[i + k + halfLen] * wI + imag[i + k + halfLen] * wR
                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + halfLen] = uR - vR
                    imag[i + k + halfLen] = uI - vI
                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }
    }
}
