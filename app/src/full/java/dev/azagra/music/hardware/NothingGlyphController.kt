package dev.azagra.music.hardware

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphManager

/**
 * Optional Nothing OS Glyph Interface controller tailored for Nothing Phone (2) (`22111`)
 * and compatible Nothing models using `glyph-matrix-sdk-2.0.aar`.
 *
 * Flip-to-Glyph track-change cue:
 * - Illuminates briefly ONLY when a new track starts (never continuously).
 * - Requires the device to be resting face-down (one-shot gravity/accelerometer check).
 * - Automatically suppressed in Android Auto, in Battery Saver mode, or when battery < 20%.
 * - Safely degrades to a no-op on non-Nothing devices.
 */
class NothingGlyphController(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var glyphManager: GlyphManager? = null
    @Volatile private var isServiceConnected = false
    @Volatile private var isSessionOpen = false
    @Volatile private var isEnabled = false
    @Volatile private var isSuppressed = false

    private var activeSensorListener: SensorEventListener? = null
    private var sensorTimeoutRunnable: Runnable? = null
    private var autoTurnOffRunnable: Runnable? = null
    private var pendingCueMode: Int? = null
    private var pendingCueExpiresAtMs: Long = 0L

    fun isSupportedDevice(): Boolean = Companion.isDeviceSupported()

    @Synchronized
    fun setSuppressed(suppressed: Boolean) {
        isSuppressed = suppressed
        if (suppressed) {
            cancelPendingChecks()
            turnOffAndCloseSession()
        } else if (isEnabled && isSupportedDevice()) {
            ensureInitialized()
        }
    }

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        isEnabled = enabled
        if (!enabled) {
            cancelPendingChecks()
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
                    flushPendingCueIfValid()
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

    /**
     * Triggers a brief Glyph cue on track change if and only if:
     * - Glyph is enabled, supported, playing, and not in Android Auto
     * - Battery Saver is OFF and battery level >= 20%
     * - The phone is resting face-down (Flip to Glyph, verified via a single one-shot sensor read)
     */
    @Synchronized
    fun onTrackChanged(isPlaying: Boolean, mode: Int) {
        cancelPendingChecks()
        if (!isSupportedDevice()) return

        val powerSave = isPowerSaveMode()
        val battery = readBatteryPercent()
        if (!shouldIlluminate(
                enabled = isEnabled,
                suppressedByAndroidAuto = isSuppressed,
                isPlaying = isPlaying,
                isFaceDown = true, // checked via one-shot sensor below
                isPowerSaveMode = powerSave,
                batteryPercent = battery,
            )
        ) {
            turnOffAndCloseSession()
            return
        }

        ensureInitialized()
        checkFaceDownOneShot { faceDown ->
            if (!faceDown) return@checkFaceDownOneShot
            synchronized(this) {
                if (!shouldIlluminate(
                        enabled = isEnabled,
                        suppressedByAndroidAuto = isSuppressed,
                        isPlaying = true,
                        isFaceDown = true,
                        isPowerSaveMode = isPowerSaveMode(),
                        batteryPercent = readBatteryPercent(),
                    )
                ) {
                    turnOffAndCloseSession()
                    return@synchronized
                }
                if (isServiceConnected && glyphManager != null) {
                    playTrackChangeCue(mode)
                } else {
                    pendingCueMode = mode
                    pendingCueExpiresAtMs = System.currentTimeMillis() + PENDING_CUE_TTL_MS
                }
            }
        }
    }

    @Synchronized
    private fun flushPendingCueIfValid() {
        val mode = pendingCueMode ?: return
        val expired = System.currentTimeMillis() > pendingCueExpiresAtMs
        pendingCueMode = null
        pendingCueExpiresAtMs = 0L
        if (expired) return
        if (shouldIlluminate(
                enabled = isEnabled,
                suppressedByAndroidAuto = isSuppressed,
                isPlaying = true,
                isFaceDown = true,
                isPowerSaveMode = isPowerSaveMode(),
                batteryPercent = readBatteryPercent(),
            )
        ) {
            playTrackChangeCue(mode)
        }
    }

    private fun playTrackChangeCue(mode: Int) {
        val gm = glyphManager ?: return
        if (!isServiceConnected) return

        autoTurnOffRunnable?.let { mainHandler.removeCallbacks(it) }
        autoTurnOffRunnable = null

        val periodMs = if (mode == MODE_SUBTLE_PULSE) 900 else 1200
        val cycles = if (mode == MODE_SUBTLE_PULSE) 2 else 1
        val totalDurationMs = (periodMs * cycles).toLong() + 150L

        runCatching {
            if (!isSessionOpen) {
                gm.openSession()
                isSessionOpen = true
            }
            val cueFrame = gm.glyphFrameBuilder
                .buildChannelC()
                .buildPeriod(periodMs)
                .buildCycles(cycles)
                .build()
            gm.animate(cueFrame)

            val turnOffTask = Runnable {
                synchronized(this@NothingGlyphController) {
                    autoTurnOffRunnable = null
                    turnOffAndCloseSession()
                }
            }
            autoTurnOffRunnable = turnOffTask
            mainHandler.postDelayed(turnOffTask, totalDurationMs)
        }.onFailure {
            Log.d(TAG, "Glyph track-change cue failed: ${it.message}")
            turnOffAndCloseSession()
        }
    }

    private fun checkFaceDownOneShot(onResult: (Boolean) -> Unit) {
        val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensorManager == null || sensor == null) {
            onResult(false)
            return
        }

        var completed = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (completed) return
                completed = true
                synchronized(this@NothingGlyphController) {
                    sensorTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                    sensorTimeoutRunnable = null
                    activeSensorListener = null
                }
                runCatching { sensorManager.unregisterListener(this) }
                val zAxis = event.values.getOrNull(2) ?: 0f
                onResult(isFaceDown(zAxis))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val timeoutTask = Runnable {
            if (completed) return@Runnable
            completed = true
            synchronized(this@NothingGlyphController) {
                sensorTimeoutRunnable = null
                activeSensorListener = null
            }
            runCatching { sensorManager.unregisterListener(listener) }
            onResult(false)
        }

        activeSensorListener = listener
        sensorTimeoutRunnable = timeoutTask
        val registered = runCatching {
            sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_FASTEST)
        }.getOrDefault(false)

        if (!registered) {
            activeSensorListener = null
            sensorTimeoutRunnable = null
            onResult(false)
            return
        }
        mainHandler.postDelayed(timeoutTask, SENSOR_TIMEOUT_MS)
    }

    private fun isPowerSaveMode(): Boolean {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isPowerSaveMode == true
    }

    private fun readBatteryPercent(): Int {
        val bm = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val prop = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (prop in 0..100) return prop

        val intent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return -1
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        return if (level >= 0 && scale > 0) (level * 100) / scale else -1
    }

    private fun cancelPendingChecks() {
        pendingCueMode = null
        pendingCueExpiresAtMs = 0L
        sensorTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        sensorTimeoutRunnable = null
        activeSensorListener?.let { listener ->
            val sm = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            runCatching { sm?.unregisterListener(listener) }
        }
        activeSensorListener = null
        autoTurnOffRunnable?.let { mainHandler.removeCallbacks(it) }
        autoTurnOffRunnable = null
    }

    @Synchronized
    fun onPlaybackPaused() {
        cancelPendingChecks()
        turnOffAndCloseSession()
    }

    @Synchronized
    fun release() {
        cancelPendingChecks()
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
        private const val SENSOR_TIMEOUT_MS = 250L
        private const val PENDING_CUE_TTL_MS = 2_000L

        const val MODE_TRACK_PROGRESS = 0
        const val MODE_SUBTLE_PULSE = 1
        const val MIN_BATTERY_PERCENT = 20
        const val FACE_DOWN_Z_THRESHOLD = -7.5f

        fun isDeviceSupported(): Boolean = runCatching {
            Build.MANUFACTURER.equals("Nothing", ignoreCase = true) ||
                Common.is22111() || Common.is20111() || Common.is23111() ||
                Common.is23113() || Common.is24111()
        }.getOrDefault(false)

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
