package dev.azagra.music.core

import android.content.Context
import dev.azagra.music.MusicApplication
import dev.azagra.music.ai.MusicAiEngine
import dev.azagra.music.data.MusicDatabase
import dev.azagra.music.library.LyricsStorageManager
import dev.azagra.music.library.MusicProvider
import dev.azagra.music.providers.ProvidersManager
import dev.azagra.music.security.CredentialVault
import dev.azagra.music.settings.AppearanceSettingsStore
import dev.azagra.music.settings.AudioSettingsStore
import dev.azagra.music.settings.LibrarySettingsStore
import dev.azagra.music.settings.ScrobbleSettingsStore
import dev.azagra.music.settings.WidgetSettingsStore
import dev.azagra.music.tools.PlaybackManager
import dev.azagra.music.tools.SettingsManager

/**
 * Lightweight application-scoped dependency container owned by [MusicApplication].
 *
 * Centralizes access to core repositories, domain settings stores, and playback coordinators
 * so UI screens, ViewModels, and services can progressively move off static `getInstance(...)`
 * lookups without introducing heavy DI framework overhead.
 */
class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext

    val settingsManager: SettingsManager by lazy { SettingsManager.getInstance(appContext) }
    val audioSettings: AudioSettingsStore get() = settingsManager.audio
    val appearanceSettings: AppearanceSettingsStore get() = settingsManager.appearance
    val librarySettings: LibrarySettingsStore get() = settingsManager.library
    val widgetSettings: WidgetSettingsStore get() = settingsManager.widgets
    val scrobbleSettings: ScrobbleSettingsStore get() = settingsManager.scrobble

    val playbackManager: PlaybackManager by lazy { PlaybackManager.getInstance(appContext) }
    val musicDatabase: MusicDatabase by lazy { MusicDatabase.getDatabase(appContext) }
    val providersManager: ProvidersManager by lazy { ProvidersManager.getInstance(appContext) }
    val credentialVault: CredentialVault by lazy { CredentialVault.getInstance(appContext) }
    val lyricsStorageManager: LyricsStorageManager by lazy { LyricsStorageManager.getInstance(appContext) }
    val musicAiEngine: MusicAiEngine by lazy { MusicAiEngine.getInstance(appContext) }
    val musicProvider: MusicProvider by lazy { MusicProvider(appContext) }

    companion object {
        @Volatile
        private var fallbackInstance: AppContainer? = null

        fun from(context: Context): AppContainer {
            val app = context.applicationContext as? MusicApplication
            if (app != null) return app.appContainer
            return fallbackInstance ?: synchronized(this) {
                fallbackInstance ?: AppContainer(context.applicationContext).also { fallbackInstance = it }
            }
        }
    }
}

val Context.appContainer: AppContainer
    get() = AppContainer.from(this)
