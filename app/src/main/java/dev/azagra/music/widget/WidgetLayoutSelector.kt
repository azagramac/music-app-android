package dev.azagra.music.widget

import android.util.SizeF

/**
 * Adaptive layout variants for the Material 3 Expressive Home Screen widget.
 */
enum class WidgetVariant {
    /** 4x2 wide card: equalizer, output, title/artist, large play, wavy progress, prev/next, playlist, favorite. */
    WIDE,

    /** 4x3 / 4x4 large card: WIDE layout enriched with rounded album artwork for the current track. */
    LARGE,

    /** 2x2 / 3x2 compact card: equalizer, output, title/artist, play, short wavy progress, prev/next. */
    SQUARE,

    /** Compact circular widget (when smallShapeIsCircle = true): equalizer, center play, curved arc progress with prev/next. */
    CIRCLE,

    /** 2x4 tall vertical card: equalizer + output, 2-line title/artist, full-width wavy progress + times, controls, secondary row. */
    TALL,

    /** 4x1 / 2x1 slim horizontal strip: play, title · artist, prev/next, optional thin progress bar. */
    STRIP,
}

/**
 * Pure, JVM-testable layout selector mapping available widget dimensions (in dp)
 * to the appropriate [WidgetVariant].
 */
object WidgetLayoutSelector {
    const val WIDE_MIN_WIDTH_DP = 240f
    const val LARGE_MIN_HEIGHT_DP = 210f
    const val STRIP_MAX_HEIGHT_DP = 110f
    const val TALL_MIN_ASPECT_RATIO = 1.4f
    const val CIRCLE_MAX_WIDTH_DP = 185f
    const val CIRCLE_MAX_HEIGHT_DP = 195f

    /**
     * Selects the best [WidgetVariant] for the given available space in dp.
     */
    fun select(
        widthDp: Float,
        heightDp: Float,
        smallShapeIsCircle: Boolean = true,
    ): WidgetVariant {
        val w = widthDp.coerceAtLeast(1f)
        val h = heightDp.coerceAtLeast(1f)

        // Slim horizontal strips (4x1, 3x1, 2x1)
        if (h < STRIP_MAX_HEIGHT_DP) {
            return WidgetVariant.STRIP
        }

        // Large wide layouts (4x3, 4x4, 5x3...) with album art
        if (w >= WIDE_MIN_WIDTH_DP && h >= LARGE_MIN_HEIGHT_DP) {
            return WidgetVariant.LARGE
        }

        // Wide layouts (4x2, 5x2...)
        if (w >= WIDE_MIN_WIDTH_DP) {
            return WidgetVariant.WIDE
        }

        // Tall vertical layouts (2x4, 2x3 with tall aspect ratio)
        if (h / w >= TALL_MIN_ASPECT_RATIO) {
            return WidgetVariant.TALL
        }

        // Compact square / circular layouts (2x2)
        if (smallShapeIsCircle && w <= CIRCLE_MAX_WIDTH_DP && h <= CIRCLE_MAX_HEIGHT_DP) {
            return WidgetVariant.CIRCLE
        }

        return WidgetVariant.SQUARE
    }

    /**
     * Canonical minimum-size anchor map used by `RemoteViews(Map<SizeF, RemoteViews>)` (API 31+).
     * Android picks the largest key whose width <= widgetWidth and height <= widgetHeight.
     */
    fun responsiveAnchors(smallShapeIsCircle: Boolean): List<Pair<SizeF, WidgetVariant>> {
        val smallVariant = if (smallShapeIsCircle) WidgetVariant.CIRCLE else WidgetVariant.SQUARE
        return listOf(
            SizeF(100f, 50f) to WidgetVariant.STRIP,
            SizeF(240f, 50f) to WidgetVariant.STRIP,
            SizeF(110f, 110f) to smallVariant,
            SizeF(185f, 110f) to WidgetVariant.SQUARE,
            SizeF(140f, 240f) to WidgetVariant.TALL,
            SizeF(240f, 110f) to WidgetVariant.WIDE,
            SizeF(240f, 210f) to WidgetVariant.LARGE,
        )
    }
}
