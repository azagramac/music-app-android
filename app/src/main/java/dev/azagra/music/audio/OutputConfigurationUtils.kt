package dev.azagra.music.audio

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import dev.azagra.music.audio.OutputConfiguration.Compression
import dev.azagra.music.audio.OutputConfiguration.Device
import dev.azagra.music.audio.OutputConfiguration.Encoding
import dev.azagra.music.audio.OutputConfiguration.Source
import dev.azagra.music.audio.OutputConfiguration.Transcoding
import dev.azagra.music.audio.OutputConfiguration.Transcoding.OutputMode
import dev.azagra.music.audio.OutputConfiguration.Verdict
import java.util.Locale

/**
 * Classifies Media3 playback pipeline formats, transcoding configuration, and Android audio
 * routing into a structured [OutputConfiguration] verdict.
 */
@OptIn(UnstableApi::class)
object OutputConfigurationUtils {
    private const val LOG_TAG = "OutputConfigUtils"

    private val mimeTypeToCompression = mapOf(
        MimeTypes.AUDIO_MP4 to null,
        MimeTypes.AUDIO_AAC to Compression.LOSSY,
        MimeTypes.AUDIO_MATROSKA to null,
        MimeTypes.AUDIO_WEBM to null,
        MimeTypes.AUDIO_MPEG to Compression.LOSSY,
        MimeTypes.AUDIO_MPEG_L1 to Compression.LOSSY,
        MimeTypes.AUDIO_MPEG_L2 to Compression.LOSSY,
        MimeTypes.AUDIO_MPEGH_MHA1 to Compression.LOSSY,
        MimeTypes.AUDIO_MPEGH_MHM1 to Compression.LOSSY,
        MimeTypes.AUDIO_RAW to Compression.UNCOMPRESSED,
        MimeTypes.AUDIO_ALAW to Compression.LOSSY,
        MimeTypes.AUDIO_MLAW to Compression.LOSSY,
        MimeTypes.AUDIO_AC3 to Compression.LOSSY,
        MimeTypes.AUDIO_E_AC3 to Compression.LOSSY,
        MimeTypes.AUDIO_E_AC3_JOC to Compression.LOSSY,
        MimeTypes.AUDIO_AC4 to Compression.LOSSY,
        MimeTypes.AUDIO_TRUEHD to Compression.LOSSLESS,
        MimeTypes.AUDIO_DTS to Compression.LOSSY,
        MimeTypes.AUDIO_DTS_HD to Compression.LOSSY,
        MimeTypes.AUDIO_DTS_EXPRESS to Compression.LOSSY,
        MimeTypes.AUDIO_DTS_UHD_P2 to Compression.LOSSY,
        MimeTypes.AUDIO_VORBIS to Compression.LOSSY,
        MimeTypes.AUDIO_OPUS to Compression.LOSSY,
        MimeTypes.AUDIO_AMR to Compression.LOSSY,
        MimeTypes.AUDIO_AMR_NB to Compression.LOSSY,
        MimeTypes.AUDIO_AMR_WB to Compression.LOSSY,
        MimeTypes.AUDIO_FLAC to Compression.LOSSLESS,
        MimeTypes.AUDIO_ALAC to Compression.LOSSLESS,
        MimeTypes.AUDIO_MSGSM to Compression.LOSSY,
        MimeTypes.AUDIO_OGG to null,
        MimeTypes.AUDIO_WAV to null,
        MimeTypes.AUDIO_MIDI to null,
        MimeTypes.AUDIO_IAMF to null,
    )

    private val pcmEncodingBitDepths = mapOf(
        Encoding.PCM_8_BIT to 8,
        Encoding.PCM_16_BIT to 16,
        Encoding.PCM_24_BIT to 24,
        Encoding.PCM_24_BIT_PACKED to 24,
        Encoding.PCM_32_BIT to 32,
        Encoding.PCM_FLOAT to 32,
    )

