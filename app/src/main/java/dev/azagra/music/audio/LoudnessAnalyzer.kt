package dev.azagra.music.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Integrated loudness (LUFS) and 4x oversampled true peak (dBTP) result
 * measured per ITU-R BS.1770-4 / EBU R128.
 */
data class LoudnessMeasurement(
    val integratedLoudnessLufs: Double,
    val truePeakDbtp: Double,
    val truePeakLinear: Double,
    val totalFrames: Long,
)

/**
 * Pure-Kotlin streaming ITU-R BS.1770-4 / EBU R128 loudness & 4x oversampled true-peak analyzer.
 *
 * Implements:
 * - Two-stage K-weighting filter (Stage 1 pre-filter high-shelf + Stage 2 RLB high-pass),
 *   using exact ITU-R BS.1770-4 coefficients at 48 kHz and bilinear-transformed prototypes at
 *   all other sample rates (44.1 kHz, 88.2 kHz, 96 kHz, 192 kHz, etc.).
 * - 400 ms gating blocks with 75% overlap (100 ms sub-block hop).
 * - Two-pass gating: absolute gate at -70.0 LUFS and relative gate at -10.0 LU.
 * - 4x oversampled true-peak detector using a 4-phase polyphase windowed-sinc FIR interpolator
 *   (48 total taps, 12 taps per phase).
 */
