package dev.azagra.music.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class OutputConfigurationUtilsTest {
    private val dacDevice = OutputConfiguration.Device(
        name = "USB Hi-Res DAC",
        type = OutputConfiguration.Device.Type.USB,
        sampleRatesHz = setOf(44100, 48000, 96000, 192000),
        channelCounts = setOf(2),
        encodings = setOf(OutputConfiguration.Encoding.PCM_FLOAT, OutputConfiguration.Encoding.PCM_24_BIT),
    )

    @Test
    fun classifyHiResDirectOutputHasNoIssuesAndSetsHiRes() {
        val source = OutputConfiguration.Source(
            mimeType = "audio/flac",
            encoding = OutputConfiguration.Encoding.FLAC,
            compression = OutputConfiguration.Compression.LOSSLESS,
            sampleRateHz = 96000,
            channelCount = 2,
            peakBitrateBps = null,
            averageBitrateBps = 2_800_000,
            bitDepth = 24,
        )
        val transcoding = OutputConfiguration.Transcoding(
            outputMode = OutputConfiguration.Transcoding.OutputMode.DIRECT,
            encoding = OutputConfiguration.Encoding.PCM_FLOAT,
            sampleRateHz = 96000,
            channelCount = 2,
            bitrateBps = null,
            bitDepth = 32,
        )

        val result = OutputConfigurationUtils.classify(source, transcoding, dacDevice)
        assertTrue(result.verdict.hiRes)
        assertTrue(result.verdict.potentialIssues.isEmpty())
        assertEquals(OutputConfiguration.Transcoding.OutputMode.DIRECT, result.transcoding.outputMode)
    }

    @Test
    fun classifyDetectsDownsamplingAndDisablesHiRes() {
        val source = OutputConfiguration.Source(
            mimeType = "audio/flac",
            encoding = OutputConfiguration.Encoding.FLAC,
            compression = OutputConfiguration.Compression.LOSSLESS,
            sampleRateHz = 192000,
            channelCount = 2,
            peakBitrateBps = null,
            averageBitrateBps = 4_600_000,
            bitDepth = 24,
        )
        val transcoding = OutputConfiguration.Transcoding(
            outputMode = OutputConfiguration.Transcoding.OutputMode.PCM,
            encoding = OutputConfiguration.Encoding.PCM_FLOAT,
            sampleRateHz = 48000,
            channelCount = 2,
            bitrateBps = null,
            bitDepth = 32,
        )

        val result = OutputConfigurationUtils.classify(source, transcoding, dacDevice)
        assertFalse(result.verdict.hiRes)
        assertTrue(OutputConfiguration.Verdict.Issue.DOWNSAMPLING in result.verdict.potentialIssues)
    }

    @Test
    fun classifyDetectsPcmFloatDisabledAndDownmixingAndLossyPost() {
        val source = OutputConfiguration.Source(
            mimeType = "audio/flac",
            encoding = OutputConfiguration.Encoding.FLAC,
            compression = OutputConfiguration.Compression.LOSSLESS,
            sampleRateHz = 48000,
            channelCount = 6,
            peakBitrateBps = null,
            averageBitrateBps = 3_000_000,
            bitDepth = 24,
        )
        val transcoding = OutputConfiguration.Transcoding(
            outputMode = OutputConfiguration.Transcoding.OutputMode.PCM,
            encoding = OutputConfiguration.Encoding.PCM_16_BIT,
            sampleRateHz = 48000,
            channelCount = 6,
            bitrateBps = null,
            bitDepth = 16,
        )

        val result = OutputConfigurationUtils.classify(source, transcoding, dacDevice)
        assertFalse(result.verdict.hiRes)
        assertTrue(OutputConfiguration.Verdict.Issue.PCM_FLOAT_MODE_DISABLED in result.verdict.potentialIssues)
        assertTrue(OutputConfiguration.Verdict.Issue.DOWNMIXING in result.verdict.potentialIssues)

        val lossyTranscoding = OutputConfiguration.Transcoding(
            outputMode = OutputConfiguration.Transcoding.OutputMode.OFFLOAD,
            encoding = OutputConfiguration.Encoding.AAC_LC,
            sampleRateHz = 48000,
            channelCount = 2,
            bitrateBps = 256_000,
            bitDepth = null,
        )
        val lossyResult = OutputConfigurationUtils.classify(source, lossyTranscoding, dacDevice)
        assertTrue(OutputConfiguration.Verdict.Issue.POST_PROCESSING_LOSSY_COMPRESSION in lossyResult.verdict.potentialIssues)
    }

    @Test
    fun classifyBluetooth96kHzHasNoDownsamplingAndNotHiRes() {
        val btDevice = OutputConfiguration.Device(
            name = "Nothing Ear (3)",
            type = OutputConfiguration.Device.Type.BLUETOOTH,
            sampleRatesHz = setOf(44100, 48000),
            channelCounts = setOf(2),
            encodings = setOf(OutputConfiguration.Encoding.PCM_16_BIT),
        )
        val source = OutputConfiguration.Source(
            mimeType = "audio/flac",
            encoding = OutputConfiguration.Encoding.FLAC,
            compression = OutputConfiguration.Compression.LOSSLESS,
            sampleRateHz = 96000,
            channelCount = 2,
            peakBitrateBps = null,
            averageBitrateBps = 2_800_000,
            bitDepth = 24,
        )
        val transcoding = OutputConfiguration.Transcoding(
            outputMode = OutputConfiguration.Transcoding.OutputMode.PCM,
            encoding = OutputConfiguration.Encoding.PCM_FLOAT,
            sampleRateHz = 96000,
            channelCount = 2,
            bitrateBps = null,
            bitDepth = 32,
        )

        val result = OutputConfigurationUtils.classify(source, transcoding, btDevice)
        assertFalse(OutputConfiguration.Verdict.Issue.DOWNSAMPLING in result.verdict.potentialIssues)
        assertFalse(result.verdict.hiRes)
    }

    @Test
    fun classifyBuiltinSpeaker48kHzDownsamples96kHzWithEffectiveRate48000() {
        val speakerDevice = OutputConfiguration.Device(
            name = "Built-in Speaker",
            type = OutputConfiguration.Device.Type.BUILTIN,
            sampleRatesHz = setOf(48000),
            channelCounts = setOf(2),
            encodings = setOf(OutputConfiguration.Encoding.PCM_16_BIT),
        )
        val source = OutputConfiguration.Source(
            mimeType = "audio/flac",
            encoding = OutputConfiguration.Encoding.FLAC,
            compression = OutputConfiguration.Compression.LOSSLESS,
            sampleRateHz = 96000,
            channelCount = 2,
            peakBitrateBps = null,
            averageBitrateBps = 2_800_000,
            bitDepth = 24,
        )
        val transcoding = OutputConfiguration.Transcoding(
            outputMode = OutputConfiguration.Transcoding.OutputMode.PCM,
            encoding = OutputConfiguration.Encoding.PCM_FLOAT,
            sampleRateHz = 96000,
            channelCount = 2,
            bitrateBps = null,
            bitDepth = 32,
        )

        val result = OutputConfigurationUtils.classify(source, transcoding, speakerDevice)
        assertTrue(OutputConfiguration.Verdict.Issue.DOWNSAMPLING in result.verdict.potentialIssues)
        assertEquals(48000, OutputConfigurationUtils.effectiveOutputSampleRateHz(result))
    }

    @Test
    fun classifyBuiltinSpeaker48kHzDoesNotDownsample44100Or48000() {
        val speakerDevice = OutputConfiguration.Device(
            name = "Built-in Speaker",
            type = OutputConfiguration.Device.Type.BUILTIN,
            sampleRatesHz = setOf(48000),
            channelCounts = setOf(2),
            encodings = setOf(OutputConfiguration.Encoding.PCM_16_BIT),
        )

        for (rate in listOf(44100, 48000)) {
            val source = OutputConfiguration.Source(
                mimeType = "audio/flac",
                encoding = OutputConfiguration.Encoding.FLAC,
                compression = OutputConfiguration.Compression.LOSSLESS,
                sampleRateHz = rate,
                channelCount = 2,
                peakBitrateBps = null,
                averageBitrateBps = 1_000_000,
                bitDepth = 16,
            )
            val transcoding = OutputConfiguration.Transcoding(
                outputMode = OutputConfiguration.Transcoding.OutputMode.PCM,
                encoding = OutputConfiguration.Encoding.PCM_FLOAT,
                sampleRateHz = rate,
                channelCount = 2,
                bitrateBps = null,
                bitDepth = 32,
            )
            val result = OutputConfigurationUtils.classify(source, transcoding, speakerDevice)
            assertFalse(OutputConfiguration.Verdict.Issue.DOWNSAMPLING in result.verdict.potentialIssues)
        }
    }

    @Test
    fun formatSampleRateKHzFormatsExactAndFractionalRates() {
        assertEquals("96 kHz", OutputConfigurationUtils.formatSampleRateKHz(96000, Locale.ROOT))
        assertEquals("44.1 kHz", OutputConfigurationUtils.formatSampleRateKHz(44100, Locale.ROOT))
        assertEquals("88.2 kHz", OutputConfigurationUtils.formatSampleRateKHz(88200, Locale.ROOT))
        assertEquals("176.4 kHz", OutputConfigurationUtils.formatSampleRateKHz(176400, Locale.ROOT))
    }

    @Test
    fun classifyDoesNotEmitFalsePcmFloatWarningWhenAlreadyEnabledOrOn16BitRoute() {
        val source = OutputConfiguration.Source(
            mimeType = "audio/flac",
            encoding = OutputConfiguration.Encoding.FLAC,
            compression = OutputConfiguration.Compression.LOSSLESS,
            sampleRateHz = 96000,
            channelCount = 2,
            peakBitrateBps = null,
            averageBitrateBps = 2_800_000,
            bitDepth = 24,
        )
        val pcm16Transcoding = OutputConfiguration.Transcoding(
            outputMode = OutputConfiguration.Transcoding.OutputMode.PCM,
            encoding = OutputConfiguration.Encoding.PCM_16_BIT,
            sampleRateHz = 96000,
            channelCount = 2,
            bitrateBps = null,
            bitDepth = 16,
        )

        // 1. User already has 32-bit float PCM enabled (e.g. TPDF 16-bit output stage or HAL fallback) -> no false warning
        val floatEnabledResult = OutputConfigurationUtils.classify(
            source = source,
            transcoding = pcm16Transcoding,
            device = dacDevice,
            pcmFloatModeEnabled = true,
        )
        assertFalse(OutputConfiguration.Verdict.Issue.PCM_FLOAT_MODE_DISABLED in floatEnabledResult.verdict.potentialIssues)

        // 2. Intentional 16-bit route (Android Auto / 16-bit Bluetooth TPDF) -> no false warning
        val intentional16BitResult = OutputConfigurationUtils.classify(
            source = source,
            transcoding = pcm16Transcoding,
            device = dacDevice,
            pcmFloatModeEnabled = false,
            intentional16BitQuantization = true,
        )
        assertFalse(OutputConfiguration.Verdict.Issue.PCM_FLOAT_MODE_DISABLED in intentional16BitResult.verdict.potentialIssues)

        // 3. Hardware device only supports 16-bit PCM -> no false warning asking to enable 32-bit float
        val pcm16OnlySpeaker = OutputConfiguration.Device(
            name = "16-bit Speaker",
            type = OutputConfiguration.Device.Type.BUILTIN,
            sampleRatesHz = setOf(48000),
            channelCounts = setOf(2),
            encodings = setOf(OutputConfiguration.Encoding.PCM_16_BIT),
        )
        val hardwareLimitedResult = OutputConfigurationUtils.classify(
            source = source,
            transcoding = pcm16Transcoding,
            device = pcm16OnlySpeaker,
            pcmFloatModeEnabled = false,
        )
        assertFalse(OutputConfiguration.Verdict.Issue.PCM_FLOAT_MODE_DISABLED in hardwareLimitedResult.verdict.potentialIssues)

        // 4. 32-bit float disabled on a float/24-bit capable DAC -> genuine warning
        val genuinelyDisabledResult = OutputConfigurationUtils.classify(
            source = source,
            transcoding = pcm16Transcoding,
            device = dacDevice,
            pcmFloatModeEnabled = false,
        )
        assertTrue(OutputConfiguration.Verdict.Issue.PCM_FLOAT_MODE_DISABLED in genuinelyDisabledResult.verdict.potentialIssues)
    }

    @Test
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun media3DirectOutputReflectionFieldsExist() {
        val audioOutputField = androidx.media3.exoplayer.audio.DefaultAudioSink::class.java
            .getDeclaredField(DirectOutputAudioSink.FIELD_AUDIO_OUTPUT)
        val audioTrackField = androidx.media3.exoplayer.audio.AudioTrackAudioOutput::class.java
            .getDeclaredField(DirectOutputAudioSink.FIELD_AUDIO_TRACK)
        assertTrue(audioOutputField.name == DirectOutputAudioSink.FIELD_AUDIO_OUTPUT)
        assertTrue(audioTrackField.name == DirectOutputAudioSink.FIELD_AUDIO_TRACK)
    }
}
