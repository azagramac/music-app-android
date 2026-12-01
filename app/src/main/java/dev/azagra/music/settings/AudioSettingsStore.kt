package dev.azagra.music.settings

import android.content.SharedPreferences

/**
 * Domain store for audio output, 64-bit Float DSP, EQ, playback behavior,
 * auto-resume, remote cache size, and Nothing Glyph settings.
 */
class AudioSettingsStore(private val prefs: SharedPreferences) {

    // ─── Output & Hi-Res Routing ───

    var enableHiFi: Boolean
        get() = prefs.getBoolean("enable_hifi", true)
        set(value) = prefs.edit().putBoolean("enable_hifi", value).apply()

    var is32BitFloatEnabled: Boolean
        get() = prefs.getBoolean("is_32bit_float_enabled", true)
        set(value) = prefs.edit().putBoolean("is_32bit_float_enabled", value).apply()

    var isExclusiveModeEnabled: Boolean
        get() = prefs.getBoolean("is_exclusive_mode_enabled", true)
        set(value) = prefs.edit().putBoolean("is_exclusive_mode_enabled", value).apply()

    var isOffloadEnabled: Boolean
        get() = prefs.getBoolean("is_offload_enabled", false)
        set(value) = prefs.edit().putBoolean("is_offload_enabled", value).apply()

    var isSkipSilenceEnabled: Boolean
        get() = prefs.getBoolean("is_skip_silence_enabled", false)
        set(value) = prefs.edit().putBoolean("is_skip_silence_enabled", value).apply()

    var isSmartOutputRoutingEnabled: Boolean
        get() = prefs.getBoolean("is_smart_output_routing_enabled", true)
        set(value) = prefs.edit().putBoolean("is_smart_output_routing_enabled", value).apply()

    var isAutoCarEqEnabled: Boolean
        get() = prefs.getBoolean("is_auto_car_eq_enabled", false)
        set(value) = prefs.edit().putBoolean("is_auto_car_eq_enabled", value).apply()

    var isRemoteRawLosslessEnabled: Boolean
        get() = prefs.getBoolean("is_remote_raw_lossless_enabled", true)
        set(value) = prefs.edit().putBoolean("is_remote_raw_lossless_enabled", value).apply()

    var preferredAudioDeviceId: Int
        get() = prefs.getInt("preferred_audio_device_id", -1)
        set(value) = prefs.edit().putInt("preferred_audio_device_id", value).apply()

    // ─── Internal 64-bit Float DSP & EQ ───

    var isFloatEqEnabled: Boolean
        get() = prefs.getBoolean("is_float_eq_enabled", false)
        set(value) = prefs.edit().putBoolean("is_float_eq_enabled", value).apply()

    var floatEqBandsCsv: String
        get() = prefs.getString("float_eq_bands_csv", "0,0,0,0,0,0,0,0,0,0") ?: "0,0,0,0,0,0,0,0,0,0"
        set(value) = prefs.edit().putString("float_eq_bands_csv", value).apply()

    var floatEqPresetId: String
        get() = prefs.getString("float_eq_preset_id", "flat") ?: "flat"
        set(value) = prefs.edit().putString("float_eq_preset_id", value).apply()

    var isFloatEqAutoPreamp: Boolean
        get() = prefs.getBoolean("is_float_eq_auto_preamp", true)
        set(value) = prefs.edit().putBoolean("is_float_eq_auto_preamp", value).apply()

    var crossfeedMode: Int
        get() = prefs.getInt("crossfeed_mode", 0)
        set(value) = prefs.edit().putInt("crossfeed_mode", value.coerceIn(0, 3)).apply()

    var isDitherEnabled: Boolean
        get() = prefs.getBoolean("is_dither_enabled", true)
        set(value) = prefs.edit().putBoolean("is_dither_enabled", value).apply()

    var isEqEnabled: Boolean
        get() = prefs.getBoolean("is_eq_enabled", false)
        set(value) = prefs.edit().putBoolean("is_eq_enabled", value).apply()

    var eqBandLevels: String
        get() = prefs.getString("eq_band_levels", "") ?: ""
        set(value) = prefs.edit().putString("eq_band_levels", value).apply()

    var activeEqPresetName: String
        get() = prefs.getString("active_eq_preset_name", "") ?: ""
        set(value) = prefs.edit().putString("active_eq_preset_name", value).apply()

    var lastEqPresetName: String
        get() = prefs.getString("last_eq_preset_name", "") ?: ""
        set(value) = prefs.edit().putString("last_eq_preset_name", value).apply()

    var lastEqBandLevels: String
        get() = prefs.getString("last_eq_band_levels", "") ?: ""
        set(value) = prefs.edit().putString("last_eq_band_levels", value).apply()

    var customEqPresetsJson: String
        get() = prefs.getString("custom_eq_presets", "[]") ?: "[]"
        set(value) = prefs.edit().putString("custom_eq_presets", value).apply()

    var isBassBoostEnabled: Boolean
        get() = prefs.getBoolean("is_bass_enabled", false)
        set(value) = prefs.edit().putBoolean("is_bass_enabled", value).apply()

    var bassBoostLevel: Int
        get() = prefs.getInt("bass_boost_level", 900)
        set(value) = prefs.edit().putInt("bass_boost_level", value).apply()

