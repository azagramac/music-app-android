package dev.azagra.music.audio

/**
 * Describes the full real-time playback pipeline from the source audio stream through
 * processing/transcoding to the physical output audio device.
 */
data class OutputConfiguration(
    val source: Source,
    val transcoding: Transcoding,
    val device: Device,
    val verdict: Verdict,
) {
    data class Source(
        val mimeType: String?,
        val encoding: Encoding?,
        val compression: Compression?,
        val sampleRateHz: Int?,
        val channelCount: Int?,
        val peakBitrateBps: Int?,
        val averageBitrateBps: Int?,
        val bitDepth: Int? = null,
    )

    data class Transcoding(
        val outputMode: OutputMode,
        val encoding: Encoding?,
        val sampleRateHz: Int?,
        val channelCount: Int?,
        val bitrateBps: Int?,
        val bitDepth: Int? = null,
    ) {
        enum class OutputMode {
            PCM,
            OFFLOAD,
            PASSTHROUGH,
            DIRECT,
        }
    }

    data class Device(
        val name: String?,
        val type: Type?,
        val sampleRatesHz: Set<Int>,
        val channelCounts: Set<Int>,
        val encodings: Set<Encoding>,
    ) {
        enum class Type {
            BUILTIN,
            HEADPHONES,
            EXTERNAL_SPEAKERS,
            BLUETOOTH,
            HDMI,
            USB,
            REMOTE,
            HEARING_AID,
        }
    }

    data class Verdict(
        val hiRes: Boolean,
        val potentialIssues: Set<Issue>,
    ) {
        enum class Issue {
            DOWNSAMPLING,
            PCM_FLOAT_MODE_DISABLED,
            DOWNMIXING,
            POST_PROCESSING_LOSSY_COMPRESSION,
        }
    }

    enum class Encoding(
        val displayName: String,
        val compression: Compression,
    ) {
        AAC_ELD("Advanced Audio Coding Enhanced Low Delay (AAC ELD)", Compression.LOSSY),
        AAC_ER_BSAC("Advanced Audio Coding Error Resilient BSAC", Compression.LOSSY),
        AAC_LC("Advanced Audio Coding Low Complexity (AAC-LC)", Compression.LOSSY),
        AAC_HE_V1("Advanced Audio Coding High-Efficiency v1 (AAC HE v1)", Compression.LOSSY),
        AAC_HE_V2("Advanced Audio Coding High-Efficiency v2 (AAC HE v2)", Compression.LOSSY),
        AAC_XHE("Advanced Audio Coding Extended High-Efficiency (AAC xHE)", Compression.LOSSY),
        AC3("Dolby Digital (AC-3)", Compression.LOSSY),
        AC4("Dolby Audio Codec 4 (AC-4)", Compression.LOSSY),
        ALAC("Apple Lossless (ALAC)", Compression.LOSSLESS),
        DOLBY_MAT("Dolby Metadata-enhanced Audio Transmission", Compression.LOSSY),
        DOLBY_TRUEHD("Dolby TrueHD", Compression.LOSSLESS),
        DRA("Dynamic Resolution Adaptation", Compression.LOSSY),
        DSD("Direct Stream Digital (DSD)", Compression.UNCOMPRESSED),
        DTS("DTS", Compression.LOSSY),
        DTS_HD("DTS HD", Compression.LOSSY),
        DTS_HD_MA("DTS HD Master Audio", Compression.LOSSLESS),
        DTS_UHD_P1("DTS:X Profile-1", Compression.LOSSY),
        DTS_UHD_P2("DTS:X Profile-2", Compression.LOSSY),
        E_AC3("Dolby Digital Plus (E-AC-3)", Compression.LOSSY),
        E_AC3_JOC("Dolby Digital Plus with Dolby Atmos (E-AC-3-JOC)", Compression.LOSSY),
        FLAC("Free Lossless Audio Codec (FLAC)", Compression.LOSSLESS),
        IEC61937("S/PDIF (IEC 61937)", Compression.LOSSLESS),
        MP3("MP3", Compression.LOSSY),
        MPEGH_BL_L3("MPEG-H 3D Audio Baseline Profile (level 3)", Compression.LOSSY),
        MPEGH_BL_L4("MPEG-H 3D Audio Baseline Profile (level 4)", Compression.LOSSY),
        MPEGH_LC_L3("MPEG-H 3D Audio Low Complexity Profile (level 3)", Compression.LOSSY),
        MPEGH_LC_L4("MPEG-H 3D Audio Low Complexity Profile (level 4)", Compression.LOSSY),
        OPUS("Opus", Compression.LOSSY),
        VORBIS("Vorbis", Compression.LOSSY),
        PCM_8_BIT("PCM 8-bit", Compression.UNCOMPRESSED),
        PCM_16_BIT("PCM 16-bit", Compression.UNCOMPRESSED),
        PCM_24_BIT("PCM 24-bit", Compression.UNCOMPRESSED),
        PCM_24_BIT_PACKED("PCM 24-bit packed", Compression.UNCOMPRESSED),
        PCM_32_BIT("PCM 32-bit", Compression.UNCOMPRESSED),
        PCM_FLOAT("PCM 32-bit Float", Compression.UNCOMPRESSED),
    }

    enum class Compression {
        LOSSY,
        LOSSLESS,
        UNCOMPRESSED,
    }
}
