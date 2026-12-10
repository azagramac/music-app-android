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

    fun isSupportedDevice(): Boolean = Companion.isDeviceSupported()

    fun setSuppressed(suppressed: Boolean) = Unit

    fun setEnabled(enabled: Boolean) = Unit

    fun onTrackChanged(isPlaying: Boolean, mode: Int) = Unit

    fun onPlaybackPaused() = Unit

    fun release() = Unit

    companion object {
        const val MODE_TRACK_PROGRESS = 0
        const val MODE_SUBTLE_PULSE = 1
        const val MIN_BATTERY_PERCENT = 20
        const val FACE_DOWN_Z_THRESHOLD = -7.5f

        fun isDeviceSupported(): Boolean = false

        fun isFaceDown(zAxis: Float): Boolean = zAxis <= FACE_DOWN_Z_THRESHOLD

        fun shouldIlluminate(
            enabled: Boolean,
            suppressedByAndroidAuto: Boolean,
            isPlaying: Boolean,
            isFaceDown: Boolean = true,
            isPowerSaveMode: Boolean = false,
            batteryPercent: Int = 100,
        ): Boolean =
            enabled &&
                !suppressedByAndroidAuto &&
                isPlaying &&
                isFaceDown &&
                !isPowerSaveMode &&
                batteryPercent >= MIN_BATTERY_PERCENT
    }
}
