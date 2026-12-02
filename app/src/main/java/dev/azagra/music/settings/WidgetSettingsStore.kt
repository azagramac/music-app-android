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
}
