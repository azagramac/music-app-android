package dev.azagra.music.hardware

import android.content.Context

/**
 * FOSS-flavor no-op stub for [NothingGlyphController].
 *
 * The `foss` distribution flavor excludes Nothing's proprietary `glyph-matrix-sdk-2.0.aar`
 * so the app builds 100% from free and open-source dependencies (e.g. for F-Droid).
 */
@Suppress("UNUSED_PARAMETER")
class NothingGlyphController(context: Context) {

    fun isSupportedDevice(): Boolean = false

    fun setSuppressed(suppressed: Boolean) = Unit

    fun setEnabled(enabled: Boolean) = Unit

    fun updatePlayback(isPlaying: Boolean, progressFraction: Float, mode: Int) = Unit

    fun onPlaybackPaused() = Unit

    fun release() = Unit

    companion object {
        const val MODE_TRACK_PROGRESS = 0
        const val MODE_SUBTLE_PULSE = 1

        fun shouldIlluminate(
            enabled: Boolean,
            suppressedByAndroidAuto: Boolean,
            isPlaying: Boolean,
        ): Boolean = enabled && !suppressedByAndroidAuto && isPlaying
    }
}