    var isSpatialAudioEnabled: Boolean
        get() = prefs.getBoolean("is_spatial_audio_enabled", false)
        set(value) = prefs.edit().putBoolean("is_spatial_audio_enabled", value).apply()

    var playbackSpeed: Float
        get() = prefs.getFloat("playback_speed", 1.0f)
        set(value) = prefs.edit().putFloat("playback_speed", value).apply()

    var playbackPitch: Float
        get() = prefs.getFloat("playback_pitch", 1.0f)
        set(value) = prefs.edit().putFloat("playback_pitch", value).apply()

    var isTuning432: Boolean
        get() = prefs.getBoolean("tuning_432", false)
        set(value) = prefs.edit().putBoolean("tuning_432", value).apply()

    var reverbPreset: Int
        get() = prefs.getInt("reverb_preset", 0)
        set(value) = prefs.edit().putInt("reverb_preset", value).apply()

    var balance: Float
        get() = prefs.getFloat("balance", 0.5f)
        set(value) = prefs.edit().putFloat("balance", value).apply()

    var dynamicsPreset: Int
        get() = prefs.getInt("dynamics_preset", 0)
        set(value) = prefs.edit().putInt("dynamics_preset", value).apply()

    var isLoudnessEnabled: Boolean
        get() = prefs.getBoolean("is_loudness_enabled", false)
        set(value) = prefs.edit().putBoolean("is_loudness_enabled", value).apply()

    var loudnessGain: Int
        get() = prefs.getInt("loudness_gain", 0)
        set(value) = prefs.edit().putInt("loudness_gain", value).apply()

    // ─── Playback Controls, Transitions & Hardware ───

    var isShuffle: Boolean
        get() = prefs.getBoolean("is_shuffle", false)
        set(value) = prefs.edit().putBoolean("is_shuffle", value).apply()

    var isCrossfade: Boolean
        get() = prefs.getBoolean("is_crossfade", false)
        set(value) = prefs.edit().putBoolean("is_crossfade", value).apply()

    var isCrossfadeCustomDuration: Boolean
        get() = prefs.getBoolean("is_crossfade_custom_duration", false)
        set(value) = prefs.edit().putBoolean("is_crossfade_custom_duration", value).apply()

    var crossfadeDurationSeconds: Int
        get() = prefs.getInt("crossfade_duration_seconds", 12)
        set(value) = prefs.edit().putInt("crossfade_duration_seconds", value).apply()

    var isAutomix: Boolean
        get() = prefs.getBoolean("is_automix", false)
        set(value) = prefs.edit().putBoolean("is_automix", value).apply()

    var repeatMode: Int
        get() = prefs.getInt("repeat_mode", 0) // 0: Off, 1: One, 2: All
        set(value) = prefs.edit().putInt("repeat_mode", value).apply()

    var seamlessLooping: Boolean
        get() = prefs.getBoolean("seamless_looping", true)
        set(value) = prefs.edit().putBoolean("seamless_looping", value).apply()

    var stopOnTaskRemoved: Boolean
        get() = prefs.getBoolean("stop_on_task_removed", false)
        set(value) = prefs.edit().putBoolean("stop_on_task_removed", value).apply()

    var isAutoResumeBluetoothEnabled: Boolean
        get() = prefs.getBoolean("auto_resume_bluetooth", false)
        set(value) = prefs.edit().putBoolean("auto_resume_bluetooth", value).apply()

    var isAutoResumeAndroidAutoEnabled: Boolean
        get() = prefs.getBoolean("auto_resume_android_auto", false)
        set(value) = prefs.edit().putBoolean("auto_resume_android_auto", value).apply()

    var autoResumeDelaySeconds: Int
        get() = prefs.getInt("auto_resume_delay_seconds", 2).coerceIn(0, 5)
        set(value) = prefs.edit().putInt("auto_resume_delay_seconds", value.coerceIn(0, 5)).apply()

    var remoteAudioCacheSizeMb: Int
        get() = prefs.getInt("remote_audio_cache_size_mb", 2048).coerceAtLeast(0)
        set(value) = prefs.edit().putInt("remote_audio_cache_size_mb", value.coerceAtLeast(0)).apply()

    var isSleepTimerFadeOutEnabled: Boolean
        get() = prefs.getBoolean("sleep_timer_fade_out", true)
        set(value) = prefs.edit().putBoolean("sleep_timer_fade_out", value).apply()

    var isNothingGlyphEnabled: Boolean
        get() = prefs.getBoolean("nothing_glyph_enabled", false)
        set(value) = prefs.edit().putBoolean("nothing_glyph_enabled", value).apply()

    var nothingGlyphMode: Int
        get() = prefs.getInt("nothing_glyph_mode", 0).coerceIn(0, 1)
        set(value) = prefs.edit().putInt("nothing_glyph_mode", value.coerceIn(0, 1)).apply()

    fun getPlaylistShuffle(playlistId: Long): Boolean {
        return prefs.getBoolean("shuffle_playlist_$playlistId", false)
    }

    fun setPlaylistShuffle(playlistId: Long, value: Boolean) {
        prefs.edit().putBoolean("shuffle_playlist_$playlistId", value).apply()
    }
}
