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
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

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

    private class FlatBiquadBank(
        @JvmField val b0: DoubleArray = DoubleArray(BAND_COUNT) { 1.0 },
        @JvmField val b1: DoubleArray = DoubleArray(BAND_COUNT),
        @JvmField val b2: DoubleArray = DoubleArray(BAND_COUNT),
        @JvmField val a1: DoubleArray = DoubleArray(BAND_COUNT),
        @JvmField val a2: DoubleArray = DoubleArray(BAND_COUNT),
        @JvmField val activeBands: IntArray = IntArray(0),
    )

    @Volatile private var eqEnabled: Boolean = false
    @Volatile private var bandGainsDb: FloatArray = FloatArray(BAND_COUNT)
    @Volatile private var autoPreampEnabled: Boolean = true
    @Volatile private var crossfeedMode: Int = CROSSFEED_OFF
    @Volatile private var carModeBypassCrossfeed: Boolean = false
    @Volatile private var ditherEnabled: Boolean = true
    @Volatile private var floatOutputPreferred: Boolean = false
    @Volatile private var outputRoute: OutputRoute = OutputRoute.SPEAKER_OR_WIRED
    @Volatile private var bluetoothBitsPerSample: Int? = null
    @Volatile private var bluetoothCodecName: String? = null
    @Volatile private var sourceBitDepthHint: Int? = null
    @Volatile private var sourceIsLossy: Boolean = false
    @Volatile private var sourceHasPeakInfo: Boolean = false
    @Volatile private var lossyHeadroomDb: Double = OutputDepthPolicy.DEFAULT_LOSSY_HEADROOM_DB
    @Volatile private var replayGainDb: Double = 0.0
    @Volatile private var replayGainTargetLinear: Double = 1.0
    @Volatile private var replayGainRampMs: Double = DEFAULT_REPLAYGAIN_RAMP_MS
    @Volatile private var replayGainRampPending: Boolean = false

    @Volatile private var preampLinear: Double = 1.0
    @Volatile private var activeEqMask: Int = 0

    // Audio-thread smooth linear gain ramp state (5..20 ms on gapless track changes)
    private var currentReplayGainLinear: Double = 1.0
    private var rampStepLinear: Double = 0.0
    private var rampRemainingFrames: Int = 0

    // Latched only inside onConfigure() so output format/dither never mutates mid-buffer
    private var configuredDecision: OutputDepthDecision = OutputDepthDecision(
        mode = OutputDepthMode.BYPASS_BIT_PERFECT,
        applyDither = false,
        headroomDb = 0.0,
    )
    private var configuredHeadroomLinear: Double = 1.0
    private var lastConfiguredInputEncoding: Int = C.ENCODING_INVALID
    private var lastConfiguredOutputEncoding: Int = C.ENCODING_INVALID

    // Fast allocation-free xorshift64 PRNG for audio-thread TPDF dither
    private var rngState: Long = 0x9E3779B97F4A7C15UL.toLong()

    // Flat coefficient snapshot & flat per-channel biquad states (zero nested objects in hot loop)
    @Volatile private var flatBank: FlatBiquadBank = FlatBiquadBank()
    private var stateChannelCount: Int = 0
    private var stateZ1: DoubleArray = DoubleArray(0)
    private var stateZ2: DoubleArray = DoubleArray(0)

    // Reusable scratch buffers on audio thread (zero per-queueInput allocations)
    private var floatScratch: FloatArray = FloatArray(0)
    private var shortScratch: ShortArray = ShortArray(0)
    private var intScratch: IntArray = IntArray(0)
    private var doubleScratch: DoubleArray = DoubleArray(0)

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

    fun isEqOrCrossfeedActive(): Boolean = isEffectiveEqActive() || isEffectiveCrossfeedActive()

    fun currentReplayGainDb(): Double = replayGainDb

    fun isDspActive(): Boolean =
        isEffectiveEqActive() || isEffectiveCrossfeedActive() || abs(replayGainDb) > 0.01

    fun isProcessingActive(): Boolean = isDspActive() || configuredDecision.requiresProcessing

    fun currentDecision(): OutputDepthDecision = configuredDecision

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
        lossyHeadroomDb: Double = this.lossyHeadroomDb,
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
        this.lossyHeadroomDb = lossyHeadroomDb.coerceIn(
            OutputDepthPolicy.MIN_LOSSY_HEADROOM_DB,
            OutputDepthPolicy.MAX_LOSSY_HEADROOM_DB,
        )

        return syncCoefficientsAndCheckBypass()
    }

    /**
     * Updates output route context (direct/USB, Bluetooth codec depth, Android Auto/car, speaker).
     * Returns `true` if a pipeline reconfigure is needed (never mutates active buffer format).
     */
    @Synchronized
    fun updateRouteContext(
        route: OutputRoute,
        bluetoothBitsPerSample: Int? = null,
        bluetoothCodecName: String? = null,
    ): Boolean {
        this.outputRoute = route
        this.bluetoothBitsPerSample = bluetoothBitsPerSample
        this.bluetoothCodecName = bluetoothCodecName
        return checkReconfigureNeeded()
    }

    /**
     * Updates per-track metadata hints before preparing the next track.
     * Does not mutate the currently configured format; takes effect on the next [onConfigure].
     */
    @Synchronized
    fun updateTrackContext(
        sourceBitDepth: Int?,
        isLossySource: Boolean,
        hasPeakInfo: Boolean = false,
    ): Boolean {
        this.sourceBitDepthHint = sourceBitDepth
        this.sourceIsLossy = isLossySource
        this.sourceHasPeakInfo = hasPeakInfo
        return checkReconfigureNeeded()
    }

    /**
     * Updates the 64-bit ReplayGain stage (applied before EQ) with a smooth 5..20 ms ramp
     * so gapless track transitions and live analysis updates never click.
     *
     * Returns `true` if a pipeline reconfigure is needed (e.g. leaving or entering bit-perfect bypass).
     */
    @Synchronized
    fun updateReplayGainDb(gainDb: Double, rampMs: Double = DEFAULT_REPLAYGAIN_RAMP_MS): Boolean {
        val clampedDb = if (gainDb.isFinite()) {
            gainDb.coerceIn(ReplayGainCalculator.MIN_GAIN_DB, ReplayGainCalculator.MAX_GAIN_DB)
        } else {
            0.0
        }
        val clampedRamp = rampMs.coerceIn(MIN_REPLAYGAIN_RAMP_MS, MAX_REPLAYGAIN_RAMP_MS)
        replayGainDb = clampedDb
        replayGainTargetLinear = 10.0.pow(clampedDb / 20.0)
        replayGainRampMs = clampedRamp
        replayGainRampPending = true
        return checkReconfigureNeeded()
    }

    /**
     * Immediately snaps the ReplayGain ramp to its target value (used on flush / fresh track start).
     */
    private fun snapReplayGainToTarget() {
        currentReplayGainLinear = replayGainTargetLinear
        rampStepLinear = 0.0
        rampRemainingFrames = 0
        replayGainRampPending = false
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
    fun updateDitherEnabled(enabled: Boolean): Boolean {
        ditherEnabled = enabled
        return checkReconfigureNeeded()
    }

    /**
     * Enables promoting 64-bit DSP output directly to [C.ENCODING_PCM_FLOAT] when processing is
     * active on non-direct mixer routes (Bluetooth, Android Auto, Speaker, Wired), avoiding
     * intermediate integer quantization prior to AudioFlinger's 32-bit float mixer.
     */
    @Synchronized
    fun setFloatOutputPreferred(preferred: Boolean): Boolean {
        if (floatOutputPreferred == preferred) return false
        floatOutputPreferred = preferred
        return checkReconfigureNeeded()
    }

    private fun shouldPromoteActiveOutputToFloat(): Boolean =
        floatOutputPreferred && outputRoute != OutputRoute.DIRECT_USB

    private fun syncCoefficientsAndCheckBypass(): Boolean {
        recalculateCoefficients(currentSampleRateHz)
        return checkReconfigureNeeded()
    }

    private fun evaluatePolicy(inputEncoding: Int): OutputDepthDecision {
        val isFloatTarget = inputEncoding == C.ENCODING_PCM_FLOAT || shouldPromoteActiveOutputToFloat()
        val inferredBitDepth = when (inputEncoding) {
            C.ENCODING_PCM_16BIT -> sourceBitDepthHint ?: 16
            C.ENCODING_PCM_24BIT -> sourceBitDepthHint ?: 24
            C.ENCODING_PCM_32BIT -> sourceBitDepthHint ?: 32
            C.ENCODING_PCM_FLOAT -> sourceBitDepthHint
            else -> sourceBitDepthHint
        }
        return OutputDepthPolicy.decide(
            sourceBitDepth = inferredBitDepth,
            sourceIsFloat = isFloatTarget,
            route = outputRoute,
            bluetoothBitsPerSample = bluetoothBitsPerSample,
            bluetoothCodecName = bluetoothCodecName,
            dspActive = isDspActive(),
            isLossySource = sourceIsLossy,
            hasPeakInfo = sourceHasPeakInfo,
            lossyHeadroomDb = lossyHeadroomDb,
            ditherEnabled = ditherEnabled,
        )
    }

    private fun resolveActiveOutputEncoding(inputEncoding: Int, mode: OutputDepthMode): Int = when (mode) {
        OutputDepthMode.BYPASS_BIT_PERFECT -> C.ENCODING_INVALID
        OutputDepthMode.PCM_16_TPDF -> C.ENCODING_PCM_16BIT
        OutputDepthMode.FLOAT_NO_DITHER -> {
            if (shouldPromoteActiveOutputToFloat()) C.ENCODING_PCM_FLOAT else inputEncoding
        }
    }

    private fun checkReconfigureNeeded(): Boolean {
        val refEncoding = if (lastConfiguredInputEncoding != C.ENCODING_INVALID) {
            lastConfiguredInputEncoding
        } else {
            C.ENCODING_PCM_FLOAT
        }
        val nextDecision = evaluatePolicy(refEncoding)
        val nextActive = nextDecision.requiresProcessing
        val nextOutEncoding = resolveActiveOutputEncoding(refEncoding, nextDecision.mode)
        val headroomChanged = abs(nextDecision.headroomDb - configuredDecision.headroomDb) > 0.01
        val ditherChanged = nextDecision.applyDither != configuredDecision.applyDither
        val changed = nextActive != lastEffectiveActive ||
            nextOutEncoding != lastConfiguredOutputEncoding ||
            headroomChanged ||
            ditherChanged
        lastEffectiveActive = nextActive
        return changed
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val inputEncoding = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_FLOAT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_16BIT -> inputAudioFormat.encoding
            else -> {
                lastConfiguredInputEncoding = C.ENCODING_INVALID
                lastConfiguredOutputEncoding = C.ENCODING_INVALID
                lastEffectiveActive = false
                configuredDecision = OutputDepthDecision(OutputDepthMode.BYPASS_BIT_PERFECT, false, 0.0)
                configuredHeadroomLinear = 1.0
                return AudioProcessor.AudioFormat.NOT_SET
            }
        }
        if (inputAudioFormat.channelCount !in 1..8 || inputAudioFormat.sampleRate <= 0) {
            lastConfiguredInputEncoding = C.ENCODING_INVALID
            lastConfiguredOutputEncoding = C.ENCODING_INVALID
            lastEffectiveActive = false
            configuredDecision = OutputDepthDecision(OutputDepthMode.BYPASS_BIT_PERFECT, false, 0.0)
            configuredHeadroomLinear = 1.0
            return AudioProcessor.AudioFormat.NOT_SET
        }

        lastConfiguredInputEncoding = inputEncoding
        val decision = evaluatePolicy(inputEncoding)
        configuredDecision = decision
        configuredHeadroomLinear = 10.0.pow(decision.headroomDb / 20.0)
        lastEffectiveActive = decision.requiresProcessing

        if (!decision.requiresProcessing) {
            lastConfiguredOutputEncoding = C.ENCODING_INVALID
            return AudioProcessor.AudioFormat.NOT_SET
        }

        val outputEncoding = resolveActiveOutputEncoding(inputEncoding, decision.mode)
        if (outputEncoding == C.ENCODING_INVALID) {
            lastConfiguredOutputEncoding = C.ENCODING_INVALID
            return AudioProcessor.AudioFormat.NOT_SET
        }

        lastConfiguredOutputEncoding = outputEncoding
        currentSampleRateHz = inputAudioFormat.sampleRate
        recalculateCoefficients(currentSampleRateHz)
        ensureChannelStates(inputAudioFormat.channelCount)
        return AudioProcessor.AudioFormat(
            inputAudioFormat.sampleRate,
            inputAudioFormat.channelCount,
            outputEncoding,
        )
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        resetFilterStates()
        snapReplayGainToTarget()
    }

    override fun onReset() {
        stateChannelCount = 0
        stateZ1 = DoubleArray(0)
        stateZ2 = DoubleArray(0)
        floatScratch = FloatArray(0)
        shortScratch = ShortArray(0)
        intScratch = IntArray(0)
        doubleScratch = DoubleArray(0)
        resetFilterStates()
        snapReplayGainToTarget()
    }

    private fun resetFilterStates() {
        stateZ1.fill(0.0)
        stateZ2.fill(0.0)
        xfeedLoL = 0.0
        xfeedLoR = 0.0
        xfeedHiZ1L = 0.0
        xfeedHiZ1R = 0.0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val chCount = inputAudioFormat.channelCount
        val inEncoding = inputAudioFormat.encoding
        val outEncoding = outputAudioFormat.encoding
        if (chCount <= 0) return

        val decision = configuredDecision
        val dspOn = isDspActive()
        if (!decision.requiresProcessing && !dspOn && inEncoding == outEncoding) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        ensureChannelStates(chCount)
        val inBytesPerSample = bytesPerSample(inEncoding)
        val outBytesPerSample = bytesPerSample(outEncoding)
        if (inBytesPerSample <= 0 || outBytesPerSample <= 0) return

        val inFrameSize = inBytesPerSample * chCount
        val outFrameSize = outBytesPerSample * chCount
        val frameCount = remaining / inFrameSize
        if (frameCount == 0) return

        val outputBuffer = replaceOutputBuffer(frameCount * outFrameSize)
        val bank = flatBank
        val activeBands = bank.activeBands
        val eqOn = eqEnabled && activeBands.isNotEmpty()
        val preamp = if (eqOn) preampLinear else 1.0
        val headroom = configuredHeadroomLinear
        val xfeedOn = isEffectiveCrossfeedActive() && chCount == 2

        val loA0 = bs2bA0Lo
        val loB1 = bs2bB1Lo
        val hiA0 = bs2bA0Hi
        val hiA1 = bs2bA1Hi
        val hiB1 = bs2bB1Hi
        val useDither = decision.applyDither && outEncoding == C.ENCODING_PCM_16BIT

        if (replayGainRampPending) {
            replayGainRampPending = false
            val target = replayGainTargetLinear
            val rampFrames = ((currentSampleRateHz * replayGainRampMs) / 1000.0).roundToInt().coerceAtLeast(1)
            val delta = target - currentReplayGainLinear
            if (abs(delta) < 1e-7) {
                currentReplayGainLinear = target
                rampStepLinear = 0.0
                rampRemainingFrames = 0
            } else {
                rampStepLinear = delta / rampFrames.toDouble()
                rampRemainingFrames = rampFrames
            }
        }

        val totalSamples = frameCount * chCount

        // Fast Path A: Gain-only FLOAT -> FLOAT (bulk FloatBuffer read/write, exact IEEE-754 order)
        if (inEncoding == C.ENCODING_PCM_FLOAT && outEncoding == C.ENCODING_PCM_FLOAT && !eqOn && !xfeedOn) {
            val fBuf = ensureFloatScratch(totalSamples)
            inputBuffer.asFloatBuffer().get(fBuf, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + frameCount * inFrameSize)

            var idx = 0
            for (frame in 0 until frameCount) {
                val rgGain = nextReplayGainForFrame()
                for (ch in 0 until chCount) {
                    var sample = fBuf[idx].toDouble()
                    if (rgGain != 1.0) sample *= rgGain
                    if (headroom != 1.0) sample *= headroom
                    fBuf[idx++] = softLimit(sample).toFloat()
                }
            }
            outputBuffer.asFloatBuffer().put(fBuf, 0, totalSamples)
            outputBuffer.position(frameCount * outFrameSize)
            outputBuffer.flip()
            return
        }

        // Fast Path B: Stereo FLOAT -> FLOAT with flat EQ and optional BS2B (exact IEEE-754 order)
        if (inEncoding == C.ENCODING_PCM_FLOAT && outEncoding == C.ENCODING_PCM_FLOAT && chCount == 2) {
            val fBuf = ensureFloatScratch(totalSamples)
            inputBuffer.asFloatBuffer().get(fBuf, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + frameCount * inFrameSize)

            val b0Arr = bank.b0
            val b1Arr = bank.b1
            val b2Arr = bank.b2
            val a1Arr = bank.a1
            val a2Arr = bank.a2
            val z1 = stateZ1
            val z2 = stateZ2
            val activeCount = activeBands.size

            var idx = 0
            for (frame in 0 until frameCount) {
                val rgGain = nextReplayGainForFrame()
                var sL = fBuf[idx].toDouble()
                var sR = fBuf[idx + 1].toDouble()

                if (rgGain != 1.0) {
                    sL *= rgGain
                    sR *= rgGain
                }
                if (headroom != 1.0) {
                    sL *= headroom
                    sR *= headroom
                }
                if (eqOn) {
                    sL *= preamp
                    for (k in 0 until activeCount) {
                        val b = activeBands[k]
                        val y = b0Arr[b] * sL + z1[b]
                        z1[b] = b1Arr[b] * sL - a1Arr[b] * y + z2[b]
                        z2[b] = b2Arr[b] * sL - a2Arr[b] * y
                        sL = y
                    }
                    sR *= preamp
                    for (k in 0 until activeCount) {
                        val b = activeBands[k]
                        val stIdx = BAND_COUNT + b
                        val y = b0Arr[b] * sR + z1[stIdx]
                        z1[stIdx] = b1Arr[b] * sR - a1Arr[b] * y + z2[stIdx]
                        z2[stIdx] = b2Arr[b] * sR - a2Arr[b] * y
                        sR = y
                    }
                }
                if (xfeedOn) {
                    val hiOutL = hiA0 * sL + xfeedHiZ1L
                    xfeedHiZ1L = hiA1 * sL - hiB1 * hiOutL
                    val hiOutR = hiA0 * sR + xfeedHiZ1R
                    xfeedHiZ1R = hiA1 * sR - hiB1 * hiOutR

                    xfeedLoL = loA0 * sL - loB1 * xfeedLoL
                    xfeedLoR = loA0 * sR - loB1 * xfeedLoR

                    sL = (hiOutL + xfeedLoR) * 0.90
                    sR = (hiOutR + xfeedLoL) * 0.90
                }
                fBuf[idx] = softLimit(sL).toFloat()
                fBuf[idx + 1] = softLimit(sR).toFloat()
                idx += 2
            }
            outputBuffer.asFloatBuffer().put(fBuf, 0, totalSamples)
            outputBuffer.position(frameCount * outFrameSize)
            outputBuffer.flip()
            return
        }

        // General Path: bulk-read input encoding outside loop -> 64-bit DSP -> bulk-write output encoding
        val samples = ensureDoubleScratch(totalSamples)
        readInputBlockToDouble(inputBuffer, inEncoding, totalSamples, frameCount * inFrameSize, samples)

        val b0Arr = bank.b0
        val b1Arr = bank.b1
        val b2Arr = bank.b2
        val a1Arr = bank.a1
        val a2Arr = bank.a2
        val z1 = stateZ1
        val z2 = stateZ2
        val activeCount = activeBands.size

        var baseIdx = 0
        for (frame in 0 until frameCount) {
            val rgGain = nextReplayGainForFrame()
            for (ch in 0 until chCount) {
                var sample = samples[baseIdx + ch]
                if (rgGain != 1.0) sample *= rgGain
                if (headroom != 1.0) sample *= headroom
                if (eqOn) {
                    sample *= preamp
                    val chOffset = ch * BAND_COUNT
                    for (k in 0 until activeCount) {
                        val b = activeBands[k]
                        val stIdx = chOffset + b
                        val y = b0Arr[b] * sample + z1[stIdx]
                        z1[stIdx] = b1Arr[b] * sample - a1Arr[b] * y + z2[stIdx]
                        z2[stIdx] = b2Arr[b] * sample - a2Arr[b] * y
                        sample = y
                    }
                }
                samples[baseIdx + ch] = sample
            }

            if (xfeedOn) {
                val inL = samples[baseIdx]
                val inR = samples[baseIdx + 1]
                val hiOutL = hiA0 * inL + xfeedHiZ1L
                xfeedHiZ1L = hiA1 * inL - hiB1 * hiOutL
                val hiOutR = hiA0 * inR + xfeedHiZ1R
                xfeedHiZ1R = hiA1 * inR - hiB1 * hiOutR

                xfeedLoL = loA0 * inL - loB1 * xfeedLoL
                xfeedLoR = loA0 * inR - loB1 * xfeedLoR

                samples[baseIdx] = (hiOutL + xfeedLoR) * 0.90
                samples[baseIdx + 1] = (hiOutR + xfeedLoL) * 0.90
            }

            for (ch in 0 until chCount) {
                samples[baseIdx + ch] = softLimit(samples[baseIdx + ch])
            }
            baseIdx += chCount
        }

        writeDoubleBlockToOutput(outputBuffer, outEncoding, samples, totalSamples, frameCount * outFrameSize, useDither)
        outputBuffer.flip()
    }

    private fun nextReplayGainForFrame(): Double {
        return if (rampRemainingFrames > 0) {
            currentReplayGainLinear += rampStepLinear
            rampRemainingFrames--
            if (rampRemainingFrames == 0) {
                currentReplayGainLinear = replayGainTargetLinear
                rampStepLinear = 0.0
            }
            currentReplayGainLinear
        } else {
            currentReplayGainLinear
        }
    }

    private fun readInputBlockToDouble(
        inputBuffer: ByteBuffer,
        inEncoding: Int,
        totalSamples: Int,
        consumedBytes: Int,
        dst: DoubleArray,
    ) {
        when (inEncoding) {
            C.ENCODING_PCM_FLOAT -> {
                val fBuf = ensureFloatScratch(totalSamples)
                inputBuffer.asFloatBuffer().get(fBuf, 0, totalSamples)
                inputBuffer.position(inputBuffer.position() + consumedBytes)
                for (i in 0 until totalSamples) dst[i] = fBuf[i].toDouble()
            }
            C.ENCODING_PCM_32BIT -> {
                val iBuf = ensureIntScratch(totalSamples)
                inputBuffer.asIntBuffer().get(iBuf, 0, totalSamples)
                inputBuffer.position(inputBuffer.position() + consumedBytes)
                for (i in 0 until totalSamples) dst[i] = iBuf[i].toDouble() / INT32_SCALE
            }
            C.ENCODING_PCM_24BIT -> {
                for (i in 0 until totalSamples) dst[i] = readInt24(inputBuffer).toDouble() / INT24_SCALE
            }
            C.ENCODING_PCM_16BIT -> {
                val sBuf = ensureShortScratch(totalSamples)
                inputBuffer.asShortBuffer().get(sBuf, 0, totalSamples)
                inputBuffer.position(inputBuffer.position() + consumedBytes)
                for (i in 0 until totalSamples) dst[i] = sBuf[i].toDouble() / INT16_SCALE
            }
            else -> dst.fill(0.0, 0, totalSamples)
        }
    }

    private fun writeDoubleBlockToOutput(
        outputBuffer: ByteBuffer,
        outEncoding: Int,
        src: DoubleArray,
        totalSamples: Int,
        writtenBytes: Int,
        useDither: Boolean,
    ) {
        when (outEncoding) {
            C.ENCODING_PCM_FLOAT -> {
                val fBuf = ensureFloatScratch(totalSamples)
                for (i in 0 until totalSamples) fBuf[i] = src[i].toFloat()
                outputBuffer.asFloatBuffer().put(fBuf, 0, totalSamples)
                outputBuffer.position(writtenBytes)
            }
            C.ENCODING_PCM_32BIT -> {
                val iBuf = ensureIntScratch(totalSamples)
                for (i in 0 until totalSamples) {
                    iBuf[i] = (src[i] * INT32_SCALE).coerceIn(-2147483648.0, 2147483647.0).roundToInt()
                }
                outputBuffer.asIntBuffer().put(iBuf, 0, totalSamples)
                outputBuffer.position(writtenBytes)
            }
            C.ENCODING_PCM_24BIT -> {
                for (i in 0 until totalSamples) {
                    val v = (src[i] * INT24_SCALE).coerceIn(-8388608.0, 8388607.0).roundToInt()
                    writeInt24(outputBuffer, v)
                }
            }
            C.ENCODING_PCM_16BIT -> {
                val sBuf = ensureShortScratch(totalSamples)
                if (useDither) {
                    for (i in 0 until totalSamples) {
                        val ditherLsb = nextTpdfLsb()
                        sBuf[i] = (src[i] * INT16_SCALE + ditherLsb)
                            .coerceIn(-32768.0, 32767.0)
                            .roundToInt()
                            .toShort()
                    }
                } else {
                    for (i in 0 until totalSamples) {
                        sBuf[i] = (src[i] * INT16_SCALE)
                            .coerceIn(-32768.0, 32767.0)
                            .roundToInt()
                            .toShort()
                    }
                }
                outputBuffer.asShortBuffer().put(sBuf, 0, totalSamples)
                outputBuffer.position(writtenBytes)
            }
            else -> Unit
        }
    }

    private fun ensureFloatScratch(size: Int): FloatArray {
        if (floatScratch.size < size) floatScratch = FloatArray(size)
        return floatScratch
    }

    private fun ensureShortScratch(size: Int): ShortArray {
        if (shortScratch.size < size) shortScratch = ShortArray(size)
        return shortScratch
    }

    private fun ensureIntScratch(size: Int): IntArray {
        if (intScratch.size < size) intScratch = IntArray(size)
        return intScratch
    }

    private fun ensureDoubleScratch(size: Int): DoubleArray {
        if (doubleScratch.size < size) doubleScratch = DoubleArray(size)
        return doubleScratch
    }

    private fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_16BIT -> 2
        else -> 0
    }

    private fun nextUniformUnit(): Double {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 7)
        x = x xor (x shl 17)
        rngState = x
        return (x ushr 11) * INV_2_POW_53
    }

    /**
     * Triangular Probability Density Function (TPDF) dither in (-1.0, +1.0) LSB units (mean = 0.0).
     */
    private fun nextTpdfLsb(): Double = nextUniformUnit() - nextUniformUnit()

    private fun ensureChannelStates(chCount: Int) {
        if (stateChannelCount != chCount) {
            stateChannelCount = chCount
            stateZ1 = DoubleArray(chCount * BAND_COUNT)
            stateZ2 = DoubleArray(chCount * BAND_COUNT)
        }
    }

    private fun recalculateCoefficients(sampleRateHz: Int) {
        val sr = sampleRateHz.coerceAtLeast(8000).toDouble()
        val gains = bandGainsDb
        val b0Arr = DoubleArray(BAND_COUNT) { 1.0 }
        val b1Arr = DoubleArray(BAND_COUNT)
        val b2Arr = DoubleArray(BAND_COUNT)
        val a1Arr = DoubleArray(BAND_COUNT)
        val a2Arr = DoubleArray(BAND_COUNT)
        val activeList = IntArray(BAND_COUNT)
        var activeCount = 0
        var mask = 0
        var maxBoostDb = 0f

        for (i in 0 until BAND_COUNT) {
            val gainDb = gains[i]
            if (gainDb > maxBoostDb) maxBoostDb = gainDb
            if (abs(gainDb) <= 0.05f) continue
            val fc = ParametricEqPresets.FREQUENCIES_HZ[i].toDouble()
            if (fc >= sr * 0.45) continue
            mask = mask or (1 shl i)
            activeList[activeCount++] = i
            val c = when (i) {
                0 -> designLowShelf(sr, fc, gainDb.toDouble(), slope = 0.9)
                BAND_COUNT - 1 -> designHighShelf(sr, fc, gainDb.toDouble(), slope = 0.9)
                else -> designPeaking(sr, fc, gainDb.toDouble(), q = 1.41)
            }
            b0Arr[i] = c.b0
            b1Arr[i] = c.b1
            b2Arr[i] = c.b2
            a1Arr[i] = c.a1
            a2Arr[i] = c.a2
        }
        activeEqMask = mask
        flatBank = FlatBiquadBank(
            b0 = b0Arr,
            b1 = b1Arr,
            b2 = b2Arr,
            a1 = a1Arr,
            a2 = a2Arr,
            activeBands = activeList.copyOf(activeCount),
        )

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
        private const val INV_2_POW_53 = 1.0 / (1L shl 53).toDouble()
        const val MIN_REPLAYGAIN_RAMP_MS = 5.0
        const val MAX_REPLAYGAIN_RAMP_MS = 20.0
        const val DEFAULT_REPLAYGAIN_RAMP_MS = 15.0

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
