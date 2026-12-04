package dev.azagra.music.audio

/**
 * High-level output route categories relevant to bit-depth and dither policy.
 */
enum class OutputRoute {
    /** Direct / exclusive hardware output (e.g. USB DAC in bit-perfect mode). */
    DIRECT_USB,

    /** Bluetooth A2DP / LE Audio output. */
    BLUETOOTH,

    /** Android Auto or Car Mode head unit (typically 48 kHz / 16-bit). */
    CAR_ANDROID_AUTO,

    /** Built-in speaker, wired 3.5 mm / USB-C analog headset, or generic mixer output. */
    SPEAKER_OR_WIRED,
}

/**
 * Output depth and dither mode chosen by [OutputDepthPolicy].
 */
enum class OutputDepthMode {
    /** Bypass processor completely (`AudioFormat.NOT_SET`) to preserve bit-perfect samples. */
    BYPASS_BIT_PERFECT,

    /** Keep float / native high-depth output without applying TPDF dither. */
    FLOAT_NO_DITHER,

    /** Quantize to 16-bit PCM at the end of the 64-bit chain with TPDF dither and safe clipping. */
    PCM_16_TPDF,
}

/**
 * Pure decision produced by [OutputDepthPolicy.decide].
 */
data class OutputDepthDecision(
    val mode: OutputDepthMode,
    val applyDither: Boolean,
    val headroomDb: Double,
) {
    val requiresProcessing: Boolean
        get() = mode != OutputDepthMode.BYPASS_BIT_PERFECT
}

/**
 * Pure, framework-free policy deciding output bit depth, TPDF dithering, and lossy headroom
 * from source characteristics, active output route, and DSP state.
 */
object OutputDepthPolicy {
    const val DEFAULT_LOSSY_HEADROOM_DB = -1.5
    const val MIN_LOSSY_HEADROOM_DB = -6.0
    const val MAX_LOSSY_HEADROOM_DB = 0.0

    private val KNOWN_16BIT_BT_CODECS = setOf("SBC", "AAC", "APTX")

    /**
     * Evaluates the output depth, dither, and headroom policy.
     *
     * Rules:
     * 1. DSP off + direct/USB output -> [OutputDepthMode.BYPASS_BIT_PERFECT] (bit-perfect untouched).
     * 2. 16-bit output target (Android Auto, or Bluetooth with known 16-bit codec) when source is
     *    > 16-bit / float, or DSP / lossy headroom is active -> [OutputDepthMode.PCM_16_TPDF]
     *    (when [ditherEnabled] is true).
     * 3. Lossy source without peak metadata -> apply [lossyHeadroomDb] (default -1.5 dB) unless
     *    rule 1 bypassed processing for bit-perfect direct output.
     */
    fun decide(
        sourceBitDepth: Int?,
        sourceIsFloat: Boolean = false,
        route: OutputRoute,
        bluetoothBitsPerSample: Int? = null,
        bluetoothCodecName: String? = null,
        dspActive: Boolean,
        isLossySource: Boolean,
        hasPeakInfo: Boolean = false,
        lossyHeadroomDb: Double = DEFAULT_LOSSY_HEADROOM_DB,
        ditherEnabled: Boolean = true,
    ): OutputDepthDecision {
        // Rule 1: Never touch bit-perfect / direct output when DSP is off.
        if (!dspActive && route == OutputRoute.DIRECT_USB) {
            return OutputDepthDecision(
                mode = OutputDepthMode.BYPASS_BIT_PERFECT,
                applyDither = false,
                headroomDb = 0.0,
            )
        }

        val clampedHeadroom = if (isLossySource && !hasPeakInfo) {
            lossyHeadroomDb.coerceIn(MIN_LOSSY_HEADROOM_DB, MAX_LOSSY_HEADROOM_DB)
        } else {
            0.0
        }
        val needsHeadroom = clampedHeadroom < -0.001

        val is16BitTarget = is16BitOutputRoute(
            route = route,
            bluetoothBitsPerSample = bluetoothBitsPerSample,
            bluetoothCodecName = bluetoothCodecName,
        )
        val isHighDepthSource = sourceIsFloat || (sourceBitDepth != null && sourceBitDepth > 16)

        if (is16BitTarget) {
            if (isHighDepthSource || dspActive || needsHeadroom) {
                return if (ditherEnabled) {
                    OutputDepthDecision(
                        mode = OutputDepthMode.PCM_16_TPDF,
                        applyDither = true,
                        headroomDb = clampedHeadroom,
                    )
                } else {
                    OutputDepthDecision(
                        mode = OutputDepthMode.FLOAT_NO_DITHER,
                        applyDither = false,
                        headroomDb = clampedHeadroom,
                    )
                }
            }
            // Already 16-bit lossless with DSP off and no headroom needed: leave untouched.
            return OutputDepthDecision(
                mode = OutputDepthMode.BYPASS_BIT_PERFECT,
                applyDither = false,
                headroomDb = 0.0,
            )
        }

        // High-depth or non-16-bit output (LDAC 24-bit, USB with DSP, speaker/wired).
        if (!dspActive && !needsHeadroom) {
            return OutputDepthDecision(
                mode = OutputDepthMode.BYPASS_BIT_PERFECT,
                applyDither = false,
                headroomDb = 0.0,
            )
        }

        // Preserve TPDF dither when the pipeline itself is already 16-bit PCM (not float).
        if (!sourceIsFloat && sourceBitDepth == 16 && ditherEnabled) {
            return OutputDepthDecision(
                mode = OutputDepthMode.PCM_16_TPDF,
                applyDither = true,
                headroomDb = clampedHeadroom,
            )
        }

        return OutputDepthDecision(
            mode = OutputDepthMode.FLOAT_NO_DITHER,
            applyDither = false,
            headroomDb = clampedHeadroom,
        )
    }

    /**
     * Returns true when the active output route is known to quantize to 16-bit PCM.
     */
    fun is16BitOutputRoute(
        route: OutputRoute,
        bluetoothBitsPerSample: Int? = null,
        bluetoothCodecName: String? = null,
    ): Boolean = when (route) {
        OutputRoute.CAR_ANDROID_AUTO -> true
        OutputRoute.BLUETOOTH -> {
            when {
                bluetoothBitsPerSample != null -> bluetoothBitsPerSample <= 16
                !bluetoothCodecName.isNullOrBlank() ->
                    bluetoothCodecName.trim().uppercase() in KNOWN_16BIT_BT_CODECS
                else -> false
            }
        }
        OutputRoute.DIRECT_USB,
        OutputRoute.SPEAKER_OR_WIRED -> false
    }

    /**
     * Infers whether a track format/extension is lossy (e.g. MP3, AAC, OGG, OPUS, WMA).
     */
    fun isLossyFormat(format: String?, extension: String? = null): Boolean {
        val normFormat = format?.trim()?.uppercase().orEmpty()
        val normExt = extension?.trim()?.lowercase()?.removePrefix(".").orEmpty()
        if (normFormat in AudioCodecInspector.LOSSLESS_FORMATS || normExt in AudioCodecInspector.LOSSLESS_EXTENSIONS) {
            return false
        }
        return normFormat in LOSSY_FORMATS || normExt in LOSSY_EXTENSIONS
    }

    private val LOSSY_FORMATS = setOf("MP3", "AAC", "OGG", "VORBIS", "OPUS", "WMA", "M4A")
    private val LOSSY_EXTENSIONS = setOf("mp3", "aac", "ogg", "opus", "wma")
}
