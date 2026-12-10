package dev.azagra.music.ui.audio

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure, JVM-testable audiophile math helpers for millimetric EQ curve & rotary dial interaction.
 * Zero Android/Compose UI dependencies so all quantization and coordinate transforms are unit-tested.
 */
object EqMathUtils {
    const val DEFAULT_STEP_DB = 0.1f
    const val DEFAULT_ZERO_SNAP_DB = 0.25f

    /**
     * Quantizes a raw gain value in dB to [stepDb] (default `0.1 dB`), clamping to `[minDb, maxDb]`
     * and applying a gentle snap to `0.0 dB` when within `±zeroSnapThresholdDb`.
     */
    fun quantizeGainDb(
        rawDb: Float,
        minDb: Float,
        maxDb: Float,
        stepDb: Float = DEFAULT_STEP_DB,
        zeroSnapThresholdDb: Float = DEFAULT_ZERO_SNAP_DB,
    ): Float {
        if (maxDb <= minDb) return minDb
        val clamped = rawDb.coerceIn(minDb, maxDb)
        if (zeroSnapThresholdDb > 0f && minDb < 0f && maxDb > 0f && abs(clamped) <= zeroSnapThresholdDb) {
            return 0f
        }
        val safeStep = stepDb.coerceAtLeast(0.01f)
        val quantized = (clamped / safeStep).roundToInt() * safeStep
        // Eliminate negative zero (-0.0f)
        val normalized = if (abs(quantized) < 1e-4f) 0f else quantized
        return normalized.coerceIn(minDb, maxDb)
    }

    /**
     * Formats a gain value in dB for compact display above each EQ band (`+3.0`, `-0.5`, `0.0`).
     */
    fun formatGainDb(gainDb: Float): String {
        val clean = if (abs(gainDb) < 0.05f) 0f else gainDb
        return when {
            clean > 0f -> String.format(Locale.US, "+%.1f", clean)
            clean < 0f -> String.format(Locale.US, "%.1f", clean)
            else -> "0.0"
        }
    }

    /**
     * Maps a vertical pixel coordinate `yPx` in `[topPx, bottomPx]` to gain in `[minDb, maxDb]`.
     * Top corresponds to `maxDb`, bottom corresponds to `minDb`.
     */
    fun yToGainDb(
        yPx: Float,
        topPx: Float,
        bottomPx: Float,
        minDb: Float,
        maxDb: Float,
    ): Float {
        val span = (bottomPx - topPx).coerceAtLeast(1f)
        val normalized = ((bottomPx - yPx) / span).coerceIn(0f, 1f)
        return minDb + normalized * (maxDb - minDb)
    }

    /**
     * Maps a gain value in `[minDb, maxDb]` to a vertical pixel coordinate in `[topPx, bottomPx]`.
     */
    fun gainDbToY(
        gainDb: Float,
        topPx: Float,
        bottomPx: Float,
        minDb: Float,
        maxDb: Float,
    ): Float {
        val dbSpan = (maxDb - minDb).coerceAtLeast(0.001f)
        val normalized = ((gainDb - minDb) / dbSpan).coerceIn(0f, 1f)
        return bottomPx - normalized * (bottomPx - topPx)
    }

    /**
     * Maps a horizontal pixel coordinate `xPx` to the nearest band index in `0 until bandCount`.
     */
    fun xToBandIndex(
        xPx: Float,
        leftPx: Float,
        rightPx: Float,
        bandCount: Int,
    ): Int {
        if (bandCount <= 1) return 0
        val span = (rightPx - leftPx).coerceAtLeast(1f)
        val normalized = ((xPx - leftPx) / span).coerceIn(0f, 1f)
        return (normalized * (bandCount - 1)).roundToInt().coerceIn(0, bandCount - 1)
    }

    /**
     * Quantizes a rotary dial fraction in `[0f, 1f]` with optional center snap (`0.5f`) for bipolar dials.
     */
    fun quantizeDialFraction(
        rawFraction: Float,
        steps: Int = 100,
        bipolarCenterSnap: Boolean = false,
        centerSnapThreshold: Float = 0.025f,
    ): Float {
        val clamped = rawFraction.coerceIn(0f, 1f)
        if (bipolarCenterSnap && abs(clamped - 0.5f) <= centerSnapThreshold) {
            return 0.5f
        }
        val safeSteps = steps.coerceAtLeast(1)
        return ((clamped * safeSteps).roundToInt().toFloat() / safeSteps.toFloat()).coerceIn(0f, 1f)
    }
}
