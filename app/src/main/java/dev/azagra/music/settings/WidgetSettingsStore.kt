package dev.azagra.music.settings
import androidx.core.content.edit

import android.content.SharedPreferences

/**
 * Domain store for Home Screen widget visual customization preferences.
 */
class WidgetSettingsStore(private val prefs: SharedPreferences) {

    var widgetUseSolidBackground: Boolean
        get() = prefs.getBoolean("widget_use_solid_background", false)
        set(value) = prefs.edit { putBoolean("widget_use_solid_background", value) }

    var widgetLightBackgroundColor: Int
        get() = prefs.getInt("widget_light_background_color", 0xFFFFFFFF.toInt())
        set(value) = prefs.edit { putInt("widget_light_background_color", value) }

    var widgetDarkBackgroundColor: Int
        get() = prefs.getInt("widget_dark_background_color", 0xFF1E1E24.toInt())
        set(value) = prefs.edit { putInt("widget_dark_background_color", value) }

    var widgetBackgroundDarkness: Float
        get() = prefs.getFloat("widget_background_darkness", 0.50f)
        set(value) = prefs.edit { putFloat("widget_background_darkness", value) }

    var widgetBackgroundBlur: Int
        get() = prefs.getInt("widget_background_blur", 50)
        set(value) = prefs.edit { putInt("widget_background_blur", value) }

    var widgetCircularCover: Boolean
        get() = prefs.getBoolean("widget_circular_cover", false)
        set(value) = prefs.edit { putBoolean("widget_circular_cover", value) }

    var widgetVinylCover: Boolean
        get() = prefs.getBoolean("widget_vinyl_cover", false)
        set(value) = prefs.edit { putBoolean("widget_vinyl_cover", value) }

    // ─── Material 3 Expressive Widget Settings ───

    /** 0 = Expressive (default), 1 = Classic */
    var widgetStyle: Int
        get() = prefs.getInt("widget_style", 0).coerceIn(0, 1)
        set(value) = prefs.edit { putInt("widget_style", value.coerceIn(0, 1)) }

    /** true = Circle in compact/2x2 size (default), false = Rounded square */
    var widgetSmallShapeCircle: Boolean
        get() = prefs.getBoolean("widget_small_shape_circle", true)
        set(value) = prefs.edit { putBoolean("widget_small_shape_circle", value) }

    /** 0 = System (Material You), 1 = Same as App, 2 = Custom */
    var widgetColorSource: Int
        get() = prefs.getInt("widget_color_source", 0).coerceIn(0, 2)
        set(value) = prefs.edit { putInt("widget_color_source", value.coerceIn(0, 2)) }

    /** 0 = System, 1 = Light, 2 = Dark */
    var widgetThemeMode: Int
        get() = prefs.getInt("widget_theme_mode", 0).coerceIn(0, 2)
        set(value) = prefs.edit { putInt("widget_theme_mode", value.coerceIn(0, 2)) }

    /** 0 = Normal, 1 = High contrast */
    var widgetContrast: Int
        get() = prefs.getInt("widget_contrast", 0).coerceIn(0, 1)
        set(value) = prefs.edit { putInt("widget_contrast", value.coerceIn(0, 1)) }

    /** 0 = Seed color, 1..6 = App predefined palettes */
    var widgetCustomPalette: Int
        get() = prefs.getInt("widget_custom_palette", 0).coerceIn(0, 6)
        set(value) = prefs.edit { putInt("widget_custom_palette", value.coerceIn(0, 6)) }

    /** ARGB seed color for Custom mode when widgetCustomPalette == 0 */
    var widgetSeedColor: Int
        get() = prefs.getInt("widget_seed_color", 0xFF386B52.toInt())
        set(value) = prefs.edit { putInt("widget_seed_color", value) }

    /** Optional manual role overrides (0 = automatic from palette) */
    var widgetOverrideContainerColor: Int
        get() = prefs.getInt("widget_override_container_color", 0)
        set(value) = prefs.edit { putInt("widget_override_container_color", value) }

    var widgetOverridePlayColor: Int
        get() = prefs.getInt("widget_override_play_color", 0)
        set(value) = prefs.edit { putInt("widget_override_play_color", value) }

    var widgetOverrideOutputColor: Int
        get() = prefs.getInt("widget_override_output_color", 0)
        set(value) = prefs.edit { putInt("widget_override_output_color", value) }

    var widgetOverrideAccentColor: Int
        get() = prefs.getInt("widget_override_accent_color", 0)
        set(value) = prefs.edit { putInt("widget_override_accent_color", value) }

    /** Container opacity in [0.60f, 1.0f] */
    var widgetContainerOpacity: Float
        get() = prefs.getFloat("widget_container_opacity", 1.0f).coerceIn(0.60f, 1.0f)
        set(value) = prefs.edit { putFloat("widget_container_opacity", value.coerceIn(0.60f, 1.0f)) }

    /** Expressive visibility toggles */
    var widgetShowTime: Boolean
        get() = prefs.getBoolean("widget_show_time", true)
        set(value) = prefs.edit { putBoolean("widget_show_time", value) }

    var widgetShowPlaylistButton: Boolean
        get() = prefs.getBoolean("widget_show_playlist_button", true)
        set(value) = prefs.edit { putBoolean("widget_show_playlist_button", value) }

    var widgetShowFavoriteButton: Boolean
        get() = prefs.getBoolean("widget_show_favorite_button", true)
        set(value) = prefs.edit { putBoolean("widget_show_favorite_button", value) }

    var widgetShowOutputBadge: Boolean
        get() = prefs.getBoolean("widget_show_output_badge", true)
        set(value) = prefs.edit { putBoolean("widget_show_output_badge", value) }

    var widgetPlayMorphOnPause: Boolean
        get() = prefs.getBoolean("widget_play_morph_on_pause", true)
        set(value) = prefs.edit { putBoolean("widget_play_morph_on_pause", value) }

    /** Power-saving widget refresh mode: updates every 5 s instead of 1 s while screen is on. */
    var widgetPowerSaveInterval: Boolean
        get() = prefs.getBoolean("widget_power_save_interval", false)
        set(value) = prefs.edit { putBoolean("widget_power_save_interval", value) }
}