class LoudnessAnalyzer(
    val sampleRateHz: Int,
    val channelCount: Int,
) {
    private class Biquad(
        private val b0: Double,
        private val b1: Double,
        private val b2: Double,
        private val a1: Double,
        private val a2: Double,
    ) {
        private var z1 = 0.0
        private var z2 = 0.0

        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
    }

    private val chCount = channelCount.coerceIn(1, 8)
    private val stage1Filters: Array<Biquad>
    private val stage2Filters: Array<Biquad>
    private val channelWeights: DoubleArray

    // 100 ms sub-block accumulation (4 sub-blocks = 400 ms block with 75% overlap)
    private val hopFrames: Int = (sampleRateHz / 10).coerceAtLeast(1)
    private var hopFrameCounter: Int = 0
    private val currentHopSumSq = DoubleArray(chCount)
    private val ringHopSumSq = Array(4) { DoubleArray(chCount) }
    private var completedHops: Int = 0
    private val blockEnergies = ArrayList<Double>(2048)

    // 4x oversampling polyphase FIR history per channel (12 taps per phase)
    private val firHistory = Array(chCount) { DoubleArray(TAPS_PER_PHASE) }
    private var firIndex = 0
    private var maxTruePeakLinear = 0.0
    private var totalFramesProcessed = 0L

    init {
        val (s1, s2) = designKWeightingCoeffs(sampleRateHz.toDouble())
        stage1Filters = Array(chCount) { Biquad(s1[0], s1[1], s1[2], s1[3], s1[4]) }
        stage2Filters = Array(chCount) { Biquad(s2[0], s2[1], s2[2], s2[3], s2[4]) }
        channelWeights = DoubleArray(chCount) { ch ->
            when {
                chCount >= 6 && ch == 3 -> 0.0 // LFE excluded per BS.1770-4
                chCount >= 5 && (ch == 4 || ch == 5) -> 1.4125375446227544 // +1.5 dB surround weight
                else -> 1.0
            }
        }
    }

    /**
     * Feeds interleaved floating-point PCM samples in `[-1.0, +1.0]`.
     */
    fun processInterleavedFloat(samples: FloatArray, frameCount: Int = samples.size / chCount) {
        var idx = 0
        for (f in 0 until frameCount) {
            for (ch in 0 until chCount) {
                processChannelSample(ch, samples[idx++].toDouble())
            }
            advanceFrame()
        }
    }

    /**
     * Feeds interleaved 16-bit signed PCM samples.
     */
    fun processInterleavedPcm16(samples: ShortArray, frameCount: Int = samples.size / chCount) {
        var idx = 0
        for (f in 0 until frameCount) {
            for (ch in 0 until chCount) {
                processChannelSample(ch, samples[idx++].toDouble() / 32768.0)
            }
            advanceFrame()
        }
    }

    /**
     * Feeds a single stereo frame directly (useful for tests and streaming loops).
     */
    fun processFrame(frame: DoubleArray) {
        for (ch in 0 until chCount) {
            processChannelSample(ch, frame[ch])
        }
        advanceFrame()
    }

    private fun processChannelSample(ch: Int, rawSample: Double) {
        // 1. Update 4x oversampled true peak
        val hist = firHistory[ch]
        hist[firIndex] = rawSample
        val absRaw = abs(rawSample)
        if (absRaw > maxTruePeakLinear) {
            maxTruePeakLinear = absRaw
        }
        for (phase in 0 until OVERSAMPLE_FACTOR) {
            val coeffs = POLYPHASE_COEFFS[phase]
            var acc = 0.0
            var hIdx = firIndex
            for (t in 0 until TAPS_PER_PHASE) {
                acc += coeffs[t] * hist[hIdx]
                hIdx = if (hIdx == 0) TAPS_PER_PHASE - 1 else hIdx - 1
            }
            val absInterp = abs(acc)
            if (absInterp > maxTruePeakLinear) {
                maxTruePeakLinear = absInterp
            }
        }

        // 2. Apply Stage 1 + Stage 2 K-weighting and accumulate squared energy
        val s1 = stage1Filters[ch].process(rawSample)
        val s2 = stage2Filters[ch].process(s1)
        currentHopSumSq[ch] += s2 * s2
    }

    private fun advanceFrame() {
        firIndex = (firIndex + 1) % TAPS_PER_PHASE
        totalFramesProcessed++
        hopFrameCounter++
        if (hopFrameCounter >= hopFrames) {
            commitHop()
        }
    }

    private fun commitHop() {
        val slot = completedHops % 4
        val dst = ringHopSumSq[slot]
        for (ch in 0 until chCount) {
            dst[ch] = currentHopSumSq[ch]
            currentHopSumSq[ch] = 0.0
        }
        completedHops++
        hopFrameCounter = 0

        if (completedHops >= 4) {
            val blockFrames = hopFrames * 4.0
            var weightedEnergy = 0.0
            for (ch in 0 until chCount) {
                val w = channelWeights[ch]
                if (w == 0.0) continue
                var sum4 = 0.0
                for (k in 0 until 4) {
                    sum4 += ringHopSumSq[k][ch]
                }
                weightedEnergy += w * (sum4 / blockFrames)
            }
            blockEnergies.add(weightedEnergy)
        }
    }

    /**
     * Finalizes the measurement and returns integrated loudness (LUFS) and 4x true peak (dBTP).
     * Returns `null` if the audio stream was completely silent or too short (< 1 frame).
     */
    fun finish(): LoudnessMeasurement? {
        if (totalFramesProcessed <= 0L) return null

        // Fallback for very short clips (< 400 ms): use whatever energy was accumulated
        if (blockEnergies.isEmpty()) {
            var weightedEnergy = 0.0
            for (ch in 0 until chCount) {
                val w = channelWeights[ch]
                if (w == 0.0) continue
                var sum = currentHopSumSq[ch]
                for (k in 0 until minOf(completedHops, 4)) {
                    sum += ringHopSumSq[k][ch]
                }
                weightedEnergy += w * (sum / totalFramesProcessed.toDouble())
            }
            if (weightedEnergy <= 1e-12) return null
            val lufs = -0.691 + 10.0 * log10(weightedEnergy)
            val peakDbtp = 20.0 * log10(max(maxTruePeakLinear, 1e-12))
            return LoudnessMeasurement(
                integratedLoudnessLufs = lufs,
                truePeakDbtp = peakDbtp,
                truePeakLinear = maxTruePeakLinear,
                totalFrames = totalFramesProcessed,
            )
        }

        // Pass 1: Absolute gate at -70.0 LUFS
        val absGateLinear = 10.0.pow((ABSOLUTE_GATE_LUFS + 0.691) / 10.0)
        var absSum = 0.0
        var absCount = 0
        for (e in blockEnergies) {
            if (e > absGateLinear) {
                absSum += e
                absCount++
            }
        }
        if (absCount == 0) return null

        val ungatedMean = absSum / absCount.toDouble()
        val relativeThresholdLufs = (-0.691 + 10.0 * log10(ungatedMean)) + RELATIVE_GATE_LU
        val relGateLinear = 10.0.pow((relativeThresholdLufs + 0.691) / 10.0)

        // Pass 2: Relative gate at -10.0 LU below Pass-1 average
        var relSum = 0.0
        var relCount = 0
        for (e in blockEnergies) {
            if (e > absGateLinear && e > relGateLinear) {
                relSum += e
                relCount++
            }
        }
        if (relCount == 0) return null

        val gatedMean = relSum / relCount.toDouble()
        val integratedLufs = -0.691 + 10.0 * log10(gatedMean)
        val peakDbtp = 20.0 * log10(max(maxTruePeakLinear, 1e-12))

        return LoudnessMeasurement(
            integratedLoudnessLufs = integratedLufs,
            truePeakDbtp = peakDbtp,
            truePeakLinear = maxTruePeakLinear,
            totalFrames = totalFramesProcessed,
        )
    }

    companion object {
        private const val ABSOLUTE_GATE_LUFS = -70.0
        private const val RELATIVE_GATE_LU = -10.0
        private const val OVERSAMPLE_FACTOR = 4
        private const val TAPS_PER_PHASE = 12

        /**
         * Precomputed 4-phase polyphase windowed-sinc FIR kernel for 4x true-peak interpolation.
         * Each phase is normalized to unit DC gain.
         */
        private val POLYPHASE_COEFFS: Array<DoubleArray> = buildPolyphaseKernel()

        private fun buildPolyphaseKernel(): Array<DoubleArray> {
            val totalTaps = OVERSAMPLE_FACTOR * TAPS_PER_PHASE
            val center = (totalTaps - 1) / 2.0
            val fullKernel = DoubleArray(totalTaps)
            for (n in 0 until totalTaps) {
                val x = (n - center) / OVERSAMPLE_FACTOR.toDouble()
                val sinc = if (abs(x) < 1e-9) 1.0 else sin(PI * x) / (PI * x)
                // Blackman-Harris-like / Hann window for clean stopband attenuation
                val window = 0.5 * (1.0 - cos(2.0 * PI * n / (totalTaps - 1).toDouble()))
                fullKernel[n] = sinc * window
            }
            return Array(OVERSAMPLE_FACTOR) { phase ->
                val phaseTaps = DoubleArray(TAPS_PER_PHASE)
                var sum = 0.0
                for (t in 0 until TAPS_PER_PHASE) {
                    val v = fullKernel[t * OVERSAMPLE_FACTOR + phase]
                    phaseTaps[t] = v
                    sum += v
                }
                if (abs(sum) > 1e-9) {
                    for (t in 0 until TAPS_PER_PHASE) {
                        phaseTaps[t] /= sum
                    }
                }
                phaseTaps
            }
        }

        /**
         * Returns `[b0, b1, b2, a1, a2]` for Stage 1 (pre-filter high-shelf) and Stage 2 (RLB high-pass).
         */
        internal fun designKWeightingCoeffs(fs: Double): Pair<DoubleArray, DoubleArray> {
            if (abs(fs - 48_000.0) < 0.5) {
                // Exact published ITU-R BS.1770-4 Table 1 & Table 2 coefficients for 48 kHz
                val stage1 = doubleArrayOf(
                    1.53512485958697,
                    -2.69169618940638,
                    1.19839281085285,
                    -1.69065929318241,
                    0.73248077421585,
                )
                val stage2 = doubleArrayOf(
                    1.0,
                    -2.0,
                    1.0,
                    -1.99004745483398,
                    0.99007225036621,
                )
                return stage1 to stage2
            }

            // Stage 1: bilinear transform of ITU-R BS.1770-4 high-shelf prototype
            val db = 3.999843853973347
            val f0Stage1 = 1681.974450955533
            val qStage1 = 0.7071752369554196
            val k1 = tan(PI * f0Stage1 / fs)
            val vh = 10.0.pow(db / 20.0)
            val vb = vh.pow(0.4996667741545416)
            val a0s1 = 1.0 + k1 / qStage1 + k1 * k1
            val s1 = doubleArrayOf(
                (vh + vb * k1 / qStage1 + k1 * k1) / a0s1,
                2.0 * (k1 * k1 - vh) / a0s1,
                (vh - vb * k1 / qStage1 + k1 * k1) / a0s1,
                2.0 * (k1 * k1 - 1.0) / a0s1,
                (1.0 - k1 / qStage1 + k1 * k1) / a0s1,
            )

            // Stage 2: bilinear transform of ITU-R BS.1770-4 RLB high-pass prototype
            val f0Stage2 = 38.13547087602444
            val qStage2 = 0.5003270373238773
            val k2 = tan(PI * f0Stage2 / fs)
            val a0s2 = 1.0 + k2 / qStage2 + k2 * k2
            val s2 = doubleArrayOf(
                1.0 / a0s2,
                -2.0 / a0s2,
                1.0 / a0s2,
                2.0 * (k2 * k2 - 1.0) / a0s2,
                (1.0 - k2 / qStage2 + k2 * k2) / a0s2,
            )

            return s1 to s2
        }

        /**
         * Computes album-level integrated loudness (LUFS) by energy-averaging per-track LUFS values.
         */
        fun aggregateAlbumLoudnessLufs(trackLufsValues: List<Double>): Double? {
            val valid = trackLufsValues.filter { it.isFinite() }
            if (valid.isEmpty()) return null
            var sumEnergy = 0.0
            for (lufs in valid) {
                sumEnergy += 10.0.pow((lufs + 0.691) / 10.0)
            }
            val meanEnergy = sumEnergy / valid.size.toDouble()
            return -0.691 + 10.0 * log10(meanEnergy)
        }
    }
}
