package dev.azagra.music.tools

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.text.font.FontFamily
import dev.azagra.music.settings.AppearanceSettingsStore
import dev.azagra.music.settings.AudioSettingsStore
import dev.azagra.music.settings.LibrarySettingsStore
import dev.azagra.music.settings.ScrobbleSettingsStore
import dev.azagra.music.settings.WidgetSettingsStore
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Facade over domain-specific settings stores sharing the `"music_settings"` [SharedPreferences]
 * file. New code can inject or reference [audio], [appearance], [library], [widgets], or [scrobble]
 * directly; existing callers continue using the delegated properties with zero migration risk.
 */
class SettingsManager(context: Context) {
    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val audio = AudioSettingsStore(prefs)
    val appearance = AppearanceSettingsStore(appContext, prefs)
    val library = LibrarySettingsStore(prefs)
    val widgets = WidgetSettingsStore(prefs)
    val scrobble = ScrobbleSettingsStore(appContext, prefs)

    // ─── Appearance & Typography ───

    val customTitleFlow: StateFlow<String> get() = appearance.customTitleFlow
    var customTitle: String by appearance::customTitle
    var language: String by appearance::language
    var appIcon: String by appearance::appIcon
    var optionsOrder: String by appearance::optionsOrder
    var themeMode: Int
        get() = appearance.themeMode
        set(value) {
            appearance.themeMode = value
            if (widgets.widgetColorSource == 1) MusicWidgetProvider.requestWidgetUpdate(appContext)
        }
    var forceDarkMode: Boolean by appearance::forceDarkMode
    var useCustomColors: Boolean
        get() = appearance.useCustomColors
        set(value) {
            appearance.useCustomColors = value
            if (widgets.widgetColorSource == 1) MusicWidgetProvider.requestWidgetUpdate(appContext)
        }
    var customColorPalette: Int
        get() = appearance.customColorPalette
        set(value) {
            appearance.customColorPalette = value
            if (widgets.widgetColorSource == 1) MusicWidgetProvider.requestWidgetUpdate(appContext)
        }
    var useAmoledPitchBlack: Boolean by appearance::useAmoledPitchBlack
    var isPlayerGradientBackgroundEnabled: Boolean by appearance::isPlayerGradientBackgroundEnabled
    var isBlurEnabled: Boolean by appearance::isBlurEnabled
    var isBlurDarkMode: Boolean by appearance::isBlurDarkMode
    var isBlurLightMode: Boolean by appearance::isBlurLightMode
    var isBlurCinematicMode: Boolean by appearance::isBlurCinematicMode
    var isBlurControlsEnabled: Boolean by appearance::isBlurControlsEnabled
    var isFullscreenModeEnabled: Boolean by appearance::isFullscreenModeEnabled
    var keepScreenOn: Boolean by appearance::keepScreenOn
    var showSectionHeaders: Boolean by appearance::showSectionHeaders
    var tracksViewStyle: Int by appearance::tracksViewStyle
    var albumViewStyle: Int by appearance::albumViewStyle
    var albumBrowseMode: Boolean by appearance::albumBrowseMode
    var isSectionCustomizationEnabled: Boolean by appearance::isSectionCustomizationEnabled
    var isScrollToTopEnabled: Boolean by appearance::isScrollToTopEnabled
    var hiddenSectionTabs: Set<String> by appearance::hiddenSectionTabs
    var defaultSectionTab: String by appearance::defaultSectionTab
    var isFullPlayerVisualizerEnabled: Boolean by appearance::isFullPlayerVisualizerEnabled
    var isMiniPlayerVisualizerEnabled: Boolean by appearance::isMiniPlayerVisualizerEnabled
    var isCinematicPlayerEnabled: Boolean by appearance::isCinematicPlayerEnabled
    var isHapticVibrationEnabled: Boolean by appearance::isHapticVibrationEnabled
    var isSongInfoEnabled: Boolean by appearance::isSongInfoEnabled
    var isBitrateOnList: Boolean by appearance::isBitrateOnList
    var isBitrateOnPlayer: Boolean by appearance::isBitrateOnPlayer
    var isOptionsBarVisible: Boolean by appearance::isOptionsBarVisible
    var isMiniPlayerMinimized: Boolean by appearance::isMiniPlayerMinimized
    var isLyricsOnCoverEnabled: Boolean by appearance::isLyricsOnCoverEnabled
    var showCoverLyrics: Boolean by appearance::showCoverLyrics
    var lyricsTextAlignment: Int by appearance::lyricsTextAlignment
    var lyricsSpeedIndex: Int by appearance::lyricsSpeedIndex
    var isGesturesEnabled: Boolean by appearance::isGesturesEnabled
    var swipeUpAction: Int by appearance::swipeUpAction
    var coverShape: Int by appearance::coverShape
    var coverScale: Float by appearance::coverScale
    var coverSpin: Boolean by appearance::coverSpin
    var coverVinylEffect: Boolean by appearance::coverVinylEffect
    var controlsIconStyle: Int by appearance::controlsIconStyle
    var isControlsFilled: Boolean by appearance::isControlsFilled
    var useCustomControlsColor: Boolean by appearance::useCustomControlsColor
    var controlsColorPalette: Int by appearance::controlsColorPalette
    var progressBarStyle: Int by appearance::progressBarStyle
    var useQuickPlayer: Boolean by appearance::useQuickPlayer
    var fontScale: Float by appearance::fontScale
    var fontType: String by appearance::fontType
    var customFontFileName: String by appearance::customFontFileName

