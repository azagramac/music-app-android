package dev.azagra.music.core

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import dev.azagra.music.audio.OutputRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure immutable snapshot of device power, thermal, display, foreground, and network conditions.
 * All policy helper methods are pure and JVM-testable without Android dependencies.
 */
data class PowerPolicyState(
    val isScreenInteractive: Boolean = true,
    val isKeyguardLocked: Boolean = false,
    val isUiForeground: Boolean = false,
    val outputRoute: OutputRoute = OutputRoute.SPEAKER_OR_WIRED,
    val isPowerSaveMode: Boolean = false,
    val thermalStatus: Int = THERMAL_NONE,
    val isCharging: Boolean = false,
    val batteryPercent: Int = 100,
    val isMeteredNetwork: Boolean = false,
    val isDataSaverActive: Boolean = false,
) {
    fun canPrefetchRemoteAudio(allowOnMeteredSetting: Boolean): Boolean {
        if (isDataSaverActive && !allowOnMeteredSetting) return false
        if (isMeteredNetwork && !allowOnMeteredSetting) return false
        return true
    }
    /**
     * Single source of truth for whether the audio [android.media.audiofx.Visualizer] may run.
     */
    fun canRunVisualizer(
        hasRecordAudioPermission: Boolean,
        visualizerSettingEnabled: Boolean,
        isPlaying: Boolean,
    ): Boolean = isUiForeground &&
        isScreenInteractive &&
        !isKeyguardLocked &&
        hasRecordAudioPermission &&
        visualizerSettingEnabled &&
        isPlaying

    /**
     * Adaptive widget progress update interval in milliseconds.
     * Returns `0L` when periodic widget updates must be paused (screen off, keyguard locked, or car mode).
     */
    fun widgetUpdateIntervalMs(widgetPowerSaveMode: Boolean): Long {
        if (!isScreenInteractive || isKeyguardLocked || outputRoute == OutputRoute.CAR_ANDROID_AUTO) {
            return 0L
        }
        return if (widgetPowerSaveMode || isPowerSaveMode) WIDGET_INTERVAL_POWER_SAVE_MS else WIDGET_INTERVAL_NORMAL_MS
    }

    /**
     * Whether background loudness/quality analysis is allowed to run right now.
     * Explicit manual user requests (`manualOverride = true`) always remain allowed.
     */
    fun canRunBackgroundAnalysis(
        onlyChargingSetting: Boolean,
        isPlaying: Boolean,
        manualOverride: Boolean = false,
    ): Boolean {
        if (manualOverride) return true
        if (isPlaying && outputRoute == OutputRoute.CAR_ANDROID_AUTO) return false
        if (thermalStatus >= THERMAL_MODERATE) return false
        if (isPowerSaveMode) return false
        if (!isCharging && batteryPercent < MIN_BATTERY_PERCENT_UNPLUGGED) return false
        if (onlyChargingSetting && !isCharging) return false
        return true
    }

    companion object {
        const val THERMAL_NONE = 0
        const val THERMAL_MODERATE = 2 // PowerManager.THERMAL_STATUS_MODERATE
        const val MIN_BATTERY_PERCENT_UNPLUGGED = 20
        const val WIDGET_INTERVAL_NORMAL_MS = 1_000L
        const val WIDGET_INTERVAL_POWER_SAVE_MS = 5_000L
    }
}

/**
 * Application-wide reactive power & thermal policy ([StateFlow]).
 * Initialized once from [dev.azagra.music.MusicApplication.onCreate] and consumed by
 * `MusicService`, `PlaybackManager`, `PlaybackNotificationController`, and `AudioAnalysisManager`.
 */
object PowerPolicy {
    private val initialized = AtomicBoolean(false)
    private val _state = MutableStateFlow(PowerPolicyState())
    val state: StateFlow<PowerPolicyState> = _state.asStateFlow()

