package dev.azagra.music.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class WidgetProgressMathTest {

    @Test
    fun computeWavePhaseRad_isZeroWhenPaused() {
        assertEquals(0f, WidgetProgressRenderer.computeWavePhaseRad(1234L, isPlaying = false), 1e-6f)
        assertEquals(0f, WidgetProgressRenderer.computeWavePhaseRad(0L, isPlaying = false), 1e-6f)
    }

    @Test
    fun computeWavePhaseRad_advancesPerceptiblyOn350msTicksAndWraps() {
        val t0 = WidgetProgressRenderer.computeWavePhaseRad(0L, isPlaying = true)
        val t1 = WidgetProgressRenderer.computeWavePhaseRad(350L, isPlaying = true)
        val t2 = WidgetProgressRenderer.computeWavePhaseRad(700L, isPlaying = true)
        val wrapped = WidgetProgressRenderer.computeWavePhaseRad(2400L, isPlaying = true)

        assertEquals(0f, t0, 1e-5f)
        assertTrue("Expected phase to advance smoothly", t1 > t0 + 0.5f)
        assertTrue("Expected phase to advance further", t2 > t1 + 0.5f)
        assertNotEquals(t1, t2)
        assertEquals(0f, wrapped, 1e-5f)
        assertTrue(t2 < (2.0 * PI).toFloat())
    }

    @Test
    fun snapshotProgressFraction_clampsSafelyForZeroAndOverflowPositions() {
        val empty = WidgetPlaybackSnapshot(
            song = null,
            isPlaying = false,
            positionMs = 5_000L,
            durationMs = 0L,
            outputIconRes = 0,
        )
        assertEquals(0f, empty.progressFraction, 1e-6f)

        val mid = WidgetPlaybackSnapshot(
            song = null,
            isPlaying = true,
            positionMs = 90_000L,
            durationMs = 180_000L,
            outputIconRes = 0,
        )
        assertEquals(0.5f, mid.progressFraction, 1e-5f)

        val overflow = mid.copy(positionMs = 250_000L)
        assertEquals(1f, overflow.progressFraction, 1e-6f)
    }
}
