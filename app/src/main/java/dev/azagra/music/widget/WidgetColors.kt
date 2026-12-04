package dev.azagra.music.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import androidx.core.content.ContextCompat
import dev.azagra.music.tools.SettingsManager
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

enum class WidgetColorSource(val id: Int) {
    SYSTEM(0),
    APP(1),
    CUSTOM(2);

    companion object {
        fun fromId(id: Int): WidgetColorSource = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

enum class WidgetThemeMode(val id: Int) {
    SYSTEM(0),
    LIGHT(1),
    DARK(2);

    companion object {
        fun fromId(id: Int): WidgetThemeMode = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

enum class WidgetContrast(val id: Int) {
    NORMAL(0),
    HIGH(1);

    companion object {
        fun fromId(id: Int): WidgetContrast = entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

/**
 * Resolved Material 3 Expressive color roles for the Home Screen widget.
 * Every text/icon pair is guaranteed to meet WCAG contrast minimums (4.5:1 text, 3.0:1 icons).
 */
data class WidgetPalette(
    val container: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val equalizerActive: Int,
    val equalizerPaused: Int,
    val playContainer: Int,
    val onPlayContainer: Int,
    val outputContainer: Int,
    val onOutputContainer: Int,
    val progressActive: Int,
    val progressTrack: Int,
    val controlIcon: Int,
    val favoriteActive: Int,
    val isDark: Boolean,
)

/**
 * Pure color math, WCAG contrast enforcement, Material 3 tonal seed generation,
 * and runtime palette resolution for the Expressive widget.
 */
object WidgetColors {
    const val MIN_TEXT_CONTRAST = 4.5
    const val MIN_ICON_CONTRAST = 3.0

    /**
     * Returns true when the XML layouts can rely purely on Android's native `@android:color/system_*`
     * resources so wallpaper and dark-mode changes update the widget without waking the app.
     */
    fun canUseNativeSystemTokens(settings: SettingsManager): Boolean {
        return WidgetColorSource.fromId(settings.widgetColorSource) == WidgetColorSource.SYSTEM &&
            WidgetThemeMode.fromId(settings.widgetThemeMode) == WidgetThemeMode.SYSTEM &&
            WidgetContrast.fromId(settings.widgetContrast) == WidgetContrast.NORMAL &&
            settings.widgetContainerOpacity >= 0.99f &&
            settings.widgetOverrideContainerColor == 0 &&
            settings.widgetOverridePlayColor == 0 &&
            settings.widgetOverrideOutputColor == 0 &&
            settings.widgetOverrideAccentColor == 0
    }

    fun resolveDarkMode(context: Context, settings: SettingsManager): Boolean {
        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return when (WidgetThemeMode.fromId(settings.widgetThemeMode)) {
            WidgetThemeMode.LIGHT -> false
            WidgetThemeMode.DARK -> true
            WidgetThemeMode.SYSTEM -> {
                if (WidgetColorSource.fromId(settings.widgetColorSource) == WidgetColorSource.APP) {
                    when (settings.themeMode) {
                        1 -> false
                        2 -> true
                        else -> systemDark
                    }
                } else {
                    systemDark
                }
            }
        }
    }

    fun resolve(context: Context, settings: SettingsManager): WidgetPalette {
        val isDark = resolveDarkMode(context, settings)
        val highContrast = WidgetContrast.fromId(settings.widgetContrast) == WidgetContrast.HIGH
        val source = WidgetColorSource.fromId(settings.widgetColorSource)

        val base = when (source) {
            WidgetColorSource.SYSTEM -> resolveSystemPalette(context, isDark, highContrast)
            WidgetColorSource.APP -> {
                if (settings.useCustomColors) {
                    fromAppPaletteIndex(settings.customColorPalette, isDark, highContrast)
                } else {
                    resolveSystemPalette(context, isDark, highContrast)
                }
            }
            WidgetColorSource.CUSTOM -> {
                val paletteIdx = settings.widgetCustomPalette
                if (paletteIdx in 1..6) {
                    fromAppPaletteIndex(paletteIdx, isDark, highContrast)
                } else {
                    fromSeedColor(settings.widgetSeedColor, isDark, highContrast)
                }
            }
        }

        val withOverrides = applyOverrides(
            base = base,
            containerOverride = settings.widgetOverrideContainerColor.takeIf { it != 0 },
            playOverride = settings.widgetOverridePlayColor.takeIf { it != 0 },
            outputOverride = settings.widgetOverrideOutputColor.takeIf { it != 0 },
            accentOverride = settings.widgetOverrideAccentColor.takeIf { it != 0 },
            highContrast = highContrast,
        )

        val opacity = settings.widgetContainerOpacity.coerceIn(0.60f, 1.0f)
        return if (opacity < 0.99f) {
            withOverrides.copy(container = withAlpha(withOverrides.container, opacity))
        } else {
            withOverrides
        }
    }

    private fun resolveSystemPalette(context: Context, isDark: Boolean, highContrast: Boolean): WidgetPalette {
        fun sys(resId: Int): Int = ContextCompat.getColor(context, resId)
        val container = if (isDark) {
            sys(android.R.color.system_neutral1_800)
        } else {
            sys(android.R.color.system_neutral1_100)
        }
        val onSurface = if (isDark) {
            sys(android.R.color.system_neutral1_50)
        } else {
            sys(android.R.color.system_neutral1_900)
        }
        val onSurfaceVariant = if (isDark) {
            sys(if (highContrast) android.R.color.system_neutral1_100 else android.R.color.system_neutral2_200)
        } else {
            sys(if (highContrast) android.R.color.system_neutral1_800 else android.R.color.system_neutral2_700)
        }
        val primary = if (isDark) {
            sys(android.R.color.system_accent1_200)
        } else {
            sys(android.R.color.system_accent1_600)
        }
        val playContainer = if (isDark) {
            sys(android.R.color.system_accent3_200)
        } else {
            sys(android.R.color.system_accent3_200)
        }
        val onPlayContainer = sys(android.R.color.system_accent3_900)
        val outputContainer = if (isDark) {
            sys(android.R.color.system_accent2_100)
        } else {
            sys(android.R.color.system_accent2_200)
        }
        val onOutputContainer = sys(android.R.color.system_accent2_900)

        return enforcePaletteContrast(
            container = container,
            onSurface = onSurface,
            onSurfaceVariant = onSurfaceVariant,
            accent = primary,
            playContainer = playContainer,
            onPlayContainer = onPlayContainer,
            outputContainer = outputContainer,
            onOutputContainer = onOutputContainer,
            isDark = isDark,
            highContrast = highContrast,
        )
    }

    /**
     * Resolves the same 6 palettes defined in `ui/theme/Theme.kt` outside Compose.
     */
    fun fromAppPaletteIndex(paletteIndex: Int, isDark: Boolean, highContrast: Boolean = false): WidgetPalette {
        val seed = when (paletteIndex) {
            1 -> 0xFFB04B38.toInt() // Sunset Peach
            2 -> 0xFF386B52.toInt() // Sage Green
            3 -> 0xFF2E6580.toInt() // Ocean Breeze
            4 -> 0xFF6E568F.toInt() // Lavender Mist
            5 -> 0xFF7F5700.toInt() // Warm Amber
            6 -> 0xFF141316.toInt() // Pure Black / Monochrome
            else -> 0xFF6650A4.toInt() // Default Material Purple
        }
        return fromSeedColor(seed, isDark, highContrast, monochrome = (paletteIndex == 6))
    }

    /**
     * Generates a complete Material 3 Expressive widget palette from any ARGB seed color
     * using pure HSL tonal derivation (zero external dependencies, JVM-testable).
     */
    fun fromSeedColor(
        seedColor: Int,
        isDark: Boolean,
        highContrast: Boolean = false,
        monochrome: Boolean = false,
    ): WidgetPalette {
        val hsl = rgbToHsl(seedColor)
        val baseHue = hsl[0]
        val baseSat = if (monochrome) 0f else hsl[1].coerceIn(0.25f, 0.78f)
        val neutralSat = if (monochrome) 0f else min(baseSat * 0.16f, 0.14f)
        val secondaryHue = (baseHue + 28f) % 360f
        val tertiaryHue = (baseHue + 62f) % 360f

        val container = if (isDark) {
            hslToRgb(baseHue, neutralSat, if (highContrast) 0.11f else 0.18f)
        } else {
            hslToRgb(baseHue, neutralSat, if (highContrast) 0.96f else 0.91f)
        }
        val onSurface = if (isDark) {
            hslToRgb(baseHue, neutralSat * 0.5f, if (highContrast) 0.98f else 0.92f)
        } else {
            hslToRgb(baseHue, neutralSat * 0.5f, if (highContrast) 0.05f else 0.12f)
        }
        val onSurfaceVariant = if (isDark) {
            hslToRgb(baseHue, neutralSat, if (highContrast) 0.85f else 0.76f)
        } else {
            hslToRgb(baseHue, neutralSat, if (highContrast) 0.22f else 0.34f)
        }
        val primary = if (isDark) {
            hslToRgb(baseHue, if (monochrome) 0f else (baseSat * 0.85f).coerceIn(0.35f, 0.75f), 0.78f)
        } else {
            hslToRgb(baseHue, if (monochrome) 0f else (baseSat * 0.90f).coerceIn(0.35f, 0.75f), 0.36f)
        }
        val playContainer = if (isDark) {
            hslToRgb(tertiaryHue, if (monochrome) 0f else 0.52f, 0.84f)
        } else {
            hslToRgb(tertiaryHue, if (monochrome) 0f else 0.55f, 0.86f)
        }
        val onPlayContainer = hslToRgb(tertiaryHue, if (monochrome) 0f else 0.45f, 0.14f)
        val outputContainer = if (isDark) {
            hslToRgb(secondaryHue, if (monochrome) 0f else 0.42f, 0.86f)
        } else {
            hslToRgb(secondaryHue, if (monochrome) 0f else 0.40f, 0.83f)
        }
        val onOutputContainer = hslToRgb(secondaryHue, if (monochrome) 0f else 0.40f, 0.15f)

        return enforcePaletteContrast(
            container = container,
            onSurface = onSurface,
            onSurfaceVariant = onSurfaceVariant,
            accent = primary,
            playContainer = playContainer,
            onPlayContainer = onPlayContainer,
            outputContainer = outputContainer,
            onOutputContainer = onOutputContainer,
            isDark = isDark,
            highContrast = highContrast,
        )
    }

    fun applyOverrides(
        base: WidgetPalette,
        containerOverride: Int? = null,
        playOverride: Int? = null,
        outputOverride: Int? = null,
        accentOverride: Int? = null,
        highContrast: Boolean = false,
    ): WidgetPalette {
        if (containerOverride == null && playOverride == null && outputOverride == null && accentOverride == null) {
            return base
        }
        val container = containerOverride ?: base.container
        val containerIsDark = relativeLuminance(container) < 0.30
        val playContainer = playOverride ?: base.playContainer
        val outputContainer = outputOverride ?: base.outputContainer
        val accent = accentOverride ?: base.equalizerActive

        return enforcePaletteContrast(
            container = container,
            onSurface = base.onSurface,
            onSurfaceVariant = base.onSurfaceVariant,
            accent = accent,
            playContainer = playContainer,
            onPlayContainer = base.onPlayContainer,
            outputContainer = outputContainer,
            onOutputContainer = base.onOutputContainer,
            isDark = containerIsDark,
            highContrast = highContrast,
        )
    }

    fun enforcePaletteContrast(
        container: Int,
        onSurface: Int,
        onSurfaceVariant: Int,
        accent: Int,
        playContainer: Int,
        onPlayContainer: Int,
        outputContainer: Int,
        onOutputContainer: Int,
        isDark: Boolean,
        highContrast: Boolean,
    ): WidgetPalette {
        val textTarget = if (highContrast) 7.0 else MIN_TEXT_CONTRAST
        val iconTarget = if (highContrast) 4.5 else MIN_ICON_CONTRAST

        val safeOnSurface = ensureContrast(onSurface, container, textTarget)
        val safeOnSurfaceVariant = ensureContrast(onSurfaceVariant, container, MIN_TEXT_CONTRAST)
        val safeAccent = ensureContrast(accent, container, iconTarget)
        val safeOnPlay = ensureContrast(onPlayContainer, playContainer, textTarget)
        val safeOnOutput = ensureContrast(onOutputContainer, outputContainer, iconTarget)
        val trackAlpha = if (highContrast) 0.42f else 0.28f

        return WidgetPalette(
            container = opaque(container),
            onSurface = safeOnSurface,
            onSurfaceVariant = safeOnSurfaceVariant,
            equalizerActive = safeAccent,
            equalizerPaused = withAlpha(safeOnSurfaceVariant, 0.42f),
            playContainer = opaque(playContainer),
            onPlayContainer = safeOnPlay,
            outputContainer = opaque(outputContainer),
            onOutputContainer = safeOnOutput,
            progressActive = safeOnSurface,
            progressTrack = withAlpha(safeOnSurfaceVariant, trackAlpha),
            controlIcon = safeOnSurface,
            favoriteActive = safeAccent,
            isDark = isDark,
        )
    }

    /**
     * Ensures [foreground] has at least [minRatio] WCAG 2.1 contrast against [background].
     * If it does not, iteratively adjusts lightness or falls back to high-contrast light/dark.
     */
    fun ensureContrast(foreground: Int, background: Int, minRatio: Double): Int {
        val bg = opaque(background)
        val fg = opaque(foreground)
        if (contrastRatio(fg, bg) >= minRatio) return fg

        val bgLum = relativeLuminance(bg)
        val goLighter = bgLum < 0.35
        val hsl = rgbToHsl(fg)

        var best = fg
        var bestRatio = contrastRatio(fg, bg)
        for (step in 1..20) {
            val l = if (goLighter) {
                (hsl[2] + (1f - hsl[2]) * (step / 20f)).coerceIn(0f, 1f)
            } else {
                (hsl[2] * (1f - step / 20f)).coerceIn(0f, 1f)
            }
            val candidate = hslToRgb(hsl[0], hsl[1], l)
            val ratio = contrastRatio(candidate, bg)
            if (ratio >= minRatio) return candidate
            if (ratio > bestRatio) {
                bestRatio = ratio
                best = candidate
            }
        }

        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF111114.toInt()
        return if (contrastRatio(white, bg) >= contrastRatio(black, bg)) white else black
    }

    /**
     * WCAG 2.1 contrast ratio in [1.0, 21.0]. Pure JVM math (no Android framework dependency).
     */
    fun contrastRatio(fg: Int, bg: Int): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun relativeLuminance(argb: Int): Double {
        fun linear(channel: Int): Double {
            val s = channel / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)
    }

    fun withAlpha(argb: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
        return (a shl 24) or (argb and 0x00FFFFFF)
    }

    private fun opaque(argb: Int): Int = argb or 0xFF000000.toInt()

    private fun rgbToHsl(argb: Int): FloatArray {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val d = maxC - minC
        val l = (maxC + minC) / 2f
        val s = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f))
        val h = when {
            d == 0f -> 0f
            maxC == r -> 60f * (((g - b) / d) % 6f)
            maxC == g -> 60f * (((b - r) / d) + 2f)
            else -> 60f * (((r - g) / d) + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    private fun hslToRgb(h: Float, s: Float, l: Float): Int {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).toInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).toInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
