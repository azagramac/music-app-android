package dev.azagra.music.settings
import androidx.core.content.edit

import android.content.SharedPreferences

/**
 * Domain store for audio output, 64-bit Float DSP, EQ, playback behavior,
 * auto-resume, remote cache size, and Nothing Glyph settings.
 */
class AudioSettingsStore(private val prefs: SharedPreferences) {

    // ─── Output & Hi-Res Routing ───

    var enableHiFi: Boolean
        get() = prefs.getBoolean("enable_hifi", true)
        set(value) = prefs.edit { putBoolean("enable_hifi", value) }

    /**
     * Hi-Res classification criterion: 0 = STRICT (default), 1 = CATALOG (24-bit at any sample rate).
     */
    var hiResCriterion: Int
        get() = prefs.getInt("hires_criterion", 0).coerceIn(0, 1)
        set(value) = prefs.edit { putInt("hires_criterion", value.coerceIn(0, 1)) }

    var is32BitFloatEnabled: Boolean
        get() = prefs.getBoolean("is_32bit_float_enabled", true)
        set(value) = prefs.edit { putBoolean("is_32bit_float_enabled", value) }

    var isExclusiveModeEnabled: Boolean
        get() = prefs.getBoolean("is_exclusive_mode_enabled", true)
        set(value) = prefs.edit { putBoolean("is_exclusive_mode_enabled", value) }

    var isOffloadEnabled: Boolean
        get() = prefs.getBoolean("is_offload_enabled", false)
        set(value) = prefs.edit { putBoolean("is_offload_enabled", value) }

    var isSkipSilenceEnabled: Boolean
        get() = prefs.getBoolean("is_skip_silence_enabled", false)
        set(value) = prefs.edit { putBoolean("is_skip_silence_enabled", value) }

    var isSmartOutputRoutingEnabled: Boolean
        get() = prefs.getBoolean("is_smart_output_routing_enabled", true)
        set(value) = prefs.edit { putBoolean("is_smart_output_routing_enabled", value) }

    var isAutoCarEqEnabled: Boolean
        get() = prefs.getBoolean("is_auto_car_eq_enabled", false)
        set(value) = prefs.edit { putBoolean("is_auto_car_eq_enabled", value) }

    var isRemoteRawLosslessEnabled: Boolean
        get() = prefs.getBoolean("is_remote_raw_lossless_enabled", true)
        set(value) = prefs.edit { putBoolean("is_remote_raw_lossless_enabled", value) }

    var preferredAudioDeviceId: Int
        get() = prefs.getInt("preferred_audio_device_id", -1)
        set(value) = prefs.edit { putInt("preferred_audio_device_id", value) }

    // ─── Internal 64-bit Float DSP & EQ ───

    var isFloatEqEnabled: Boolean
        get() = prefs.getBoolean("is_float_eq_enabled", false)
        set(value) = prefs.edit { putBoolean("is_float_eq_enabled", value) }

    var floatEqBandsCsv: String
        get() = prefs.getString("float_eq_bands_csv", "0,0,0,0,0,0,0,0,0,0") ?: "0,0,0,0,0,0,0,0,0,0"
        set(value) = prefs.edit { putString("float_eq_bands_csv", value) }

    var floatEqPresetId: String
        get() = prefs.getString("float_eq_preset_id", "flat") ?: "flat"
        set(value) = prefs.edit { putString("float_eq_preset_id", value) }

    var isFloatEqAutoPreamp: Boolean
        get() = prefs.getBoolean("is_float_eq_auto_preamp", true)
        set(value) = prefs.edit { putBoolean("is_float_eq_auto_preamp", value) }

    var crossfeedMode: Int
        get() = prefs.getInt("crossfeed_mode", 0)
        set(value) = prefs.edit { putInt("crossfeed_mode", value.coerceIn(0, 3)) }

    var isDitherEnabled: Boolean
        get() = prefs.getBoolean("is_dither_enabled", true)
        set(value) = prefs.edit { putBoolean("is_dither_enabled", value) }

