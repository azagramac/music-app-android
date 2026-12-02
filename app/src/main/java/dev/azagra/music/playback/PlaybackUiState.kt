package dev.azagra.music.playback

import androidx.compose.runtime.Immutable
import dev.azagra.music.audio.BluetoothCodecInfo
import dev.azagra.music.audio.HiResDspAudioProcessor
import dev.azagra.music.audio.OutputConfiguration
import dev.azagra.music.tools.Song

/**
 * Immutable snapshot of playback, queue, EQ, 64-bit Float DSP, and audio output state
 * exposed by [dev.azagra.music.tools.PlaybackManager.uiState] as a [kotlinx.coroutines.flow.StateFlow].
 */
@Immutable
data class PlaybackUiState(
    // Transport & Queue
    val currentSong: Song? = null,
    val isPlaying: Boolean = false,
    val activePlaylist: List<Song> = emptyList(),
    val activePlaylistId: Long? = null,
    val activePlaylistName: String? = null,
    val activeCategory: String? = null,
    val isShuffle: Boolean = false,
    val repeatMode: Int = 0,
    val isCrossfade: Boolean = false,
    val isAutomix: Boolean = false,
    val isQueueFinished: Boolean = false,
    val isTransitioning: Boolean = false,
    val currentLyrics: String? = null,
    val stateRestored: Boolean = false,

    // Graphic EQ & Android AudioFX
    val isEqEnabled: Boolean = false,
    val eqBandsCount: Short = 0,
    val eqMinBandLevel: Short = -1500,
    val eqMaxBandLevel: Short = 1500,
    val hasEqBandRange: Boolean = false,
    val eqBandLevels: List<Short> = emptyList(),
    val activeEqPresetName: String = "",
    val isBassBoostEnabled: Boolean = false,
    val isSpatialAudioEnabled: Boolean = false,
    val reverbPreset: Int = 0,
    val dynamicsPreset: Int = 0,
    val isLoudnessEnabled: Boolean = false,
    val loudnessGain: Int = 0,

    // 64-bit Float DSP & Hi-Res Output
    val isFloatEqEnabled: Boolean = false,
    val floatEqPresetId: String = "flat",
    val floatEqGains: List<Float> = List(HiResDspAudioProcessor.BAND_COUNT) { 0f },
    val isFloatEqAutoPreamp: Boolean = true,
    val crossfeedMode: Int = HiResDspAudioProcessor.CROSSFEED_OFF,
    val isDitherEnabled: Boolean = true,
    val isHiResDspActive: Boolean = false,
    val outputConfiguration: OutputConfiguration? = null,
    val isDirectOutputActive: Boolean = false,
    val bluetoothCodecInfo: BluetoothCodecInfo? = null,
    val isCarModeActive: Boolean = false,
    val preferredAudioDeviceId: Int = -1,
    val currentOutputName: String = "",

    // Playback modifiers & Sleep Timer
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val isTuning432: Boolean = false,
    val balance: Float = 0.0f,
    val sleepTimerMinutes: Int = 0,
    val sleepTimerRemainingMs: Long = 0L,
    val sleepTimerEndOfTrack: Boolean = false,
)