    fun getCustomFontsDir(): File = appearance.getCustomFontsDir()
    fun getImportedFonts(): List<File> = appearance.getImportedFonts()
    fun deleteImportedFont(fileName: String): Boolean = appearance.deleteImportedFont(fileName)
    fun getFontFamilyForFile(file: File): FontFamily = appearance.getFontFamilyForFile(file)
    fun resolveFontFamily(): FontFamily = appearance.resolveFontFamily()

    // ─── Library, Filters, Sorting & Backup ───

    var isFirstRun: Boolean by library::isFirstRun
    var lastKnownVersionCode: Int by library::lastKnownVersionCode
    var lastKnownVersionName: String by library::lastKnownVersionName
    var hiddenFolders: Set<String> by library::hiddenFolders
    var hiddenSongIds: Set<String> by library::hiddenSongIds
    var hiddenSongPaths: Set<String> by library::hiddenSongPaths
    var isFilterDurationEnabled: Boolean by library::isFilterDurationEnabled
    var filterMinDurationSeconds: Int by library::filterMinDurationSeconds
    var showWhatsappAudio: Boolean by library::showWhatsappAudio
    var isSplitLocalDevicesEnabled: Boolean by library::isSplitLocalDevicesEnabled
    var activeProviderKey: String by library::activeProviderKey
    var musicFolderUri: String? by library::musicFolderUri
    var isInitialFolderScanPending: Boolean by library::isInitialFolderScanPending
    var showAllFoldersOnStart: Boolean by library::showAllFoldersOnStart
    var folderHierarchyMode: Boolean by library::folderHierarchyMode
    var sortOption: String by library::sortOption
    var defaultAlbumSortOption: String by library::defaultAlbumSortOption
    var defaultArtistSortOption: String by library::defaultArtistSortOption
    var defaultPlaylistSortOption: String by library::defaultPlaylistSortOption
    var isSortAscending: Boolean by library::isSortAscending
    var isCaseSensitiveSort: Boolean by library::isCaseSensitiveSort
    var lastPlayedSongId: Long by library::lastPlayedSongId
    var lastCategory: String by library::lastCategory
    var activeCategory: String by library::activeCategory
    var dailyListeningTime: Long by library::dailyListeningTime
    var lastStatsResetTimestamp: Long by library::lastStatsResetTimestamp
    var showBackupWarning: Boolean by library::showBackupWarning
    var isAutoSyncBackupEnabled: Boolean by library::isAutoSyncBackupEnabled
    var autoSyncBackupUri: String? by library::autoSyncBackupUri
    var showAiSection: Boolean by library::showAiSection