    fun pcmEncodingBitDepth(media3Encoding: @C.Encoding Int): Int? =
        encodingFromMedia3Encoding(media3Encoding)?.let { pcmEncodingBitDepths[it] }

    fun hasReliableSampleRates(device: Device): Boolean =
        device.type != Device.Type.BLUETOOTH && device.type != Device.Type.REMOTE

    fun reliableDeviceMaxSampleRateHz(device: Device): Int? =
        if (hasReliableSampleRates(device)) device.sampleRatesHz.filter { it > 0 }.maxOrNull() else null

    fun effectiveOutputSampleRateHz(transcoding: Transcoding, device: Device): Int? {
        val transcodingRate = transcoding.sampleRateHz?.takeIf { it > 0 }
        val deviceMaxRate = reliableDeviceMaxSampleRateHz(device)
        return listOfNotNull(transcodingRate, deviceMaxRate).minOrNull()
    }

    fun effectiveOutputSampleRateHz(config: OutputConfiguration): Int? =
        effectiveOutputSampleRateHz(config.transcoding, config.device)

    fun formatSampleRateKHz(hz: Int, locale: Locale = Locale.getDefault()): String =
        if (hz % 1000 == 0) {
            "${hz / 1000} kHz"
        } else {
            String.format(locale, "%.1f kHz", hz / 1000.0)
        }

    @JvmName("classifyNullable")
    fun classifyNullable(
        source: Source?,
        transcoding: Transcoding?,
        device: Device?,
        pcmFloatModeEnabled: Boolean = false,
        intentional16BitQuantization: Boolean = false,
    ): OutputConfiguration? {
        return classify(
            source = source ?: return null,
            transcoding = transcoding ?: return null,
            device = device ?: return null,
            pcmFloatModeEnabled = pcmFloatModeEnabled,
            intentional16BitQuantization = intentional16BitQuantization,
        )
    }

    fun classify(
        source: Source,
        transcoding: Transcoding,
        device: Device,
        pcmFloatModeEnabled: Boolean = false,
        intentional16BitQuantization: Boolean = false,
    ): OutputConfiguration {
        val isDownsampling = run {
            val sourceRate = source.sampleRateHz?.takeIf { it > 0 } ?: return@run false
            val effectiveOutRate = effectiveOutputSampleRateHz(transcoding, device) ?: return@run false
            effectiveOutRate < sourceRate
        }

        val isPcmFloatModeDisabled = run {
            if (pcmFloatModeEnabled || intentional16BitQuantization) return@run false
            if (transcoding.outputMode == OutputMode.OFFLOAD || transcoding.outputMode == OutputMode.PASSTHROUGH) {
                return@run false
            }
            val transcodingEncoding = transcoding.encoding ?: return@run false
            if (transcodingEncoding == Encoding.PCM_FLOAT || transcodingEncoding == Encoding.PCM_32_BIT) {
                return@run false
            }
            val sourceBitDepth = source.bitDepth
                ?: source.encoding?.let { pcmEncodingBitDepths[it] }
                ?: return@run false
            val transcodingBitDepth = transcoding.bitDepth
                ?: pcmEncodingBitDepths[transcodingEncoding]
                ?: return@run false
            if (sourceBitDepth <= transcodingBitDepth) return@run false
            // Do not tell the user to enable 32-bit float when the hardware route only reports <= transcodingBitDepth
            val deviceSupportsHigherDepth = device.encodings.isEmpty() || device.encodings.any { enc ->
                enc == Encoding.PCM_FLOAT || (pcmEncodingBitDepths[enc] ?: 0) > transcodingBitDepth
            }
            deviceSupportsHigherDepth
        }

        val isDownmixing = run {
            val channelCounts = listOf(
                source.channelCount,
                transcoding.channelCount,
                device.channelCounts.maxOrNull(),
            )
            var previousChannelCount: Int? = null
            for (ch in channelCounts) {
                if (ch == null || ch <= 0) continue
                val prev = previousChannelCount
                if (prev == null) {
                    previousChannelCount = ch
                } else if (ch < prev) {
                    return@run true
                }
            }
            false
        }

        val hasPostProcessingCompression =
            source.compression != Compression.LOSSY &&
                transcoding.encoding?.compression == Compression.LOSSY

        val potentialIssues = buildSet {
            if (isDownsampling) add(Verdict.Issue.DOWNSAMPLING)
            if (isPcmFloatModeDisabled) add(Verdict.Issue.PCM_FLOAT_MODE_DISABLED)
            if (isDownmixing) add(Verdict.Issue.DOWNMIXING)
            if (hasPostProcessingCompression) add(Verdict.Issue.POST_PROCESSING_LOSSY_COMPRESSION)
        }

        val isHiRes = run {
            if (!hasReliableSampleRates(device)) return@run false
            if (potentialIssues.isNotEmpty()) return@run false
            val sampleRate = source.sampleRateHz ?: return@run false
            val compression = source.compression ?: source.encoding?.compression ?: return@run false
            if (compression == Compression.LOSSY) return@run false

            val sourceBitDepth = source.bitDepth ?: source.encoding?.let { pcmEncodingBitDepths[it] }
            if (sourceBitDepth != null && sourceBitDepth < 24 && source.encoding != Encoding.DSD) {
                return@run false
            }

            val minHiResSampleRateHz = when (source.encoding) {
                Encoding.DSD -> 2_822_400
                else -> if ((sourceBitDepth ?: 0) >= 24) 48_000 else 88_200
            }
            sampleRate >= minHiResSampleRateHz
        }

        return OutputConfiguration(
            source = source,
            transcoding = transcoding,
            device = device,
            verdict = Verdict(
                hiRes = isHiRes,
                potentialIssues = potentialIssues,
            ),
        )
    }

