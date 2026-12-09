package dev.azagra.music.core

import dev.azagra.music.audio.OutputRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerPolicyAndScrobbleTest {

    @Test
    fun powerPolicy_visualizerOnlyRunsWhenUiForegroundAndScreenUnlocked() {
        val foreground = PowerPolicyState(
            isScreenInteractive = true,
            isKeyguardLocked = false,
            isUiForeground = true,
        )
        assertTrue(foreground.canRunVisualizer(hasRecordAudioPermission = true, visualizerSettingEnabled = true, isPlaying = true))
        assertFalse(foreground.canRunVisualizer(hasRecordAudioPermission = false, visualizerSettingEnabled = true, isPlaying = true))
        assertFalse(foreground.canRunVisualizer(hasRecordAudioPermission = true, visualizerSettingEnabled = false, isPlaying = true))
        assertFalse(foreground.canRunVisualizer(hasRecordAudioPermission = true, visualizerSettingEnabled = true, isPlaying = false))

        assertFalse(foreground.copy(isUiForeground = false).canRunVisualizer(true, true, true))
        assertFalse(foreground.copy(isScreenInteractive = false).canRunVisualizer(true, true, true))
        assertFalse(foreground.copy(isKeyguardLocked = true).canRunVisualizer(true, true, true))
    }

    @Test
    fun powerPolicy_widgetIntervalAdaptsToScreenKeyguardCarAndPowerSave() {
        val active = PowerPolicyState(isScreenInteractive = true, isKeyguardLocked = false, outputRoute = OutputRoute.BLUETOOTH)
        assertEquals(1_000L, active.widgetUpdateIntervalMs(widgetPowerSaveMode = false))
        assertEquals(5_000L, active.widgetUpdateIntervalMs(widgetPowerSaveMode = true))
        assertEquals(5_000L, active.copy(isPowerSaveMode = true).widgetUpdateIntervalMs(widgetPowerSaveMode = false))

        assertEquals(0L, active.copy(isScreenInteractive = false).widgetUpdateIntervalMs(false))
        assertEquals(0L, active.copy(isKeyguardLocked = true).widgetUpdateIntervalMs(false))
        assertEquals(0L, active.copy(outputRoute = OutputRoute.CAR_ANDROID_AUTO).widgetUpdateIntervalMs(false))
    }

    @Test
    fun powerPolicy_backgroundAnalysisRespectsCarThermalBatteryAndManualOverride() {
        val ideal = PowerPolicyState(
            outputRoute = OutputRoute.SPEAKER_OR_WIRED,
            isPowerSaveMode = false,
            thermalStatus = PowerPolicyState.THERMAL_NONE,
            isCharging = true,
            batteryPercent = 80,
        )
        assertTrue(ideal.canRunBackgroundAnalysis(onlyChargingSetting = true, isPlaying = false))

        // Blocked while playing in car mode
        assertFalse(ideal.copy(outputRoute = OutputRoute.CAR_ANDROID_AUTO).canRunBackgroundAnalysis(false, isPlaying = true))
        // Blocked when thermal >= MODERATE
        assertFalse(ideal.copy(thermalStatus = PowerPolicyState.THERMAL_MODERATE).canRunBackgroundAnalysis(false, isPlaying = false))
        // Blocked in power save mode
        assertFalse(ideal.copy(isPowerSaveMode = true).canRunBackgroundAnalysis(false, isPlaying = false))
        // Blocked when battery < 20% unplugged
        assertFalse(ideal.copy(isCharging = false, batteryPercent = 15).canRunBackgroundAnalysis(false, isPlaying = false))
        // Allowed when unplugged >= 20% and charging-only disabled
        assertTrue(ideal.copy(isCharging = false, batteryPercent = 50).canRunBackgroundAnalysis(onlyChargingSetting = false, isPlaying = false))
        // Manual override always works
        assertTrue(
            ideal.copy(isPowerSaveMode = true, thermalStatus = PowerPolicyState.THERMAL_MODERATE, isCharging = false, batteryPercent = 10)
                .canRunBackgroundAnalysis(onlyChargingSetting = true, isPlaying = true, manualOverride = true)
        )
    }

    @Test
    fun scrobbleTimeTracker_accumulatesAcrossPauseResumeAndSeekMonotonically() {
        var nowMs = 1_000L
        val tracker = ScrobbleTimeTracker(clockMs = { nowMs })

        // 200 s track -> scrobble threshold = 100 s (100_000 ms)
        tracker.onTrackStarted(songId = 42L, durationMs = 200_000L, isPlaying = true, epochSec = 1000L)
        assertEquals(100_000L, tracker.remainingUntilScrobbleMs())

        nowMs += 40_000L
        assertEquals(40_000L, tracker.currentAccumulatedPlayMs())
        assertEquals(60_000L, tracker.remainingUntilScrobbleMs())

        // Pause for 30 s — accumulated time must not advance while paused
        tracker.onPlaybackStateChanged(isPlaying = false)
        nowMs += 30_000L
        assertEquals(40_000L, tracker.currentAccumulatedPlayMs())

        // Resume and play 50 s + seek + play 10 s -> reaches 100 s
        tracker.onPlaybackStateChanged(isPlaying = true)
        nowMs += 50_000L
        tracker.onSeek(isPlaying = true)
        nowMs += 10_000L
        assertEquals(100_000L, tracker.currentAccumulatedPlayMs())
        assertEquals(0L, tracker.remainingUntilScrobbleMs())

        tracker.markScrobbled(42L)
        assertTrue(tracker.isScrobbledFor(42L))
        assertNull(tracker.remainingUntilScrobbleMs())
    }

    @Test
    fun scrobbleTimeTracker_capsThresholdAt4MinutesAndIgnoresShortTracks() {
        var nowMs = 0L
        val tracker = ScrobbleTimeTracker(clockMs = { nowMs })

        // Short 20 s track -> ineligible
        tracker.onTrackStarted(songId = 1L, durationMs = 20_000L, isPlaying = true)
        assertNull(tracker.remainingUntilScrobbleMs())

        // Long 12 min classical movement -> threshold capped at 240_000 ms (4 min)
        tracker.onTrackStarted(songId = 2L, durationMs = 720_000L, isPlaying = true)
        assertEquals(240_000L, tracker.remainingUntilScrobbleMs())
        nowMs += 240_000L
        assertEquals(0L, tracker.remainingUntilScrobbleMs())
    }
}
