package dev.azagra.music.hardware

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphManager

/**
 * Optional Nothing OS Glyph Interface controller tailored for Nothing Phone (2) (`22111`)
 * and compatible Nothing models using `glyph-matrix-sdk-2.0.aar`.
 *
 * Disabled by default; safely degrades to a no-op on non-Nothing devices or when OS
 * restricts background hardware access.
 */
class NothingGlyphController(context: Context) {
    private val appContext = context.applicationContext

    @Volatile private var glyphManager: GlyphManager? = null
    @Volatile private var isServiceConnected = false
    @Volatile private var isSessionOpen = false
    @Volatile private var isEnabled = false
    @Volatile private var isSuppressed = false

    private var lastPercent = -1
    private var lastUpdateAtMs = 0L

    fun isSupportedDevice(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return runCatching {
            Build.MANUFACTURER.equals("Nothing", ignoreCase = true) ||
                Common.is22111() || Common.is20111() || Common.is23111() ||
                Common.is23113() || Common.is24111()
        }.getOrDefault(false)
    }

    @Synchronized
    fun setSuppressed(suppressed: Boolean) {
        isSuppressed = suppressed
        lastPercent = -1
        lastUpdateAtMs = 0L
        if (suppressed) {
            turnOffAndCloseSession()
        } else if (isEnabled && isSupportedDevice()) {
            ensureInitialized()
        }
    }

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        isEnabled = enabled
        if (!enabled) {
            turnOffAndCloseSession()
            uninitService()
            return
        }
        if (isSuppressed || !isSupportedDevice()) return
        ensureInitialized()
    }

    private fun ensureInitialized() {
        if (glyphManager != null) return
        runCatching {
            val gm = GlyphManager.getInstance(appContext)
            gm.init(object : GlyphManager.Callback {
                override fun onServiceConnected(componentName: ComponentName?) {
                    isServiceConnected = true
                    runCatching {
                        val registered = when {
                            Common.is22111() -> gm.register(Glyph.DEVICE_22111)
                            Common.is20111() -> gm.register(Glyph.DEVICE_20111)
                            Common.is23111() -> gm.register(Glyph.DEVICE_23111)
                            Common.is23113() -> gm.register(Glyph.DEVICE_23113)
                            Common.is24111() -> gm.register(Glyph.DEVICE_24111)
                            else -> gm.register()
                        }
                        if (!registered) {
                            gm.register()
                        }
                    }
                }

                override fun onServiceDisconnected(componentName: ComponentName?) {
                    isServiceConnected = false
                    isSessionOpen = false
                }
            })
            glyphManager = gm
        }.onFailure {
            Log.d(TAG, "Glyph init unavailable: ${it.message}")
        }
    }

    @Synchronized
    fun updatePlayback(isPlaying: Boolean, progressFraction: Float, mode: Int) {
        if (!shouldIlluminate(isEnabled, isSuppressed, isPlaying) || !isSupportedDevice()) {
            if (isSuppressed || !isPlaying) {
                turnOffAndCloseSession()
            }
            return
        }
        ensureInitialized()
        val gm = glyphManager ?: return
        if (!isServiceConnected) return

        val now = System.currentTimeMillis()
        val percent = (progressFraction.coerceIn(0f, 1f) * 100f).toInt().coerceIn(0, 100)

        runCatching {
            if (!isSessionOpen) {
                gm.openSession()
                isSessionOpen = true
            }
            if (mode == MODE_SUBTLE_PULSE) {
                if (now - lastUpdateAtMs >= 2400L) {
                    val pulseFrame = gm.glyphFrameBuilder
                        .buildChannelC()
                        .buildPeriod(1800)
                        .buildCycles(1)
                        .build()
                    gm.animate(pulseFrame)
                    lastUpdateAtMs = now
                }
            } else {
                if (percent != lastPercent || now - lastUpdateAtMs >= 1000L) {
                    val cFrame = gm.glyphFrameBuilder
                        .buildChannelC()
                        .build()
                    gm.displayProgress(cFrame, percent)
                    lastPercent = percent
                    lastUpdateAtMs = now
                }
            }
        }.onFailure {
            Log.d(TAG, "Glyph update failed: ${it.message}")
        }
    }

    @Synchronized
    fun onPlaybackPaused() {
        turnOffAndCloseSession()
    }

    @Synchronized
    fun release() {
        turnOffAndCloseSession()
        uninitService()
    }

    private fun turnOffAndCloseSession() {
        val gm = glyphManager ?: return
        if (isServiceConnected) {
            runCatching { gm.turnOff() }
        }
        if (isSessionOpen) {
            runCatching { gm.closeSession() }
            isSessionOpen = false
        }
        lastPercent = -1
        lastUpdateAtMs = 0L
    }

    private fun uninitService() {
        runCatching {
            glyphManager?.unInit()
        }
        glyphManager = null
        isServiceConnected = false
        isSessionOpen = false
    }

    companion object {
        private const val TAG = "NothingGlyphController"
        const val MODE_TRACK_PROGRESS = 0
        const val MODE_SUBTLE_PULSE = 1

        fun shouldIlluminate(
            enabled: Boolean,
            suppressedByAndroidAuto: Boolean,
            isPlaying: Boolean,
        ): Boolean = enabled && !suppressedByAndroidAuto && isPlaying
    }
}
