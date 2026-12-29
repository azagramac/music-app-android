package dev.azagra.music.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioTrackAudioOutput
import androidx.media3.exoplayer.audio.DefaultAudioSink

/**
 * An [AudioSink] wrapper around [DefaultAudioSink] that negotiates Exclusive Direct Output /
 * Bit-Perfect hardware mixer routing on supported Android versions (API 33+/34+) and tracks
 * the active [AudioDeviceInfo] and [AudioSink.AudioTrackConfig].
 */
@OptIn(UnstableApi::class)
class DirectOutputAudioSink(
    context: Context,
    private val defaultAudioSink: DefaultAudioSink,
    initialDirectOutputEnabled: Boolean = true,
    private val onAudioDeviceInfoChanged: (AudioDeviceInfo?) -> Unit = {},
    private val onAudioTrackConfigChanged: (AudioSink.AudioTrackConfig?) -> Unit = {},
    private val onDirectOutputActiveChanged: (Boolean) -> Unit = {},
) : AudioSink by defaultAudioSink {
    private val audioManager = context.getSystemService(AudioManager::class.java)

    private val audioOutputField = runCatching {
        DefaultAudioSink::class.java.getDeclaredField(FIELD_AUDIO_OUTPUT).apply {
            isAccessible = true
        }
    }.onFailure { err ->
        Log.w(LOG_TAG, "Media3 reflection fallback: DefaultAudioSink.$FIELD_AUDIO_OUTPUT not found (${err.message})")
    }.getOrNull()

    private val audioTrackField = runCatching {
        AudioTrackAudioOutput::class.java.getDeclaredField(FIELD_AUDIO_TRACK).apply {
            isAccessible = true
        }
    }.onFailure { err ->
        Log.w(LOG_TAG, "Media3 reflection fallback: AudioTrackAudioOutput.$FIELD_AUDIO_TRACK not found (${err.message})")
    }.getOrNull()

    private var loggedReflectionFallback = false

    private val audioTrack: AudioTrack?
        get() = runCatching {
            val outputField = audioOutputField
            val trackField = audioTrackField
            if (outputField == null || trackField == null) {
                if (!loggedReflectionFallback) {
                    loggedReflectionFallback = true
                    Log.w(LOG_TAG, "DirectOutputAudioSink running without AudioTrack reflection; Bit-Perfect negotiation unavailable")
                }
                return@runCatching null
            }
            val output = outputField.get(defaultAudioSink) ?: return@runCatching null
            trackField.get(output) as? AudioTrack
        }.onFailure { err ->
            if (!loggedReflectionFallback) {
                loggedReflectionFallback = true
                Log.w(LOG_TAG, "AudioTrack reflection read failed: ${err.message}")
            }
        }.getOrNull()

    private val handler = Handler(Looper.getMainLooper())

    private var directOutputEnabled = initialDirectOutputEnabled
    private var lastPreferredDevice: AudioDeviceInfo? = null
    private var lastPreferredAttributes: AudioAttributes? = null
    private var lastPreferredFormat: AudioFormat? = null

    private val routingListener = AudioRouting.OnRoutingChangedListener { routing ->
        val device = routing.routedDevice
        onAudioDeviceInfoChanged(device)
        applyDirectOutputConfig(currentAudioTrack, device)
    }

    private var currentAudioTrack: AudioTrack? = null
    private var externalListener: AudioSink.Listener? = null

    val activeAudioSessionId: Int
        get() = runCatching {
            (currentAudioTrack ?: audioTrack)?.audioSessionId?.takeIf { it > 0 } ?: 0
        }.getOrDefault(0)

    private val proxyListener = object : AudioSink.Listener {
        override fun onPositionDiscontinuity() {
            externalListener?.onPositionDiscontinuity()
        }

        override fun onPositionAdvancing(playoutStartSystemTimeMs: Long) {
            externalListener?.onPositionAdvancing(playoutStartSystemTimeMs)
        }

        override fun onUnderrun(bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
            externalListener?.onUnderrun(bufferSize, bufferSizeMs, elapsedSinceLastFeedMs)
        }

        override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) {
            externalListener?.onSkipSilenceEnabledChanged(skipSilenceEnabled)
        }

        override fun onOffloadBufferEmptying() {
            externalListener?.onOffloadBufferEmptying()
        }

        override fun onOffloadBufferFull() {
            externalListener?.onOffloadBufferFull()
        }

        override fun onAudioSinkError(audioSinkError: Exception) {
            externalListener?.onAudioSinkError(audioSinkError)
        }

        override fun onAudioCapabilitiesChanged() {
            externalListener?.onAudioCapabilitiesChanged()
        }

        override fun onAudioTrackInitialized(audioTrackConfig: AudioSink.AudioTrackConfig) {
            currentAudioTrack?.removeOnRoutingChangedListener(routingListener)

            val track = audioTrack
            currentAudioTrack = track

            onAudioTrackConfigChanged(audioTrackConfig)
            track?.addOnRoutingChangedListener(routingListener, handler)
            val routedDevice = track?.routedDevice
            onAudioDeviceInfoChanged(routedDevice)
            applyDirectOutputConfig(track, routedDevice)

            externalListener?.onAudioTrackInitialized(audioTrackConfig)
        }

        override fun onAudioTrackReleased(audioTrackConfig: AudioSink.AudioTrackConfig) {
            if (currentAudioTrack == null) {
                onAudioTrackConfigChanged(null)
                onAudioDeviceInfoChanged(null)
                onDirectOutputActiveChanged(false)
            }

            externalListener?.onAudioTrackReleased(audioTrackConfig)
        }

        override fun onSilenceSkipped() {
            externalListener?.onSilenceSkipped()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            externalListener?.onAudioSessionIdChanged(audioSessionId)
        }
    }

    init {
        defaultAudioSink.setListener(proxyListener)
    }

    /**
     * Enables or disables Exclusive Direct Output (Bit-Perfect mixer bypass) at runtime.
     */
    fun setDirectOutputEnabled(enabled: Boolean) {
        directOutputEnabled = enabled
        val track = currentAudioTrack ?: audioTrack
        applyDirectOutputConfig(track, track?.routedDevice)
    }

    private fun applyDirectOutputConfig(track: AudioTrack?, routedDevice: AudioDeviceInfo?) {
        if (!directOutputEnabled || track == null) {
            clearBitPerfectMixerAttributes()
            onDirectOutputActiveChanged(false)
            return
        }

        val audioFormat = runCatching { track.format }.getOrNull()
        val audioAttributes = runCatching { track.audioAttributes }.getOrNull()
        if (audioFormat == null || audioAttributes == null) {
            onDirectOutputActiveChanged(false)
            return
        }

        var bitPerfectActive = false
        val isBluetoothOrRemoteRoute = routedDevice != null && isBluetoothOrRemoteDevice(routedDevice)
        if (isBluetoothOrRemoteRoute || routedDevice == null) {
            clearBitPerfectMixerAttributes()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            bitPerfectActive = tryEnableBitPerfectMixer(
                audioAttributes = audioAttributes,
                audioFormat = audioFormat,
                device = routedDevice,
            )
        }

        val directPlaybackSupported = if (!isBluetoothOrRemoteRoute) {
            runCatching {
                AudioManager.getDirectPlaybackSupport(audioFormat, audioAttributes) !=
                    AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED
            }.getOrDefault(false)
        } else {
            false
        }

        val isDirect = bitPerfectActive || directPlaybackSupported
        Log.i(
            LOG_TAG,
            "AudioTrack routed to ${routedDevice?.productName ?: "default"} " +
                "(encoding=${audioFormat.encoding}, sampleRate=${audioFormat.sampleRate}Hz, " +
                "bitPerfect=$bitPerfectActive, directSupport=$directPlaybackSupported)"
        )
        onDirectOutputActiveChanged(isDirect)
    }

    private fun tryEnableBitPerfectMixer(
        audioAttributes: AudioAttributes,
        audioFormat: AudioFormat,
        device: AudioDeviceInfo,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val manager = audioManager ?: return false

        return runCatching {
            val supported = manager.getSupportedMixerAttributes(device)
            val bitPerfectCandidate = supported.firstOrNull { attrs ->
                attrs.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                    attrs.format.sampleRate == audioFormat.sampleRate &&
                    attrs.format.channelMask == audioFormat.channelMask &&
                    attrs.format.encoding == audioFormat.encoding
            } ?: supported.firstOrNull { attrs ->
                attrs.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                    (attrs.format.sampleRate == audioFormat.sampleRate ||
                        attrs.format.sampleRate == AudioFormat.SAMPLE_RATE_UNSPECIFIED)
            } ?: supported.firstOrNull { attrs ->
                attrs.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
            } ?: AudioMixerAttributes.Builder(audioFormat)
                .setMixerBehavior(AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT)
                .build()

            val applied = manager.setPreferredMixerAttributes(
                audioAttributes,
                device,
                bitPerfectCandidate,
            )
            if (applied) {
                lastPreferredAttributes = audioAttributes
                lastPreferredDevice = device
                lastPreferredFormat = bitPerfectCandidate.format
            }
            applied
        }.onFailure { error ->
            Log.d(LOG_TAG, "Bit-perfect mixer attributes unavailable for device: ${error.message}")
        }.getOrDefault(false)
    }

    fun clearMixerAttributes() {
        clearBitPerfectMixerAttributes()
    }

    private fun clearBitPerfectMixerAttributes() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            lastPreferredAttributes = null
            lastPreferredDevice = null
            lastPreferredFormat = null
            return
        }
        val manager = audioManager ?: return
        val attrs = lastPreferredAttributes
        val device = lastPreferredDevice
        if (attrs != null && device != null) {
            runCatching {
                manager.clearPreferredMixerAttributes(attrs, device)
            }
        }
        lastPreferredAttributes = null
        lastPreferredDevice = null
        lastPreferredFormat = null
    }

    override fun setListener(listener: AudioSink.Listener) {
        externalListener = listener
    }

    override fun setPlayerId(playerId: PlayerId?) {
        defaultAudioSink.setPlayerId(playerId)
    }

    override fun setClock(clock: Clock) {
        defaultAudioSink.setClock(clock)
    }

    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport {
        return defaultAudioSink.getFormatOffloadSupport(format)
    }

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        // Release any stale BIT_PERFECT mixer lock when switching sample rate / PCM encoding
        // (e.g. FLAC 24-bit/PCM_FLOAT -> MP3 16-bit) so AudioTrack initialization never collides
        // with the previous track's exclusive mixer format on Android 14-16.
        val lockedFmt = lastPreferredFormat
        if (lockedFmt != null) {
            val nextFormat = audioSinkConfig.format
            val nextSampleRate = nextFormat.sampleRate
            val nextPcmEncoding = nextFormat.pcmEncoding
            val matchesRate = nextSampleRate == Format.NO_VALUE || lockedFmt.sampleRate == nextSampleRate
            val matchesEncoding = nextPcmEncoding == Format.NO_VALUE ||
                lockedFmt.encoding == AudioFormat.ENCODING_DEFAULT ||
                lockedFmt.encoding == androidEncodingForMedia3(nextPcmEncoding)
            if (!matchesRate || !matchesEncoding) {
                clearBitPerfectMixerAttributes()
            }
        }
        defaultAudioSink.configure(audioSinkConfig)
    }

    private fun androidEncodingForMedia3(encoding: Int): Int = when (encoding) {
        androidx.media3.common.C.ENCODING_PCM_16BIT -> AudioFormat.ENCODING_PCM_16BIT
        androidx.media3.common.C.ENCODING_PCM_24BIT -> AudioFormat.ENCODING_PCM_24BIT_PACKED
        androidx.media3.common.C.ENCODING_PCM_32BIT -> AudioFormat.ENCODING_PCM_32BIT
        androidx.media3.common.C.ENCODING_PCM_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
        else -> AudioFormat.ENCODING_INVALID
    }

    override fun getAudioCapabilities(): AudioCapabilities? {
        return defaultAudioSink.getAudioCapabilities()
    }

    private fun isBluetoothOrRemoteDevice(device: AudioDeviceInfo): Boolean {
        return when (device.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
            AudioDeviceInfo.TYPE_IP,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            AudioDeviceInfo.TYPE_BUS,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST -> true
            else -> false
        }
    }

    override fun setPreferredDevice(audioDeviceInfo: AudioDeviceInfo?) {
        defaultAudioSink.setPreferredDevice(audioDeviceInfo)
        runCatching {
            currentAudioTrack?.preferredDevice = audioDeviceInfo
        }
    }

    override fun setVirtualDeviceId(virtualDeviceId: Int) {
        defaultAudioSink.setVirtualDeviceId(virtualDeviceId)
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        defaultAudioSink.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun setOffloadMode(offloadMode: Int) {
        defaultAudioSink.setOffloadMode(offloadMode)
    }

    override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) {
        defaultAudioSink.setOffloadDelayPadding(delayInFrames, paddingInFrames)
    }

    override fun setAudioOutputProvider(audioOutputProvider: AudioOutputProvider) {
        defaultAudioSink.setAudioOutputProvider(audioOutputProvider)
    }

    override fun flush() {
        defaultAudioSink.flush()
    }

    override fun release() {
        clearBitPerfectMixerAttributes()
        currentAudioTrack?.removeOnRoutingChangedListener(routingListener)
        currentAudioTrack = null
        defaultAudioSink.release()
    }

    companion object {
        private const val LOG_TAG = "DirectOutputAudioSink"
        internal const val FIELD_AUDIO_OUTPUT = "audioOutput"
        internal const val FIELD_AUDIO_TRACK = "audioTrack"
    }
}