    fun Format.toModel(fallbackBitDepth: Int? = null): Source {
        val streamMimeType = getStreamMimeType()
        val encoding = guessEncoding()
        val bitDepth = encoding?.let { pcmEncodingBitDepths[it] } ?: fallbackBitDepth?.takeIf { it > 0 }

        return Source(
            sampleRateHz = sampleRate.takeIf { it != Format.NO_VALUE && it > 0 },
            channelCount = channelCount.takeIf { it != Format.NO_VALUE && it > 0 },
            mimeType = streamMimeType,
            encoding = encoding,
            compression = mimeTypeToCompression[streamMimeType] ?: encoding?.compression,
            peakBitrateBps = peakBitrate.takeIf { it != Format.NO_VALUE && it > 0 },
            averageBitrateBps = averageBitrate.takeIf { it != Format.NO_VALUE && it > 0 },
            bitDepth = bitDepth,
        )
    }

    fun buildOutputTranscoding(
        audioTrackConfig: AudioSink.AudioTrackConfig?,
        format: Format?,
        directOutputActive: Boolean = false,
    ): Transcoding? {
        audioTrackConfig ?: return null
        val encoding = encodingFromMedia3Encoding(audioTrackConfig.encoding)
        return Transcoding(
            outputMode = outputModeFromAudioTrackConfig(audioTrackConfig, directOutputActive),
            encoding = encoding,
            sampleRateHz = audioTrackConfig.sampleRate.takeIf {
                it != AudioFormat.SAMPLE_RATE_UNSPECIFIED && it > 0
            } ?: format?.sampleRate?.takeIf { it != Format.NO_VALUE && it > 0 },
            channelCount = format?.channelCount?.takeIf { it != Format.NO_VALUE && it > 0 },
            bitrateBps = format?.bitrate?.takeIf { it != Format.NO_VALUE && it > 0 },
            bitDepth = encoding?.let { pcmEncodingBitDepths[it] },
        )
    }