    fun initialize(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val powerManager = appContext.getSystemService(PowerManager::class.java)
        val keyguardManager = appContext.getSystemService(KeyguardManager::class.java)
        val connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)

        // Seed initial state
        val batteryIntent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val (charging, pct) = parseBatteryIntent(batteryIntent)

        _state.update {
            it.copy(
                isScreenInteractive = powerManager?.isInteractive ?: true,
                isKeyguardLocked = keyguardManager?.isKeyguardLocked ?: false,
                isPowerSaveMode = powerManager?.isPowerSaveMode ?: false,
                thermalStatus = runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0),
                isCharging = charging,
                batteryPercent = pct,
                isMeteredNetwork = runCatching { connectivityManager?.isActiveNetworkMetered ?: false }.getOrDefault(false),
                isDataSaverActive = runCatching {
                    connectivityManager?.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
                }.getOrDefault(false),
            )
        }

        // Screen, keyguard, power-save, and battery state receiver
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> _state.update {
                        it.copy(
                            isScreenInteractive = true,
                            isKeyguardLocked = keyguardManager?.isKeyguardLocked ?: false,
                        )
                    }
                    Intent.ACTION_SCREEN_OFF -> _state.update {
                        it.copy(
                            isScreenInteractive = false,
                            isKeyguardLocked = keyguardManager?.isKeyguardLocked ?: true,
                        )
                    }
                    Intent.ACTION_USER_PRESENT -> _state.update {
                        it.copy(
                            isScreenInteractive = powerManager?.isInteractive ?: true,
                            isKeyguardLocked = false,
                        )
                    }
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> _state.update {
                        it.copy(isPowerSaveMode = powerManager?.isPowerSaveMode ?: false)
                    }
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val (isChg, levelPct) = parseBatteryIntent(intent)
                        _state.update { it.copy(isCharging = isChg, batteryPercent = levelPct) }
                    }
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }

        // Thermal status listener (API 29+, minSdk is 33)
        runCatching {
            powerManager?.addThermalStatusListener { status ->
                _state.update { it.copy(thermalStatus = status) }
            }
        }

        // Metered network & Data Saver callback
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    val dataSaver = runCatching {
                        connectivityManager.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
                    }.getOrDefault(false)
                    _state.update { it.copy(isMeteredNetwork = metered, isDataSaverActive = dataSaver) }
                }

                override fun onLost(network: Network) {
                    _state.update {
                        it.copy(
                            isMeteredNetwork = runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(false),
                            isDataSaverActive = runCatching {
                                connectivityManager.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
                            }.getOrDefault(false),
                        )
                    }
                }
            })
        }
    }

    fun setUiForeground(foreground: Boolean) {
        _state.update {
            if (foreground) {
                it.copy(
                    isUiForeground = true,
                    isScreenInteractive = true,
                    isKeyguardLocked = false,
                )
            } else {
                it.copy(isUiForeground = false)
            }
        }
    }

    /**
     * Re-reads live screen interactive and keyguard lock states from system services to prevent
     * stale lock flags after AOD fingerprint or face unlocks where broadcast ordering varies.
     */
    fun refreshDisplayState(context: Context) {
        val appContext = context.applicationContext
        val powerManager = appContext.getSystemService(PowerManager::class.java)
        val keyguardManager = appContext.getSystemService(KeyguardManager::class.java)
        val interactive = powerManager?.isInteractive ?: true
        val locked = keyguardManager?.isKeyguardLocked ?: false
        _state.update {
            if (it.isScreenInteractive == interactive && it.isKeyguardLocked == locked) {
                it
            } else {
                it.copy(
                    isScreenInteractive = interactive,
                    isKeyguardLocked = locked,
                )
            }
        }
    }

    fun setOutputRoute(route: OutputRoute) {
        _state.update { it.copy(outputRoute = route) }
    }

    private fun parseBatteryIntent(intent: Intent?): Pair<Boolean, Int> {
        if (intent == null) return false to 100
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val pct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 100
        return charging to pct
    }
}
