@file:OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.azagra.music.playback

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes as Media3AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import dev.azagra.music.R
import dev.azagra.music.audio.OutputConfigurationUtils
import dev.azagra.music.audio.OutputConfigurationUtils.toModel
import dev.azagra.music.core.runSafeOrDefault
import dev.azagra.music.core.runSafeOrNull
import dev.azagra.music.core.runSafeUnit
import dev.azagra.music.tools.PlaybackManager

/**
 * Controller extracted from [dev.azagra.music.tools.MusicService] handling audio output
 * device resolution, Media3 audio attributes & offload preferences, Android Auto / car UI mode
 * detection, external AudioEffect session broadcasts, and Signal Path publishing.
 */
@OptIn(UnstableApi::class)
internal class AudioRoutingController(
    context: Context,
    private val getAudioManager: () -> AudioManager,
    private val connectedCarControllers: Set<String>,
) {
    private val appContext: Context = context.applicationContext
    private var externalEqSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    fun buildMedia3AudioAttributes(spatialEnabled: Boolean): Media3AudioAttributes {
        val spatialBehavior = if (spatialEnabled) {
            C.SPATIALIZATION_BEHAVIOR_AUTO
        } else {
            C.SPATIALIZATION_BEHAVIOR_NEVER
        }
        return Media3AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setSpatializationBehavior(spatialBehavior)
            .build()
    }

    fun buildOffloadPreferences(
        directOutputEnabled: Boolean,
        offloadEnabled: Boolean,
    ): TrackSelectionParameters.AudioOffloadPreferences {
        val mode = if (offloadEnabled && !directOutputEnabled) {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
        } else {
            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        }
        return TrackSelectionParameters.AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(mode)
            .setIsGaplessSupportRequired(true)
            .setIsSpeedChangeSupportRequired(false)
            .build()
    }

    fun resolveFallbackOutputDeviceInfo(): AudioDeviceInfo? {
        val devices = runSafeOrNull("AudioRoutingController", "getOutputDevices") {
            getAudioManager().getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } ?: return null
        return devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        } ?: devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        } ?: devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        } ?: devices.firstOrNull()
    }

    fun findAudioDeviceById(deviceId: Int): AudioDeviceInfo? {
        if (deviceId < 0) return null
        val devices = runSafeOrNull("AudioRoutingController", "findAudioDeviceById") {
            getAudioManager().getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } ?: return null
        return devices.firstOrNull { it.id == deviceId }
    }

    fun publishOutputConfiguration(
        format: Format?,
        trackConfig: AudioSink.AudioTrackConfig?,
        deviceInfo: AudioDeviceInfo?,
        directOutputActive: Boolean,
        sourceBitDepthHint: Int? = null,
        pcmFloatModeEnabled: Boolean = false,
        intentional16BitQuantization: Boolean = false,
    ) {
        val effectiveDevice = deviceInfo ?: resolveFallbackOutputDeviceInfo()
        val config = if (format != null && trackConfig != null && effectiveDevice != null) {
            val source = format.toModel(fallbackBitDepth = sourceBitDepthHint)
            val transcoding = OutputConfigurationUtils.buildOutputTranscoding(
                audioTrackConfig = trackConfig,
                format = format,
                directOutputActive = directOutputActive,
            )
            val device = effectiveDevice.toModel()
            OutputConfigurationUtils.classifyNullable(
                source = source,
                transcoding = transcoding,
                device = device,
                pcmFloatModeEnabled = pcmFloatModeEnabled,
                intentional16BitQuantization = intentional16BitQuantization,
            )
        } else null
        PlaybackManager.getInstance(appContext).updateOutputConfiguration(config)
    }

    fun openExternalAudioEffectSession(sessionId: Int) {
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return
        if (externalEqSessionId == sessionId) return
        closeExternalAudioEffectSession()
        externalEqSessionId = sessionId
        runSafeUnit("AudioRoutingController", "openExternalAudioEffectSession") {
            val intent = Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, appContext.packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            }
            appContext.sendBroadcast(intent)
        }
    }

    fun closeExternalAudioEffectSession() {
        val sessionId = externalEqSessionId
        if (sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return
        externalEqSessionId = C.AUDIO_SESSION_ID_UNSET
        runSafeUnit("AudioRoutingController", "closeExternalAudioEffectSession") {
            val intent = Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, appContext.packageName)
            }
            appContext.sendBroadcast(intent)
        }
    }

    fun isSystemUiModeCar(): Boolean = runSafeOrDefault("AudioRoutingController", "isSystemUiModeCar", false) {
        val uiMode = appContext.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        uiMode?.currentModeType == Configuration.UI_MODE_TYPE_CAR
    }

    fun isCarUiMode(): Boolean = isSystemUiModeCar() || connectedCarControllers.isNotEmpty()

    fun getOutputIconRes(): Int {
        val devices = runSafeOrNull("AudioRoutingController", "getOutputIconRes") {
            getAudioManager().getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } ?: emptyArray()
        for (device in devices) {
            when (device.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO ->
                    return R.drawable.ic_bluetooth
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET ->
                    return R.drawable.ic_headphones
                else -> Unit
            }
        }
        return R.drawable.ic_speaker
    }

    fun getOutputName(): String {
        val devices = runSafeOrNull("AudioRoutingController", "getOutputName") {
            getAudioManager().getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } ?: emptyArray()
        for (device in devices) {
            when (device.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO ->
                    return appContext.getString(R.string.output_bluetooth)
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET ->
                    return appContext.getString(R.string.output_headphones)
                else -> Unit
            }
        }
        return appContext.getString(R.string.output_speaker)
    }
}