    /**
     * Optional headroom attenuation (dB) applied to lossy tracks (MP3/AAC/etc.) when no peak
     * metadata is available. Default: 0.0 dB (transparent bypass); negative values enable it.
     */
    var lossyHeadroomDb: Float
        get() = prefs.getFloat("lossy_headroom_db", 0.0f).coerceIn(-6.0f, 0.0f)
        set(value) = prefs.edit { putFloat("lossy_headroom_db", value.coerceIn(-6.0f, 0.0f)) }

    // ─── ReplayGain / Loudness Normalization (ITU-R BS.1770-4 / EBU R128) ───

    /** 0 = OFF, 1 = TRACK, 2 = ALBUM */
    var replayGainMode: Int
        get() = prefs.getInt("replaygain_mode", 0).coerceIn(0, 2)
        set(value) = prefs.edit { putInt("replaygain_mode", value.coerceIn(0, 2)) }

    /** Target integrated loudness in LUFS (default -18.0 LUFS). */
    var replayGainTargetLufs: Float
        get() = prefs.getFloat("replaygain_target_lufs", -18.0f).coerceIn(-23.0f, -12.0f)
        set(value) = prefs.edit { putFloat("replaygain_target_lufs", value.coerceIn(-23.0f, -12.0f)) }

    /** Prevent true peak from exceeding -1.0 dBTP when applying ReplayGain. */
    var replayGainPreventClipping: Boolean
        get() = prefs.getBoolean("replaygain_prevent_clipping", true)
        set(value) = prefs.edit { putBoolean("replaygain_prevent_clipping", value) }

    /** Restrict background library loudness scanning to when the device is charging. */
    var replayGainAnalyzeOnlyCharging: Boolean
        get() = prefs.getBoolean("replaygain_analyze_only_charging", true)
        set(value) = prefs.edit { putBoolean("replaygain_analyze_only_charging", value) }

    var isEqEnabled: Boolean
        get() = prefs.getBoolean("is_eq_enabled", false)
        set(value) = prefs.edit { putBoolean("is_eq_enabled", value) }

    var eqBandLevels: String
        get() = prefs.getString("eq_band_levels", "") ?: ""
        set(value) = prefs.edit { putString("eq_band_levels", value) }

    var activeEqPresetName: String
        get() = prefs.getString("active_eq_preset_name", "") ?: ""
        set(value) = prefs.edit { putString("active_eq_preset_name", value) }

    var lastEqPresetName: String
        get() = prefs.getString("last_eq_preset_name", "") ?: ""
        set(value) = prefs.edit { putString("last_eq_preset_name", value) }

    var lastEqBandLevels: String
        get() = prefs.getString("last_eq_band_levels", "") ?: ""
        set(value) = prefs.edit { putString("last_eq_band_levels", value) }

    var customEqPresetsJson: String
        get() = prefs.getString("custom_eq_presets", "[]") ?: "[]"
        set(value) = prefs.edit { putString("custom_eq_presets", value) }

    var isBassBoostEnabled: Boolean
        get() = prefs.getBoolean("is_bass_enabled", false)
        set(value) = prefs.edit { putBoolean("is_bass_enabled", value) }

    var bassBoostLevel: Int
        get() = prefs.getInt("bass_boost_level", 900)
        set(value) = prefs.edit { putInt("bass_boost_level", value) }

    var isSpatialAudioEnabled: Boolean
        get() = prefs.getBoolean("is_spatial_audio_enabled", false)
        set(value) = prefs.edit { putBoolean("is_spatial_audio_enabled", value) }

    var playbackSpeed: Float
        get() = prefs.getFloat("playback_speed", 1.0f)
        set(value) = prefs.edit { putFloat("playback_speed", value) }

    var playbackPitch: Float
        get() = prefs.getFloat("playback_pitch", 1.0f)
        set(value) = prefs.edit { putFloat("playback_pitch", value) }

    var isTuning432: Boolean
        get() = prefs.getBoolean("tuning_432", false)
        set(value) = prefs.edit { putBoolean("tuning_432", value) }

    var reverbPreset: Int
        get() = prefs.getInt("reverb_preset", 0)
        set(value) = prefs.edit { putInt("reverb_preset", value) }

    var balance: Float
        get() = prefs.getFloat("balance", 0.5f)
        set(value) = prefs.edit { putFloat("balance", value) }

    var dynamicsPreset: Int
        get() = prefs.getInt("dynamics_preset", 0)
        set(value) = prefs.edit { putInt("dynamics_preset", value) }

