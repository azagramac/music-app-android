package dev.azagra.music.audio

import kotlin.math.min

/**
 * ReplayGain loudness normalization mode.
 */
enum class ReplayGainMode(val id: Int) {
    OFF(0),
    TRACK(1),
    ALBUM(2);

    companion object {
        fun fromId(id: Int): ReplayGainMode = entries.firstOrNull { it.id == id } ?: OFF
    }
}

/**
 * Pure ReplayGain gain & peak-limiting calculator.
 */
object ReplayGainCalculator {
    const val DEFAULT_TARGET_LUFS = -18.0
    const val DEFAULT_PEAK_CEILING_DBTP = -1.0
    const val MIN_GAIN_DB = -18.0
    const val MAX_GAIN_DB = 12.0

    /**
     * Computes the linear-stage gain in dB to apply in [HiResDspAudioProcessor] before EQ.
     *
     * - Returns `0.0` when [mode] is [ReplayGainMode.OFF] or when no loudness data exists.
     * - In [ReplayGainMode.ALBUM], uses [albumLoudnessLufs]/[albumTruePeakDbtp] and falls back
     *   to track values when album data is not yet available.
     * - When [preventClipping] is enabled and a true-peak value is available, caps the gain so
     *   `peakDbtp + gainDb <= peakCeilingDbtp` (default `-1.0 dBTP`).
     */
    fun computeGainDb(
        mode: ReplayGainMode,
        targetLufs: Double = DEFAULT_TARGET_LUFS,
        preventClipping: Boolean = true,
        peakCeilingDbtp: Double = DEFAULT_PEAK_CEILING_DBTP,
        trackLoudnessLufs: Double?,
        trackTruePeakDbtp: Double?,
        albumLoudnessLufs: Double? = null,
        albumTruePeakDbtp: Double? = null,
    ): Double {
        if (mode == ReplayGainMode.OFF) return 0.0

        val loudnessLufs = when (mode) {
            ReplayGainMode.ALBUM -> albumLoudnessLufs ?: trackLoudnessLufs
            ReplayGainMode.TRACK -> trackLoudnessLufs
            ReplayGainMode.OFF -> null
        } ?: return 0.0

        val peakDbtp = when (mode) {
            ReplayGainMode.ALBUM -> albumTruePeakDbtp ?: trackTruePeakDbtp
            ReplayGainMode.TRACK -> trackTruePeakDbtp
            ReplayGainMode.OFF -> null
        }

        if (!loudnessLufs.isFinite()) return 0.0

        val rawGainDb = (targetLufs - loudnessLufs).coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        if (!preventClipping || peakDbtp == null || !peakDbtp.isFinite()) {
            return rawGainDb
        }

        val maxAllowedGainDb = peakCeilingDbtp - peakDbtp
        return min(rawGainDb, maxAllowedGainDb)
    }
}