    fun hideSong(song: Song) = library.hideSong(song)
    fun unhideSong(song: Song) = library.unhideSong(song)
    fun restoreAllHiddenSongs() = library.restoreAllHiddenSongs()
    fun isSongHidden(song: Song): Boolean = library.isSongHidden(song)
    fun isSongHidden(songId: Long, songPath: String = ""): Boolean = library.isSongHidden(songId, songPath)
    fun isSongFiltered(song: Song): Boolean = library.isSongFiltered(song)
    fun isSongFiltered(songId: Long, songPath: String = "", duration: Long = 0L): Boolean =
        library.isSongFiltered(songId, songPath, duration)
    fun getSortOption(key: String): String = library.getSortOption(key)
    fun setSortOption(key: String, option: String) = library.setSortOption(key, option)
    fun getIsSortAscending(key: String): Boolean = library.getIsSortAscending(key)
    fun setIsSortAscending(key: String, ascending: Boolean) = library.setIsSortAscending(key, ascending)
    fun getIsCaseSensitiveSort(key: String): Boolean = library.getIsCaseSensitiveSort(key)
    fun setIsCaseSensitiveSort(key: String, caseSensitive: Boolean) = library.setIsCaseSensitiveSort(key, caseSensitive)

    // ─── Audio, DSP, Playback & Hardware ───

    var enableHiFi: Boolean by audio::enableHiFi
    var hiResCriterion: Int by audio::hiResCriterion
    var is32BitFloatEnabled: Boolean by audio::is32BitFloatEnabled
    var isExclusiveModeEnabled: Boolean by audio::isExclusiveModeEnabled
    var isOffloadEnabled: Boolean by audio::isOffloadEnabled
    var isSkipSilenceEnabled: Boolean by audio::isSkipSilenceEnabled
    var isFloatEqEnabled: Boolean by audio::isFloatEqEnabled
    var floatEqBandsCsv: String by audio::floatEqBandsCsv
    var floatEqPresetId: String by audio::floatEqPresetId
    var isFloatEqAutoPreamp: Boolean by audio::isFloatEqAutoPreamp
    var crossfeedMode: Int by audio::crossfeedMode
    var isDitherEnabled: Boolean by audio::isDitherEnabled
    var lossyHeadroomDb: Float by audio::lossyHeadroomDb
    var replayGainMode: Int by audio::replayGainMode
    var replayGainTargetLufs: Float by audio::replayGainTargetLufs
    var replayGainPreventClipping: Boolean by audio::replayGainPreventClipping
    var replayGainAnalyzeOnlyCharging: Boolean by audio::replayGainAnalyzeOnlyCharging
    var isSmartOutputRoutingEnabled: Boolean by audio::isSmartOutputRoutingEnabled
    var isAutoCarEqEnabled: Boolean by audio::isAutoCarEqEnabled
    var isRemoteRawLosslessEnabled: Boolean by audio::isRemoteRawLosslessEnabled
    var preferredAudioDeviceId: Int by audio::preferredAudioDeviceId
    var stopOnTaskRemoved: Boolean by audio::stopOnTaskRemoved
    var isShuffle: Boolean by audio::isShuffle
    var isCrossfade: Boolean by audio::isCrossfade
    var isCrossfadeCustomDuration: Boolean by audio::isCrossfadeCustomDuration
    var crossfadeDurationSeconds: Int by audio::crossfadeDurationSeconds
    var isAutomix: Boolean by audio::isAutomix
    var repeatMode: Int by audio::repeatMode
    var seamlessLooping: Boolean by audio::seamlessLooping
    var isEqEnabled: Boolean by audio::isEqEnabled
    var eqBandLevels: String by audio::eqBandLevels
    var activeEqPresetName: String by audio::activeEqPresetName
    var lastEqPresetName: String by audio::lastEqPresetName
    var lastEqBandLevels: String by audio::lastEqBandLevels
    var customEqPresetsJson: String by audio::customEqPresetsJson
    var isBassBoostEnabled: Boolean by audio::isBassBoostEnabled
    var bassBoostLevel: Int by audio::bassBoostLevel
    var isSpatialAudioEnabled: Boolean by audio::isSpatialAudioEnabled
    var playbackSpeed: Float by audio::playbackSpeed
    var playbackPitch: Float by audio::playbackPitch
    var isTuning432: Boolean by audio::isTuning432
    var reverbPreset: Int by audio::reverbPreset
    var balance: Float by audio::balance
    var dynamicsPreset: Int by audio::dynamicsPreset
    var isLoudnessEnabled: Boolean by audio::isLoudnessEnabled
    var loudnessGain: Int by audio::loudnessGain
    var isAutoResumeBluetoothEnabled: Boolean by audio::isAutoResumeBluetoothEnabled
    var isAutoResumeAndroidAutoEnabled: Boolean by audio::isAutoResumeAndroidAutoEnabled
    var autoResumeDelaySeconds: Int by audio::autoResumeDelaySeconds
    var remoteAudioCacheSizeMb: Int by audio::remoteAudioCacheSizeMb
    var allowPrefetchOnMetered: Boolean by audio::allowPrefetchOnMetered
    var isSleepTimerFadeOutEnabled: Boolean by audio::isSleepTimerFadeOutEnabled
    var isNothingGlyphEnabled: Boolean by audio::isNothingGlyphEnabled
    var nothingGlyphMode: Int by audio::nothingGlyphMode

