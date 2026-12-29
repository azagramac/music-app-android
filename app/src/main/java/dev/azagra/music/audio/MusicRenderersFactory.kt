package dev.azagra.music.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DefaultAudioOffloadSupportProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer

/**
 * Custom [DefaultRenderersFactory] configured with:
 * - 32-bit float PCM processing
 * - Internal 64-bit float DSP ([HiResDspAudioProcessor]) & 24/32-bit float [BalanceAudioProcessor]
 * - Bundled NextLib FFmpeg software audio decoders ([FfmpegAudioRenderer]) for ALAC, FLAC, TrueHD, etc.
 * - Exclusive Direct Output / Bit-Perfect hardware DAC routing ([DirectOutputAudioSink])
 */
@OptIn(UnstableApi::class)
class MusicRenderersFactory(
    context: Context,
    private val enableAudioFloatOutput: Boolean = true,
    private var enableDirectOutput: Boolean = true,
    private val hiResDspProcessor: HiResDspAudioProcessor,
    private val balanceProcessor: BalanceAudioProcessor,
    private val initialPreferredDevice: AudioDeviceInfo? = null,
    private val onAudioDeviceInfoChanged: (AudioDeviceInfo?) -> Unit = {},
    private val onAudioTrackConfigChanged: (AudioSink.AudioTrackConfig?) -> Unit = {},
    private val onDirectOutputActiveChanged: (Boolean) -> Unit = {},
) : DefaultRenderersFactory(context) {
    private var audioSink: DirectOutputAudioSink? = null
    private var preferredDevice: AudioDeviceInfo? = initialPreferredDevice

    init {
        setEnableAudioFloatOutput(enableAudioFloatOutput)
        setEnableAudioOutputPlaybackParameters(!enableDirectOutput)
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
        setEnableDecoderFallback(true)
    }

    fun setDirectOutputEnabled(enabled: Boolean) {
        enableDirectOutput = enabled
        setEnableAudioOutputPlaybackParameters(!enabled)
        audioSink?.setDirectOutputEnabled(enabled)
    }

    fun clearDirectOutputMixerAttributes() {
        audioSink?.clearMixerAttributes()
    }

    fun getActiveAudioSessionId(): Int = audioSink?.activeAudioSessionId ?: 0

    fun setPreferredOutputDevice(device: AudioDeviceInfo?) {
        preferredDevice = device
        audioSink?.setPreferredDevice(device)
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
        if (extensionRendererMode == EXTENSION_RENDERER_MODE_OFF) return
        runCatching {
            val ffmpegRenderer = FfmpegAudioRenderer(eventHandler, eventListener, audioSink)
            if (extensionRendererMode == EXTENSION_RENDERER_MODE_PREFER) {
                out.add(0, ffmpegRenderer)
            } else {
                out.add(ffmpegRenderer)
            }
        }
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink {
        val useFloat = enableFloatOutput || enableAudioFloatOutput
        val usePlaybackParams = enableAudioTrackPlaybackParams && !enableDirectOutput

        val defaultAudioSink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(useFloat)
            .setEnableAudioOutputPlaybackParameters(usePlaybackParams)
            .setAudioProcessors(arrayOf(hiResDspProcessor, balanceProcessor))
            .setAudioOutputProvider(
                AudioTrackAudioOutputProvider.Builder(context)
                    .setAudioOffloadSupportProvider(DefaultAudioOffloadSupportProvider(context))
                    .build()
            )
            .build()

        return DirectOutputAudioSink(
            context = context,
            defaultAudioSink = defaultAudioSink,
            initialDirectOutputEnabled = enableDirectOutput,
            onAudioDeviceInfoChanged = onAudioDeviceInfoChanged,
            onAudioTrackConfigChanged = onAudioTrackConfigChanged,
            onDirectOutputActiveChanged = onDirectOutputActiveChanged,
        ).also { sink ->
            preferredDevice?.let { sink.setPreferredDevice(it) }
            audioSink = sink
        }
    }
}