    fun AudioDeviceInfo.toModel(): Device {
        val deviceType = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> Device.Type.BUILTIN

            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> Device.Type.HEADPHONES

            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL,
            AudioDeviceInfo.TYPE_DOCK,
            AudioDeviceInfo.TYPE_AUX_LINE,
            AudioDeviceInfo.TYPE_BUS,
            AudioDeviceInfo.TYPE_DOCK_ANALOG -> Device.Type.EXTERNAL_SPEAKERS

            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> Device.Type.BLUETOOTH

            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_HDMI_ARC -> Device.Type.HDMI

            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            AudioDeviceInfo.TYPE_USB_HEADSET -> Device.Type.USB

            AudioDeviceInfo.TYPE_IP,
            AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> Device.Type.REMOTE

            AudioDeviceInfo.TYPE_HEARING_AID -> Device.Type.HEARING_AID

            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST -> Device.Type.BLUETOOTH

            AudioDeviceInfo.TYPE_HDMI_EARC -> Device.Type.HDMI

            else -> null
        }
        return Device(
            name = productName?.toString()?.takeIf { it.isNotBlank() },
            type = deviceType,
            sampleRatesHz = sampleRates.filter { it > 0 }.toSet(),
            channelCounts = channelCounts.filter { it > 0 }.toSet(),
            encodings = encodings.toList().mapNotNull { encodingFromAudioFormatEncoding(it) }.toSet(),
        )
    }

    private fun Format.guessEncoding(): Encoding? {
        encodingFromMedia3Encoding(pcmEncoding)?.let { return it }
        when (sampleMimeType ?: containerMimeType) {
            MimeTypes.AUDIO_FLAC -> return Encoding.FLAC
            MimeTypes.AUDIO_ALAC -> return Encoding.ALAC
            MimeTypes.AUDIO_VORBIS -> return Encoding.VORBIS
            MimeTypes.AUDIO_OPUS -> return Encoding.OPUS
            MimeTypes.AUDIO_MPEG -> return Encoding.MP3
        }
        listOfNotNull(
            MimeTypes.getAudioMediaMimeType(codecs),
            sampleMimeType,
            containerMimeType,
        ).forEach { mimeType ->
            val encoding = MimeTypes.getEncoding(mimeType, codecs)
            encodingFromMedia3Encoding(encoding)?.let { return it }
        }
        return null
    }

    private fun Format.getStreamMimeType() =
        MimeTypes.getAudioMediaMimeType(codecs) ?: sampleMimeType ?: containerMimeType

    private fun encodingFromMedia3Encoding(media3Encoding: @C.Encoding Int): Encoding? =
        when (media3Encoding) {
            Format.NO_VALUE, C.ENCODING_INVALID -> null
            C.ENCODING_PCM_8BIT -> Encoding.PCM_8_BIT
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> Encoding.PCM_16_BIT
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> Encoding.PCM_24_BIT
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> Encoding.PCM_32_BIT
            C.ENCODING_PCM_FLOAT -> Encoding.PCM_FLOAT
            C.ENCODING_MP3 -> Encoding.MP3
            C.ENCODING_AAC_LC -> Encoding.AAC_LC
            C.ENCODING_AAC_HE_V1 -> Encoding.AAC_HE_V1
            C.ENCODING_AAC_HE_V2 -> Encoding.AAC_HE_V2
            C.ENCODING_AAC_XHE -> Encoding.AAC_XHE
            C.ENCODING_AAC_ELD -> Encoding.AAC_ELD
            C.ENCODING_AAC_ER_BSAC -> Encoding.AAC_ER_BSAC
            C.ENCODING_AC3 -> Encoding.AC3
            C.ENCODING_E_AC3 -> Encoding.E_AC3
            C.ENCODING_E_AC3_JOC -> Encoding.E_AC3_JOC
            C.ENCODING_AC4 -> Encoding.AC4
            C.ENCODING_DTS -> Encoding.DTS
            C.ENCODING_DTS_HD -> Encoding.DTS_HD
            C.ENCODING_DOLBY_TRUEHD -> Encoding.DOLBY_TRUEHD
            C.ENCODING_OPUS -> Encoding.OPUS
            C.ENCODING_DTS_UHD_P2 -> Encoding.DTS_UHD_P2
            else -> null
        }

    private fun encodingFromAudioFormatEncoding(audioFormatEncoding: Int): Encoding? =
        when (audioFormatEncoding) {
            AudioFormat.ENCODING_INVALID,
            AudioFormat.ENCODING_DEFAULT -> null
            AudioFormat.ENCODING_PCM_16BIT -> Encoding.PCM_16_BIT
            AudioFormat.ENCODING_PCM_8BIT -> Encoding.PCM_8_BIT
            AudioFormat.ENCODING_PCM_FLOAT -> Encoding.PCM_FLOAT
            AudioFormat.ENCODING_AC3 -> Encoding.AC3
            AudioFormat.ENCODING_E_AC3 -> Encoding.E_AC3
            AudioFormat.ENCODING_DTS -> Encoding.DTS
            AudioFormat.ENCODING_DTS_HD -> Encoding.DTS_HD
            AudioFormat.ENCODING_IEC61937 -> Encoding.IEC61937
            AudioFormat.ENCODING_DOLBY_TRUEHD -> Encoding.DOLBY_TRUEHD
            AudioFormat.ENCODING_AAC_LC -> Encoding.AAC_LC
            AudioFormat.ENCODING_AAC_HE_V1 -> Encoding.AAC_HE_V1
            AudioFormat.ENCODING_AAC_HE_V2 -> Encoding.AAC_HE_V2
            AudioFormat.ENCODING_AAC_ELD -> Encoding.AAC_ELD
            AudioFormat.ENCODING_AAC_XHE -> Encoding.AAC_XHE
            AudioFormat.ENCODING_AC4 -> Encoding.AC4
            AudioFormat.ENCODING_E_AC3_JOC -> Encoding.E_AC3_JOC
            AudioFormat.ENCODING_DOLBY_MAT -> Encoding.DOLBY_MAT
            AudioFormat.ENCODING_MP3 -> Encoding.MP3
            AudioFormat.ENCODING_OPUS -> Encoding.OPUS
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> Encoding.PCM_24_BIT_PACKED
            AudioFormat.ENCODING_PCM_32BIT -> Encoding.PCM_32_BIT
            AudioFormat.ENCODING_MPEGH_BL_L3 -> Encoding.MPEGH_BL_L3
            AudioFormat.ENCODING_MPEGH_BL_L4 -> Encoding.MPEGH_BL_L4
            AudioFormat.ENCODING_MPEGH_LC_L3 -> Encoding.MPEGH_LC_L3
            AudioFormat.ENCODING_MPEGH_LC_L4 -> Encoding.MPEGH_LC_L4
            AudioFormat.ENCODING_DRA -> Encoding.DRA
            AudioFormat.ENCODING_DTS_HD_MA -> Encoding.DTS_HD_MA
            AudioFormat.ENCODING_DTS_UHD_P1 -> Encoding.DTS_UHD_P1
            else -> when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && audioFormatEncoding == AudioFormat.ENCODING_DTS_UHD_P2 -> Encoding.DTS_UHD_P2
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && audioFormatEncoding == AudioFormat.ENCODING_DSD -> Encoding.DSD
                else -> {
                    Log.d(LOG_TAG, "Unknown AudioFormat encoding: $audioFormatEncoding")
                    null
                }
            }
        }

    private fun outputModeFromAudioTrackConfig(
        audioTrackConfig: AudioSink.AudioTrackConfig,
        directOutputActive: Boolean,
    ) = when {
        directOutputActive -> OutputMode.DIRECT
        audioTrackConfig.offload -> OutputMode.OFFLOAD
        else -> when (audioTrackConfig.encoding) {
            C.ENCODING_PCM_8BIT,
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_FLOAT -> OutputMode.PCM
            else -> OutputMode.PASSTHROUGH
        }
    }
}
