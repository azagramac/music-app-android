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
     * 2. DSP off + no explicit lossy headroom requested -> [OutputDepthMode.BYPASS_BIT_PERFECT] on
     *    ALL routes (Bluetooth, Android Auto, Speaker, Wired) so AudioFlinger receives pure untouched
     *    32-bit float / native PCM with 0% CPU overhead and no premature 16-bit truncation or dither
     *    noise prior to sample-rate conversion and Bluetooth A2DP psychoacoustic encoding.
     * 3. When DSP or explicit lossy headroom is active:
     *    - Only quantize to [OutputDepthMode.PCM_16_TPDF] when the processor pipeline itself is
     *      constrained to 16-bit integer PCM (`!sourceIsFloat && sourceBitDepth == 16`).
     *    - Otherwise preserve full float / high-depth precision ([OutputDepthMode.FLOAT_NO_DITHER]).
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

        // Rule 2: Bypass completely when DSP is off and no lossy headroom attenuation is requested.
        // Never downgrade 32-bit float / 24-bit / 32-bit streams to 16-bit integer before AudioFlinger.
        if (!dspActive && !needsHeadroom) {
            return OutputDepthDecision(
                mode = OutputDepthMode.BYPASS_BIT_PERFECT,
                applyDither = false,
                headroomDb = 0.0,
            )
        }

        // Rule 3: Apply 16-bit TPDF dither ONLY when the active processor pipeline is 16-bit integer PCM.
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