    fun getPlaylistShuffle(playlistId: Long): Boolean = audio.getPlaylistShuffle(playlistId)
    fun setPlaylistShuffle(playlistId: Long, value: Boolean) = audio.setPlaylistShuffle(playlistId, value)

    // ─── Widgets ───

    var widgetUseSolidBackground: Boolean by widgets::widgetUseSolidBackground
    var widgetLightBackgroundColor: Int by widgets::widgetLightBackgroundColor
    var widgetDarkBackgroundColor: Int by widgets::widgetDarkBackgroundColor
    var widgetBackgroundDarkness: Float by widgets::widgetBackgroundDarkness
    var widgetBackgroundBlur: Int by widgets::widgetBackgroundBlur
    var widgetCircularCover: Boolean by widgets::widgetCircularCover
    var widgetVinylCover: Boolean by widgets::widgetVinylCover
    var widgetStyle: Int by widgets::widgetStyle
    var widgetSmallShapeCircle: Boolean by widgets::widgetSmallShapeCircle
    var widgetColorSource: Int by widgets::widgetColorSource
    var widgetThemeMode: Int by widgets::widgetThemeMode
    var widgetContrast: Int by widgets::widgetContrast
    var widgetCustomPalette: Int by widgets::widgetCustomPalette
    var widgetSeedColor: Int by widgets::widgetSeedColor
    var widgetOverrideContainerColor: Int by widgets::widgetOverrideContainerColor
    var widgetOverridePlayColor: Int by widgets::widgetOverridePlayColor
    var widgetOverrideOutputColor: Int by widgets::widgetOverrideOutputColor
    var widgetOverrideAccentColor: Int by widgets::widgetOverrideAccentColor
    var widgetContainerOpacity: Float by widgets::widgetContainerOpacity
    var widgetShowTime: Boolean by widgets::widgetShowTime
    var widgetShowPlaylistButton: Boolean by widgets::widgetShowPlaylistButton
    var widgetShowFavoriteButton: Boolean by widgets::widgetShowFavoriteButton
    var widgetShowOutputBadge: Boolean by widgets::widgetShowOutputBadge
    var widgetPlayMorphOnPause: Boolean by widgets::widgetPlayMorphOnPause
    var widgetPowerSaveInterval: Boolean by widgets::widgetPowerSaveInterval

    // ─── Scrobbling & Remote Sync ───

    var isSubsonicSyncEnabled: Boolean by scrobble::isSubsonicSyncEnabled
    var isScrobbleBroadcastEnabled: Boolean by scrobble::isScrobbleBroadcastEnabled
    var listenBrainzToken: String by scrobble::listenBrainzToken
    var lastFmApiKey: String by scrobble::lastFmApiKey
    var lastFmApiSecret: String by scrobble::lastFmApiSecret
    var lastFmSessionKey: String by scrobble::lastFmSessionKey
    var lastFmUsername: String by scrobble::lastFmUsername

    fun migrateScrobbleSecretsToEncrypted() = scrobble.migrateScrobbleSecretsToEncrypted()
    fun migrateScrobbleSecretsToPlain() = scrobble.migrateScrobbleSecretsToPlain()

    companion object {
        const val PREFS_NAME = "music_settings"

        @Volatile
        private var INSTANCE: SettingsManager? = null

        fun getInstance(context: Context): SettingsManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SettingsManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