    var isLoudnessEnabled: Boolean
        get() = prefs.getBoolean("is_loudness_enabled", false)
        set(value) = prefs.edit { putBoolean("is_loudness_enabled", value) }

    var loudnessGain: Int
        get() = prefs.getInt("loudness_gain", 0)
        set(value) = prefs.edit { putInt("loudness_gain", value) }

    // ─── Playback Controls, Transitions & Hardware ───

    var isShuffle: Boolean
        get() = prefs.getBoolean("is_shuffle", false)
        set(value) = prefs.edit { putBoolean("is_shuffle", value) }

    var isCrossfade: Boolean
        get() = prefs.getBoolean("is_crossfade", false)
        set(value) = prefs.edit { putBoolean("is_crossfade", value) }

    var isCrossfadeCustomDuration: Boolean
        get() = prefs.getBoolean("is_crossfade_custom_duration", false)
        set(value) = prefs.edit { putBoolean("is_crossfade_custom_duration", value) }

    var crossfadeDurationSeconds: Int
        get() = prefs.getInt("crossfade_duration_seconds", 12)
        set(value) = prefs.edit { putInt("crossfade_duration_seconds", value) }

    var isAutomix: Boolean
        get() = prefs.getBoolean("is_automix", false)
        set(value) = prefs.edit { putBoolean("is_automix", value) }

    var repeatMode: Int
        get() = prefs.getInt("repeat_mode", 0) // 0: Off, 1: One, 2: All
        set(value) = prefs.edit { putInt("repeat_mode", value) }

    var seamlessLooping: Boolean
        get() = prefs.getBoolean("seamless_looping", true)
        set(value) = prefs.edit { putBoolean("seamless_looping", value) }

    var stopOnTaskRemoved: Boolean
        get() = prefs.getBoolean("stop_on_task_removed", false)
        set(value) = prefs.edit { putBoolean("stop_on_task_removed", value) }

    var isAutoResumeBluetoothEnabled: Boolean
        get() = prefs.getBoolean("auto_resume_bluetooth", false)
        set(value) = prefs.edit { putBoolean("auto_resume_bluetooth", value) }

    var isAutoResumeAndroidAutoEnabled: Boolean
        get() = prefs.getBoolean("auto_resume_android_auto", false)
        set(value) = prefs.edit { putBoolean("auto_resume_android_auto", value) }

    var autoResumeDelaySeconds: Int
        get() = prefs.getInt("auto_resume_delay_seconds", 2).coerceIn(0, 5)
        set(value) = prefs.edit { putInt("auto_resume_delay_seconds", value.coerceIn(0, 5)) }

    var remoteAudioCacheSizeMb: Int
        get() = prefs.getInt("remote_audio_cache_size_mb", 2048).coerceAtLeast(0)
        set(value) = prefs.edit { putInt("remote_audio_cache_size_mb", value.coerceAtLeast(0)) }

    /** Opt-in: allow remote track prefetch on metered mobile networks or Data Saver. */
    var allowPrefetchOnMetered: Boolean
        get() = prefs.getBoolean("allow_prefetch_on_metered", false)
        set(value) = prefs.edit { putBoolean("allow_prefetch_on_metered", value) }

    var isSleepTimerFadeOutEnabled: Boolean
        get() = prefs.getBoolean("sleep_timer_fade_out", true)
        set(value) = prefs.edit { putBoolean("sleep_timer_fade_out", value) }

    var isNothingGlyphEnabled: Boolean
        get() = prefs.getBoolean("nothing_glyph_enabled", false)
        set(value) = prefs.edit { putBoolean("nothing_glyph_enabled", value) }

    var nothingGlyphMode: Int
        get() = prefs.getInt("nothing_glyph_mode", 0).coerceIn(0, 1)
        set(value) = prefs.edit { putInt("nothing_glyph_mode", value.coerceIn(0, 1)) }

    fun getPlaylistShuffle(playlistId: Long): Boolean {
        return prefs.getBoolean("shuffle_playlist_$playlistId", false)
    }

    fun setPlaylistShuffle(playlistId: Long, value: Boolean) {
        prefs.edit { putBoolean("shuffle_playlist_$playlistId", value) }
    }
}
