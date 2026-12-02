package dev.azagra.music.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.font.FontFamily
import dev.azagra.music.core.runSafeOrDefault
import dev.azagra.music.ui.theme.quicksand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Domain store for theming, blur, player visual customization, controls,
 * lyrics display, navigation layout, app icon, language, and typography.
 */
class AppearanceSettingsStore(
    private val appContext: Context,
    private val prefs: SharedPreferences,
) {
    private val _customTitleFlow = MutableStateFlow(prefs.getString("custom_title", "") ?: "")
    val customTitleFlow: StateFlow<String> = _customTitleFlow.asStateFlow()

    var customTitle: String
        get() = prefs.getString("custom_title", "") ?: ""
        set(value) {
            prefs.edit().putString("custom_title", value).apply()
            _customTitleFlow.value = value
        }

    var language: String
        get() = prefs.getString("language", "system") ?: "system"
        set(value) = prefs.edit().putString("language", value).apply()

    var appIcon: String
        get() = prefs.getString("app_icon", "default") ?: "default"
        set(value) = prefs.edit().putString("app_icon", value).apply()

    var optionsOrder: String
        get() = prefs.getString("options_order", "like,shuffle,repeat,crossfade,automix,timer,eq")
            ?: "like,shuffle,repeat,crossfade,automix,timer,eq"
        set(value) = prefs.edit().putString("options_order", value).apply()

    // ─── Theme & Colors ───

    private val _themeMode = mutableIntStateOf(prefs.getInt("theme_mode", 0))
    var themeMode: Int
        get() = _themeMode.value
        set(value) {
            _themeMode.value = value
            prefs.edit().putInt("theme_mode", value).apply()
        }

    var forceDarkMode: Boolean
        get() = prefs.getBoolean("force_dark_mode", false)
        set(value) = prefs.edit().putBoolean("force_dark_mode", value).apply()

    var useCustomColors: Boolean
        get() = prefs.getBoolean("use_custom_colors", false)
        set(value) = prefs.edit().putBoolean("use_custom_colors", value).apply()

    var customColorPalette: Int
        get() = prefs.getInt("custom_color_palette", 0)
        set(value) = prefs.edit().putInt("custom_color_palette", value).apply()

    var useAmoledPitchBlack: Boolean
        get() = prefs.getBoolean("use_amoled_pitch_black", false)
        set(value) = prefs.edit().putBoolean("use_amoled_pitch_black", value).apply()

    private val _isPlayerGradientBackgroundEnabled =
        mutableStateOf(prefs.getBoolean("is_player_gradient_background_enabled", false))
    var isPlayerGradientBackgroundEnabled: Boolean
        get() = _isPlayerGradientBackgroundEnabled.value
        set(value) {
            _isPlayerGradientBackgroundEnabled.value = value
            prefs.edit().putBoolean("is_player_gradient_background_enabled", value).apply()
        }

    // ─── Blur ───

    private val _isBlurEnabled = mutableStateOf(prefs.getBoolean("is_blur_enabled", true))
    var isBlurEnabled: Boolean
        get() = _isBlurEnabled.value
        set(value) {
            _isBlurEnabled.value = value
            prefs.edit().putBoolean("is_blur_enabled", value).apply()
            if (value) {
                isBlurCinematicMode = true
                isBlurControlsEnabled = true
            }
        }

    private val _isBlurDarkMode = mutableStateOf(prefs.getBoolean("is_blur_dark_mode", true))
    var isBlurDarkMode: Boolean
        get() = _isBlurDarkMode.value
        set(value) {
            _isBlurDarkMode.value = value
            prefs.edit().putBoolean("is_blur_dark_mode", value).apply()
        }

    private val _isBlurLightMode = mutableStateOf(prefs.getBoolean("is_blur_light_mode", false))
    var isBlurLightMode: Boolean
        get() = _isBlurLightMode.value
        set(value) {
            _isBlurLightMode.value = value
            prefs.edit().putBoolean("is_blur_light_mode", value).apply()
        }

    private val _isBlurCinematicMode = mutableStateOf(prefs.getBoolean("is_blur_cinematic_mode", true))
    var isBlurCinematicMode: Boolean
        get() = _isBlurCinematicMode.value
        set(value) {
            _isBlurCinematicMode.value = value
            prefs.edit().putBoolean("is_blur_cinematic_mode", value).apply()
        }

    private val _isBlurControlsEnabled = mutableStateOf(prefs.getBoolean("is_blur_controls_enabled", true))
    var isBlurControlsEnabled: Boolean
        get() = _isBlurControlsEnabled.value
        set(value) {
            _isBlurControlsEnabled.value = value
            prefs.edit().putBoolean("is_blur_controls_enabled", value).apply()
        }

    // ─── Player UI, Controls & Gestures ───

    private val _isFullscreenModeEnabled = mutableStateOf(prefs.getBoolean("is_fullscreen_mode_enabled", false))
    var isFullscreenModeEnabled: Boolean
        get() = _isFullscreenModeEnabled.value
        set(value) {
            _isFullscreenModeEnabled.value = value
            prefs.edit().putBoolean("is_fullscreen_mode_enabled", value).apply()
        }

    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keep_screen_on", false)
        set(value) = prefs.edit().putBoolean("keep_screen_on", value).apply()

    var showSectionHeaders: Boolean
        get() = prefs.getBoolean("show_section_headers", true)
        set(value) = prefs.edit().putBoolean("show_section_headers", value).apply()

    var tracksViewStyle: Int
        get() = prefs.getInt("tracks_view_style", 0) // 0 = List, 1 = Grid
        set(value) = prefs.edit().putInt("tracks_view_style", value).apply()

    var albumViewStyle: Int
        get() = prefs.getInt("album_view_style", 0) // 0 = Grid, 1 = Carousel
        set(value) = prefs.edit().putInt("album_view_style", value).apply()

    var albumBrowseMode: Boolean
        get() = prefs.getBoolean("album_browse_mode", false) // false = Artists, true = Albums
        set(value) = prefs.edit().putBoolean("album_browse_mode", value).apply()

    var isSectionCustomizationEnabled: Boolean
        get() = prefs.getBoolean("section_customization_enabled", false)
        set(value) = prefs.edit().putBoolean("section_customization_enabled", value).apply()

    var isScrollToTopEnabled: Boolean
        get() = prefs.getBoolean("scroll_to_top_enabled", true)
        set(value) = prefs.edit().putBoolean("scroll_to_top_enabled", value).apply()

    var hiddenSectionTabs: Set<String>
        get() = prefs.getStringSet("hidden_section_tabs", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("hidden_section_tabs", value).apply()

    var defaultSectionTab: String
        get() = prefs.getString("default_section_tab", "") ?: ""
        set(value) = prefs.edit().putString("default_section_tab", value).apply()

    var isFullPlayerVisualizerEnabled: Boolean
        get() = prefs.getBoolean("is_full_player_visualizer_enabled", false)
        set(value) = prefs.edit().putBoolean("is_full_player_visualizer_enabled", value).apply()

    var isMiniPlayerVisualizerEnabled: Boolean
        get() = prefs.getBoolean("is_mini_player_visualizer_enabled", false)
        set(value) = prefs.edit().putBoolean("is_mini_player_visualizer_enabled", value).apply()

    var isCinematicPlayerEnabled: Boolean
        get() = prefs.getBoolean("is_cinematic_player_enabled", false)
        set(value) = prefs.edit().putBoolean("is_cinematic_player_enabled", value).apply()

    var isHapticVibrationEnabled: Boolean
        get() = prefs.getBoolean("is_haptic_vibration_enabled", true)
        set(value) = prefs.edit().putBoolean("is_haptic_vibration_enabled", value).apply()

    var isSongInfoEnabled: Boolean
        get() = prefs.getBoolean("is_song_info_enabled", false)
        set(value) = prefs.edit().putBoolean("is_song_info_enabled", value).apply()

    private val _isBitrateOnList = mutableStateOf(prefs.getBoolean("is_bitrate_on_list", true))
    var isBitrateOnList: Boolean
        get() = _isBitrateOnList.value
        set(value) {
            _isBitrateOnList.value = value
            prefs.edit().putBoolean("is_bitrate_on_list", value).apply()
        }

    private val _isBitrateOnPlayer = mutableStateOf(prefs.getBoolean("is_bitrate_on_player", true))
    var isBitrateOnPlayer: Boolean
        get() = _isBitrateOnPlayer.value
        set(value) {
            _isBitrateOnPlayer.value = value
            prefs.edit().putBoolean("is_bitrate_on_player", value).apply()
        }

    private val _isOptionsBarVisible = mutableStateOf(prefs.getBoolean("is_options_bar_visible", false))
    var isOptionsBarVisible: Boolean
        get() = _isOptionsBarVisible.value
        set(value) {
            _isOptionsBarVisible.value = value
            prefs.edit().putBoolean("is_options_bar_visible", value).apply()
        }

    private val _isMiniPlayerMinimized = mutableStateOf(prefs.getBoolean("is_mini_player_minimized", false))
    var isMiniPlayerMinimized: Boolean
        get() = _isMiniPlayerMinimized.value
        set(value) {
            _isMiniPlayerMinimized.value = value
            prefs.edit().putBoolean("is_mini_player_minimized", value).apply()
        }

    private val _isLyricsOnCoverEnabled = mutableStateOf(prefs.getBoolean("is_lyrics_on_cover_enabled", false))
    var isLyricsOnCoverEnabled: Boolean
        get() = _isLyricsOnCoverEnabled.value
        set(value) {
            _isLyricsOnCoverEnabled.value = value
            prefs.edit().putBoolean("is_lyrics_on_cover_enabled", value).apply()
        }

    private val _showCoverLyrics = mutableStateOf(prefs.getBoolean("show_cover_lyrics", false))
    var showCoverLyrics: Boolean
        get() = _showCoverLyrics.value
        set(value) {
            _showCoverLyrics.value = value
            prefs.edit().putBoolean("show_cover_lyrics", value).apply()
        }

    private val _lyricsTextAlignment = mutableIntStateOf(prefs.getInt("lyrics_text_alignment", 0))
    var lyricsTextAlignment: Int
        get() = _lyricsTextAlignment.value
        set(value) {
            _lyricsTextAlignment.value = value
            prefs.edit().putInt("lyrics_text_alignment", value).apply()
        }

    var lyricsSpeedIndex: Int
        get() = prefs.getInt("lyrics_speed_index", 0)
        set(value) = prefs.edit().putInt("lyrics_speed_index", value).apply()

    private val _isGesturesEnabled = mutableStateOf(prefs.getBoolean("is_gestures_enabled", false))
    var isGesturesEnabled: Boolean
        get() = _isGesturesEnabled.value
        set(value) {
            _isGesturesEnabled.value = value
            prefs.edit().putBoolean("is_gestures_enabled", value).apply()
        }

    var swipeUpAction: Int
        get() = prefs.getInt("swipe_up_action", 0)
        set(value) = prefs.edit().putInt("swipe_up_action", value).apply()

    private val _coverShape = mutableIntStateOf(prefs.getInt("cover_shape", 0))
    var coverShape: Int
        get() = _coverShape.value
        set(value) {
            _coverShape.value = value
            prefs.edit().putInt("cover_shape", value).apply()
        }

    private val _coverScale = mutableFloatStateOf(prefs.getFloat("cover_scale", 1.0f))
    var coverScale: Float
        get() = _coverScale.value
        set(value) {
            _coverScale.value = value
            prefs.edit().putFloat("cover_scale", value).apply()
        }

    private val _coverSpin = mutableStateOf(prefs.getBoolean("cover_spin", true))
    var coverSpin: Boolean
        get() = _coverSpin.value
        set(value) {
            _coverSpin.value = value
            prefs.edit().putBoolean("cover_spin", value).apply()
        }

    private val _coverVinylEffect = mutableStateOf(prefs.getBoolean("cover_vinyl_effect", false))
    var coverVinylEffect: Boolean
        get() = _coverVinylEffect.value
        set(value) {
            _coverVinylEffect.value = value
            prefs.edit().putBoolean("cover_vinyl_effect", value).apply()
        }

    private val _controlsIconStyle = mutableIntStateOf(prefs.getInt("controls_icon_style", 0))
    var controlsIconStyle: Int
        get() = _controlsIconStyle.value
        set(value) {
            _controlsIconStyle.value = value
            prefs.edit().putInt("controls_icon_style", value).apply()
        }

    private val _isControlsFilled = mutableStateOf(prefs.getBoolean("is_controls_filled", false))
    var isControlsFilled: Boolean
        get() = _isControlsFilled.value
        set(value) {
            _isControlsFilled.value = value
            prefs.edit().putBoolean("is_controls_filled", value).apply()
        }

    private val _useCustomControlsColor = mutableStateOf(prefs.getBoolean("use_custom_controls_color", false))
    var useCustomControlsColor: Boolean
        get() = _useCustomControlsColor.value
        set(value) {
            _useCustomControlsColor.value = value
            prefs.edit().putBoolean("use_custom_controls_color", value).apply()
        }

    private val _controlsColorPalette = mutableIntStateOf(prefs.getInt("controls_color_palette", 0))
    var controlsColorPalette: Int
        get() = _controlsColorPalette.value
        set(value) {
            _controlsColorPalette.value = value
            prefs.edit().putInt("controls_color_palette", value).apply()
        }

    private val _progressBarStyle = mutableIntStateOf(prefs.getInt("progress_bar_style", 0))
    var progressBarStyle: Int
        get() = _progressBarStyle.value
        set(value) {
            _progressBarStyle.value = value
            prefs.edit().putInt("progress_bar_style", value).apply()
        }

    private val _useQuickPlayer = mutableStateOf(prefs.getBoolean("use_quick_player", true))
    var useQuickPlayer: Boolean
        get() = _useQuickPlayer.value
        set(value) {
            _useQuickPlayer.value = value
            prefs.edit().putBoolean("use_quick_player", value).apply()
        }

    // ─── Typography & Custom Fonts ───

    private val _fontScale = mutableFloatStateOf(prefs.getFloat("font_scale", 1.0f))
    var fontScale: Float
        get() = _fontScale.floatValue
        set(value) {
            _fontScale.floatValue = value
            prefs.edit().putFloat("font_scale", value).apply()
        }

    private val _fontType = mutableStateOf(prefs.getString("font_type", "quicksand") ?: "quicksand")
    var fontType: String
        get() = _fontType.value
        set(value) {
            _fontType.value = value
            prefs.edit().putString("font_type", value).apply()
        }

    private val _customFontFileName = mutableStateOf(prefs.getString("custom_font_file_name", "") ?: "")
    var customFontFileName: String
        get() = _customFontFileName.value
        set(value) {
            _customFontFileName.value = value
            prefs.edit().putString("custom_font_file_name", value).apply()
        }

    private val fontCache = mutableMapOf<String, FontFamily>()

    fun getCustomFontsDir(): File {
        val dir = File(appContext.filesDir, "fonts")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun getImportedFonts(): List<File> {
        val dir = getCustomFontsDir()
        return dir.listFiles { file ->
            file.isFile && (file.extension.equals("ttf", ignoreCase = true) ||
                file.extension.equals("otf", ignoreCase = true) ||
                file.extension.equals("ttc", ignoreCase = true))
        }?.sortedBy { it.name.lowercase() } ?: emptyList()
    }

    fun deleteImportedFont(fileName: String): Boolean {
        val file = File(getCustomFontsDir(), fileName)
        val deleted = if (file.exists()) file.delete() else false
        fontCache.keys.removeAll { it.startsWith(fileName) }
        if (fontType == "custom" && customFontFileName == fileName) {
            fontType = "quicksand"
            customFontFileName = ""
        }
        return deleted
    }

    fun getFontFamilyForFile(file: File): FontFamily {
        val key = "${file.name}_${file.lastModified()}"
        return fontCache.getOrPut(key) {
            runSafeOrDefault("AppearanceSettingsStore", "loadCustomFont(${file.name})", quicksand) {
                val typeface = android.graphics.Typeface.createFromFile(file)
                if (typeface != null) FontFamily(typeface) else quicksand
            }
        }
    }

    fun resolveFontFamily(): FontFamily {
        return when (fontType) {
            "system" -> FontFamily.Default
            "sans_serif" -> FontFamily.SansSerif
            "serif" -> FontFamily.Serif
            "monospace" -> FontFamily.Monospace
            "cursive" -> FontFamily.Cursive
            "custom" -> {
                if (customFontFileName.isNotEmpty()) {
                    val fontFile = File(getCustomFontsDir(), customFontFileName)
                    if (fontFile.exists() && fontFile.canRead()) {
                        getFontFamilyForFile(fontFile)
                    } else {
                        quicksand
                    }
                } else {
                    quicksand
                }
            }
            else -> quicksand
        }
    }
}
