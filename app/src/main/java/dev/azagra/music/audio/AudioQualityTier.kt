package dev.azagra.music.audio

import dev.azagra.music.tools.SettingsManager

/**
 * Policy used to classify lossless tracks as [AudioQualityTier.HI_RES].
 */
enum class HiResCriterion(val id: Int) {
    /**
     * Strict JAS/consumer Hi-Res rule (default):
     * (sampleRate >= 48 kHz and bitDepth >= 24) or sampleRate >= 88.2 kHz or DSD or bitrate >= 2,304,000 bps.
     */
    STRICT(0),

    /**
     * Catalog Hi-Res rule (e.g. 24-bit / 44.1 kHz studio masters):
     * bitDepth >= 24 at any sample rate, or sampleRate >= 88.2 kHz, or DSD, or bitrate >= 2,304,000 bps.
     */
    CATALOG(1);

    companion object {
        fun fromId(id: Int): HiResCriterion = entries.firstOrNull { it.id == id } ?: STRICT
    }
}

/**
 * Unified track quality tier across local scanning, external URI resolution,
 * remote library providers, player badges, and audio details UI.
 */
enum class AudioQualityTier {
    HI_RES,
    HI_FI,
    HQ,
    NONE;

    val isLosslessTier: Boolean
        get() = this == HI_RES || this == HI_FI

    companion object {
        private val DSD_FORMATS = setOf("DSD", "DSF", "DFF")
        private val DSD_EXTENSIONS = setOf("dsd", "dsf", "dff")
        private const val HI_RES_MIN_BITRATE_BPS = 2_304_000
        private const val HI_FI_MIN_BITRATE_BPS = 320_000
        private const val HQ_MIN_BITRATE_BPS = 256_000

        /**
         * Classifies a track into [HI_RES], [HI_FI], [HQ], or [NONE] using a single unified rule.
         *
         * @param format Format label (e.g. "FLAC", "ALAC", "MP3", "AAC", "DSD").
         * @param sampleRate Sample rate in Hz (e.g. 44_100, 48_000, 96_000).
         * @param bitDepth Bit depth (e.g. 16, 24, 32).
         * @param bitrate Bitrate in bits per second (bps, e.g. 1_605_000, 320_000).
         * @param isLossless Explicit lossless flag when already known; inferred from [format]/[extension] if null.
         * @param extension File extension with or without leading dot (e.g. "flac", "dsf", "mp3").
         * @param criterion Hi-Res classification criterion ([HiResCriterion.STRICT] by default).
         */
        fun classify(
            format: String?,
            sampleRate: Int?,
            bitDepth: Int?,
            bitrate: Int?,
            isLossless: Boolean? = null,
            extension: String? = null,
            criterion: HiResCriterion = HiResCriterion.STRICT,
        ): AudioQualityTier {
            val normalizedFormat = format?.trim()?.uppercase().orEmpty()
            val normalizedExt = extension?.trim()?.lowercase()?.removePrefix(".").orEmpty()

            val isDsd = normalizedFormat in DSD_FORMATS || normalizedExt in DSD_EXTENSIONS
            val inferredLossless = normalizedFormat in AudioCodecInspector.LOSSLESS_FORMATS ||
                normalizedExt in AudioCodecInspector.LOSSLESS_EXTENSIONS ||
                isDsd
            val effectiveLossless = isLossless ?: inferredLossless

            val sr = sampleRate ?: 0
            val bd = bitDepth ?: 0
            val br = bitrate ?: 0

            val canBeHiRes = effectiveLossless || isDsd || (
                isLossless == null && normalizedFormat.isEmpty() && normalizedExt.isEmpty()
            )

            val meetsHiRes = canBeHiRes && when (criterion) {
                HiResCriterion.STRICT ->
                    (sr >= 48_000 && bd >= 24) ||
                        sr >= 88_200 ||
                        isDsd ||
                        br >= HI_RES_MIN_BITRATE_BPS
                HiResCriterion.CATALOG ->
                    bd >= 24 ||
                        sr >= 88_200 ||
                        isDsd ||
                        br >= HI_RES_MIN_BITRATE_BPS
            }

            return when {
                meetsHiRes -> HI_RES
                effectiveLossless || br > HI_FI_MIN_BITRATE_BPS -> HI_FI
                br >= HQ_MIN_BITRATE_BPS -> HQ
                else -> NONE
            }
        }

        /**
         * Convenience overload reading [SettingsManager.hiResCriterion].
         */
        fun classify(
            format: String?,
            sampleRate: Int?,
            bitDepth: Int?,
            bitrate: Int?,
            isLossless: Boolean? = null,
            extension: String? = null,
            settings: SettingsManager,
        ): AudioQualityTier = classify(
            format = format,
            sampleRate = sampleRate,
            bitDepth = bitDepth,
            bitrate = bitrate,
            isLossless = isLossless,
            extension = extension,
            criterion = HiResCriterion.fromId(settings.hiResCriterion),
        )
    }
}
