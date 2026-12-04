package dev.azagra.music.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLayoutSelectorTest {

    @Test
    fun selectsWideFor4x2AndLargeFor4x3Or5x4() {
        assertEquals(WidgetVariant.WIDE, WidgetLayoutSelector.select(290f, 160f, smallShapeIsCircle = true))
        assertEquals(WidgetVariant.WIDE, WidgetLayoutSelector.select(340f, 140f, smallShapeIsCircle = true))
        assertEquals(WidgetVariant.LARGE, WidgetLayoutSelector.select(290f, 230f, smallShapeIsCircle = true))
        assertEquals(WidgetVariant.LARGE, WidgetLayoutSelector.select(360f, 340f, smallShapeIsCircle = false))
    }

    @Test
    fun selectsSquareFor3x2And3x3() {
        assertEquals(WidgetVariant.SQUARE, WidgetLayoutSelector.select(245f, 145f, smallShapeIsCircle = true))
        assertEquals(WidgetVariant.SQUARE, WidgetLayoutSelector.select(210f, 220f, smallShapeIsCircle = true))
    }

    @Test
    fun selectsStripFor4x1And2x1() {
        assertEquals(WidgetVariant.STRIP, WidgetLayoutSelector.select(290f, 70f, smallShapeIsCircle = true))
        assertEquals(WidgetVariant.STRIP, WidgetLayoutSelector.select(145f, 68f, smallShapeIsCircle = true))
        assertEquals(WidgetVariant.STRIP, WidgetLayoutSelector.select(280f, 95f, smallShapeIsCircle = false))
    }

    @Test
    fun selectsCircleOrSquareFor2x2BasedOnPreference() {
        assertEquals(WidgetVariant.CIRCLE, WidgetLayoutSelector.select(146f, 150f, smallShapeIsCircle = true))
        assertEquals(WidgetVariant.SQUARE, WidgetLayoutSelector.select(146f, 150f, smallShapeIsCircle = false))
        assertEquals(WidgetVariant.CIRCLE, WidgetLayoutSelector.select(120f, 120f, smallShapeIsCircle = true))
        assertEquals(WidgetVariant.SQUARE, WidgetLayoutSelector.select(120f, 120f, smallShapeIsCircle = false))
    }

    @Test
    fun narrowTallFallsBackToSquareWithoutTallVariant() {
        assertEquals(WidgetVariant.SQUARE, WidgetLayoutSelector.select(150f, 320f, smallShapeIsCircle = true))
        assertEquals(WidgetVariant.SQUARE, WidgetLayoutSelector.select(180f, 260f, smallShapeIsCircle = false))
    }

    @Test
    fun selectsSquareForMediumNonWideNonTall() {
        assertEquals(WidgetVariant.SQUARE, WidgetLayoutSelector.select(210f, 160f, smallShapeIsCircle = true))
    }

    @Test
    fun seedAndAppPalettesMeetWcagContrastMinimums() {
        val seeds = listOf(
            0xFF386B52.toInt(),
            0xFFB04B38.toInt(),
            0xFF2E6580.toInt(),
            0xFF6E568F.toInt(),
            0xFF7F5700.toInt(),
            0xFF141316.toInt(),
            0xFFFFFF00.toInt(), // Extreme bright yellow seed
            0xFF0000FF.toInt(), // Extreme saturated blue seed
        )

        for (seed in seeds) {
            for (isDark in listOf(false, true)) {
                for (highContrast in listOf(false, true)) {
                    val palette = WidgetColors.fromSeedColor(seed, isDark, highContrast)
                    val titleContrast = WidgetColors.contrastRatio(palette.onSurface, palette.container)
                    val subtitleContrast = WidgetColors.contrastRatio(palette.onSurfaceVariant, palette.container)
                    val playContrast = WidgetColors.contrastRatio(palette.onPlayContainer, palette.playContainer)
                    val outputContrast = WidgetColors.contrastRatio(palette.onOutputContainer, palette.outputContainer)
                    val accentContrast = WidgetColors.contrastRatio(palette.equalizerActive, palette.container)

                    assertTrue("Title contrast $titleContrast < 4.5", titleContrast >= 4.5)
                    assertTrue("Subtitle contrast $subtitleContrast < 4.5", subtitleContrast >= 4.5)
                    assertTrue("Play icon contrast $playContrast < 4.5", playContrast >= 4.5)
                    assertTrue("Output icon contrast $outputContrast < 3.0", outputContrast >= 3.0)
                    assertTrue("Accent contrast $accentContrast < 3.0", accentContrast >= 3.0)
                }
            }
        }
    }

    @Test
    fun manualRoleOverridesStillEnforceWcagContrast() {
        val base = WidgetColors.fromAppPaletteIndex(2, isDark = true)
        // Deliberately pick bright white container + yellow play button
        val overridden = WidgetColors.applyOverrides(
            base = base,
            containerOverride = 0xFFFFFFFF.toInt(),
            playOverride = 0xFFFFFF00.toInt(),
            outputOverride = 0xFF000000.toInt(),
            accentOverride = 0xFFEFEFEF.toInt(),
        )
        assertTrue(WidgetColors.contrastRatio(overridden.onSurface, overridden.container) >= 4.5)
        assertTrue(WidgetColors.contrastRatio(overridden.onPlayContainer, overridden.playContainer) >= 4.5)
        assertTrue(WidgetColors.contrastRatio(overridden.onOutputContainer, overridden.outputContainer) >= 3.0)
        assertTrue(WidgetColors.contrastRatio(overridden.equalizerActive, overridden.container) >= 3.0)
    }
}
