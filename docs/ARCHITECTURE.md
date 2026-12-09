# Architecture Music

This document describes the overall architecture, package structure, state management, persistence layer, manifest components, dependency stack, and design decisions of **Music** (`v2.2.1`, `versionCode = 23`).

---

## 1. High-Level Layer Overview

```mermaid
flowchart TD
    subgraph UI["Presentation Layer (Jetpack Compose + Material 3 1.5.0)"]
        Activities["Activities (MainActivity, QuickPlayerActivity, Settings & Customization)"]
        Screens["Screens, Player, Lyrics & Bottom Sheets"]
        VM["MusicViewModel (Library & Filter State)"]
    end

    subgraph Domain["Domain, State & Settings"]
        PM["PlaybackManager (Playback State, Queue, Visualizer, Routing)"]
        Settings["SettingsManager Facade → 5 Domain Stores (dev.azagra.music.settings)"]
        Vault["CredentialVault (AES-256-GCM + Android Keystore + Biometrics)"]
        Safe["SafeExecution (runSafeCatching / runSafeUnit)"]
        AI["MusicAiEngine (100% On-Device Habit Learning)"]
    end

    subgraph Engine["Playback & Audio Pipeline"]
        Service["MusicService (Media3 MediaLibraryService + SupervisorJob)"]
        Audio["Media3 ExoPlayer 1.11.1 + NextLib FFmpeg + 64-bit DSP + DirectOutputAudioSink"]
        Glyph["NothingGlyphController (Optional Hardware)"]
    end

    subgraph Data["Data, Local Scanner & Remote Providers"]
        Room["MusicDatabase (Room 3, Schema v9: SongOverride, Playlist, PlaybackStats, AudioAnalysis)"]
        Local["MusicProvider + LibraryCache (RAM) + CueSheetParser + LyricsStorageManager"]
        Remote["ProvidersManager + Subsonic/Jellyfin/Ampache + OkHttpDataSource + SimpleCache (StableKey) + ScrobbleManager"]
    end

    Activities --> Screens
    Screens --> VM
    Screens --> PM
    VM --> Local
    VM --> Room
    VM --> Remote
    PM --> Service
    Service --> Audio
    Service --> Glyph
    Service --> Remote
    Service --> Settings
    Remote --> Vault
    Settings --> Vault
    Service -.-> Safe
    PM -.-> Safe
```

---

## 2. Package & Directory Layout

All application code resides under `app/src/main/java/dev/azagra/music/`:

```text
dev.azagra.music/
├── MusicApplication.kt             # Application entry point & Coil ImageLoaderFactory (AudioThumbnailFetcher)
├── ai/                             # 100% offline on-device habit learning & contextual mixes
│   ├── MusicAiEngine.kt
│   ├── model/AiModels.kt
│   └── storage/AiTelemetryStorage.kt
├── audio/                          # Media3 renderers, 64-bit Float DSP, Direct Output, Bluetooth & AudioFX
│   ├── AudioCodecInspector.kt
│   ├── BalanceAudioProcessor.kt
│   ├── BalanceEffect.kt
│   ├── BluetoothAudioInspector.kt
│   ├── DirectOutputAudioSink.kt
│   ├── DynamicsEffect.kt
│   ├── HiResDspAudioProcessor.kt
│   ├── LoudnessEffect.kt
│   ├── MusicRenderersFactory.kt
│   ├── OutputConfiguration.kt
│   ├── OutputConfigurationUtils.kt
│   ├── ParametricEqPresets.kt
│   └── ReverbEffect.kt
├── core/                           # Lightweight DI container, error-handling, app icon & changelog utilities
│   ├── AppContainer.kt
│   ├── AppIconManager.kt
│   ├── ChangelogManager.kt
│   └── SafeExecution.kt
├── data/                           # Room 3 SQLite database (v9), entities & DAOs (incl. AudioAnalysis)
│   └── MusicDatabase.kt
├── hardware/                       # Optional hardware integrations
│   └── NothingGlyphController.kt
├── library/                        # MediaStore scanner, CUE parser, metadata, covers, lyrics & playlist backups
│   ├── AudioThumbnailFetcher.kt
│   ├── CategoryCoverManager.kt
│   ├── CharsetUtils.kt
│   ├── CueSheetParser.kt
│   ├── ImageAnalyzer.kt
│   ├── LyricsStorageManager.kt
│   ├── MetadataManager.kt
│   ├── MusicProvider.kt
│   ├── PlaylistBackupManager.kt
│   ├── PlaylistCoverManager.kt
│   └── SongResolver.kt
├── playback/                       # MusicService delegates, reactive UI state, queue, persistence & adapter
│   ├── AndroidAutoBrowseDelegate.kt
│   ├── AudioRoutingController.kt
│   ├── MusicAudioPlayerAdapter.kt
│   ├── PlaybackNotificationController.kt
│   ├── PlaybackStateSaver.kt
│   ├── PlaybackUiState.kt
│   └── QueueManager.kt
├── providers/                      # Self-hosted streaming clients, shared OkHttp pool, SimpleCache & scrobbling
│   ├── AmpacheClient.kt
│   ├── JellyfinClient.kt
│   ├── ProvidersManager.kt
│   ├── RemoteAudioCacheManager.kt
│   ├── RemoteLibraryRepository.kt
│   ├── RemoteProviderConfig.kt
│   ├── ScrobbleManager.kt
│   ├── SharedHttpClient.kt
│   └── SubsonicClient.kt
├── security/                       # Optional AES-256-GCM credential vault, Keystore auto-unlock, biometrics & cleartext guard
│   ├── BiometricPromptHelper.kt
│   ├── CredentialCrypto.kt
│   ├── CredentialVault.kt
│   └── NetworkSecurityHelper.kt
├── settings/                       # Domain-scoped settings stores backing SettingsManager
│   ├── AppearanceSettingsStore.kt
│   ├── AudioSettingsStore.kt
│   ├── LibrarySettingsStore.kt
│   ├── ScrobbleSettingsStore.kt
│   └── WidgetSettingsStore.kt
├── tools/                          # Manifest entry points (service, widget, artwork) & core facades
│   ├── ArtworkContentProvider.kt
│   ├── MusicService.kt
│   ├── MusicWidgetProvider.kt
│   ├── PlaybackManager.kt
│   ├── SettingsManager.kt
│   └── Song.kt
└── ui/                             # Jetpack Compose + Material 3 Expressive presentation layer
    ├── activities/                 # Host & settings/customization Activities
    ├── components/                 # SharedComponents.kt & FastScrollbar.kt
    ├── data/                       # Album.kt (Album model + AlbumGrid / AlbumCard)
    ├── lyrics/                     # LyricsParser.kt & LyricsEditorSheet.kt
    ├── player/                     # PlayerComponents.kt, CoverLyricsView.kt & PlayerGradientBackground.kt
    ├── playlist/                   # PlaylistViews.kt
    ├── screens/                    # ResumeScreen.kt, DetailViews.kt, OnboardingScreen.kt, ai/, resume/
    ├── search/                     # SearchScreen.kt
    ├── sheets/                     # BottomSheets.kt, PlaylistDialogs.kt, EditPlaylistSheet.kt, EditCategoryCoversSheet.kt, UpdateChangelogSheet.kt
    ├── theme/                      # Color.kt, Theme.kt, Type.kt
    ├── utils/                      # Extensions.kt & Reorderable.kt
    └── viewmodels/                 # MusicViewModel.kt
```

---

## 3. Playback Flow & State Management

1. **Library Ingestion (`MusicViewModel` + `MusicProvider` + `RemoteLibraryRepository`)**:
   - Scans local `MediaStore` audio, applies custom SAF/folder filters, expands single-file `.cue` sheets via `CueSheetParser`, merges Room `SongOverride` edits, and filters hidden/short tracks (`LibrarySettingsStore`).
   - When a remote provider is active (`activeProviderKey`), loads cached remote catalog JSON immediately and refreshes asynchronously via `SubsonicClient`, `JellyfinClient`, or `AmpacheClient`.
2. **Playback Coordination (`PlaybackManager` ↔ `MusicService`)**:
   - `PlaybackManager` maintains the active queue, current track metadata, play/pause state, DSP/EQ configuration, visualizer waveform/FFT buffers, and sleep timer state.
   - `MusicService` (`MediaLibraryService`) owns the dual-ExoPlayer instances, `MediaLibrarySession` (Android Auto & system media controls), `AudioFocus`, Bluetooth/Car auto-resume, scrobbling hooks, and `NothingGlyphController`.
   - Service coroutines run under `SupervisorJob() + CoroutineExceptionHandler` so an isolated failure in a widget update, remote query, or Android Auto browse call cannot cancel sibling playback jobs.
3. **Lifecycle-Aware UI Collection**:
   - All Compose `StateFlow` collectors use `collectAsStateWithLifecycle()` so backgrounded UI or screen-off states stop unnecessary recompositions and visualizer updates.

---

## 4. Persistence & Domain Settings

### 4.1 Room 3 Database (`dev.azagra.music.data.MusicDatabase`)
- Database name: `music_database`, **schema version `8`** (`exportSchema = true`, auto-migrations `5 → 6 → 7 → 8`).
- **Entities**:
  - `SongOverride` (`song_overrides`) — non-destructive metadata/cover overrides.
  - `Playlist` (`playlists`) — user playlists.
  - `PlaylistSong` (`playlist_songs`) — ordered junction table (`position`, `CASCADE` delete).
  - `PlaybackStats` (`playback_stats`) — local play counts and timestamps.
- **DAOs**: `SongOverrideDao`, `PlaylistDao`, `PlaybackStatsDao`.

### 4.2 Domain Settings Stores (`dev.azagra.music.settings`)
`SettingsManager` is a thin delegation facade over **5 cohesive stores** sharing the `"music_settings"` `SharedPreferences` file (144 keys, 100% backwards-compatible):

| Store | Scope |
|---|---|
| `AudioSettingsStore` | Direct Output, 32-bit Float, Offload, Skip Silence, 64-bit Float EQ, Crossfeed, TPDF Dither, AudioFX, Crossfade, Auto-Resume, Remote Cache size, Nothing Glyph |
| `AppearanceSettingsStore` | Theme, AMOLED, Blur, Palettes, Cover/Controls/Progress styles, Cover Lyrics, Gestures, App Icon, Language, Custom Fonts |
| `LibrarySettingsStore` | Hidden songs/folders, short-track duration filter, per-section sort preferences, active provider, folder browser, stats, AI toggle, backup URIs, changelog version |
| `WidgetSettingsStore` | Home screen widget background mode, light/dark colors, blur, darkness, circular/vinyl covers |
| `ScrobbleSettingsStore` | Subsonic sync/broadcast toggles and encrypted ListenBrainz / Last.fm secrets backed by `CredentialVault` |

---

## 5. Android Manifest Components (`AndroidManifest.xml`)

| Type | Component | Exported | Purpose |
|---|---|---:|---|
| `application` | `.MusicApplication` | — | Coil `ImageLoader` (25% RAM / 64 MB disk cache + `AudioThumbnailFetcher`), per-app locales (`@xml/locales_config`), network security config |
| `activity` | `.ui.activities.MainActivity` | `true` | Primary `singleTask` host (`MAIN`, `APP_MUSIC`, `MEDIA_PLAY_FROM_SEARCH`, shortcuts) |
| `activity-alias` (×4) | `MainActivityDefault` / `Dynamic` / `MonoWhite` / `MonoBlack` | `true` | Runtime-switchable adaptive launcher icons (`AppIconManager`) |
| `activity` | `.ui.activities.QuickPlayerActivity` | `true` | Floating `singleInstance` preview player for `ACTION_VIEW` local/network audio and `.m3u8` streams |
| `activity` (×18) | `SettingsActivity`, `EqualizerActivity`, `AudioSettingsActivity`, `ProvidersActivity`, `FolderBrowserActivity`, `HiddenSongsActivity`, `LyricsActivity`, customization & info screens | `false` | Dedicated feature and customization screens |
| `service` | `.tools.MusicService` | `true` | Foreground `mediaPlayback` service (`MediaLibraryService`) with caller validation in `onConnect` |
| `receiver` | `MediaButtonReceiver` | `true` | Hardware & Bluetooth `MEDIA_BUTTON` routing |
| `receiver` | `.tools.MusicWidgetProvider` | `false` | Home screen widgets (`music_widget_layout`, `2x2`, `2x3`) |
| `provider` | `FileProvider` (`dev.azagra.music.fileprovider`) | `false` | Internal file sharing for audio and JSON backups |
| `provider` | `.tools.ArtworkContentProvider` (`dev.azagra.music.artwork`) | `true` | Read-only `384×384` JPEG cover provider for Android Auto |

---

## 6. Core Dependencies

All versions are centralized in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml).

### Runtime Libraries & SDKs

| Library / SDK | Version | Role | License |
|---|---|---|---|
| **[Jetpack Compose BOM](https://developer.android.com/develop/ui/compose/bom/bom-mapping)** | [`2026.11.01`](https://developer.android.com/develop/ui/compose/bom/bom-mapping) | Aligned Compose UI, Graphics, Animation & Icons | Apache 2.0 |
| **[Material 3 (Compose)](https://developer.android.com/jetpack/androidx/releases/compose-material3)** | [`1.5.0`](https://developer.android.com/jetpack/androidx/releases/compose-material3#1.5.0) | Material 3 Expressive components & edge-to-edge theming | Apache 2.0 |
| **[AndroidX Media3](https://developer.android.com/jetpack/androidx/releases/media3)** | [`1.11.1`](https://developer.android.com/jetpack/androidx/releases/media3#1.11.1) | ExoPlayer, HLS/RTSP/SmoothStreaming, MIDI, `SimpleCache`, `MediaLibraryService` | Apache 2.0 |
| **[NextLib Media3 Extensions](https://github.com/anilbeesetti/nextlib)** | [`1.11.1-0.16.0`](https://github.com/anilbeesetti/nextlib/releases) | Bundled `arm64-v8a` FFmpeg `FfmpegAudioRenderer` | GPL-3.0 / LGPL 2.1 |
| **[OkHttp](https://square.github.io/okhttp/)** | [`5.5.1`](https://github.com/square/okhttp/releases) | Shared HTTP/HTTPS pool (`SharedHttpClient`) for providers & scrobbling | Apache 2.0 |
| **[AndroidX Room 3](https://developer.android.com/jetpack/androidx/releases/room3)** | [`3.0.3`](https://developer.android.com/jetpack/androidx/releases/room3#3.0.3) | Local SQLite database (`music_database`, v9) | Apache 2.0 |
| **[Coil Compose](https://coil-kt.github.io/coil/)** | [`2.7.0`](https://github.com/coil-kt/coil/releases/tag/2.7.0) | Async image loading + custom `AudioThumbnailFetcher` | Apache 2.0 |
| **[Jaudiotagger](https://bitbucket.org/ijabz/jaudiotagger)** | [`3.0.1`](https://mvnrepository.com/artifact/net.jthink/jaudiotagger/3.0.1) | Embedded tag & cover reading/writing (FLAC, ID3, Vorbis, WAV, DSF, MP4) | LGPL 2.1 |
| **[Gson](https://github.com/google/gson)** | [`2.15.0`](https://github.com/google/gson/releases) | JSON serialization for caches, remote catalogs, lyrics, and backups | Apache 2.0 |
| **[AndroidX Biometric](https://developer.android.com/jetpack/androidx/releases/biometric)** | [`1.1.0`](https://developer.android.com/jetpack/androidx/releases/biometric#1.1.0) | `BiometricPrompt` + `CryptoObject` vault authentication | Apache 2.0 |
| **[AndroidX Core / Activity / Lifecycle / AppCompat / Media / DocumentFile](https://developer.android.com/jetpack/androidx/versions)** | `core-ktx 1.19.1` · `activity 1.13.0` · `lifecycle 2.11.0` · `appcompat 1.8.0` · `media 1.8.0` · `documentfile 1.1.0` | Edge-to-edge UI, `collectAsStateWithLifecycle()`, SAF folders, per-app locales & media buttons | Apache 2.0 |
| **[Desugar JDK Libs NIO](https://github.com/google/desugar_jdk_libs)** | [`2.1.5`](https://github.com/google/desugar_jdk_libs/releases/tag/2.1.5) | Core `java.time` / `java.nio` library desugaring | GPL-2.0 w/ CPE |
| **[Nothing Glyph Matrix SDK](https://github.com/Nothing-Developer-Programme/Glyph-Developer-Kit)** | `2.0` (`glyph-matrix-sdk-2.0.aar`) | Optional rear LED Glyph support on Nothing phones | Proprietary |

### Build Toolchain

| Tool / Plugin | Version | Role |
|---|---|---|
| **[Android Gradle Plugin (AGP)](https://developer.android.com/build/releases/gradle-plugin)** | [`9.5.0`](https://developer.android.com/build/releases/gradle-plugin) | Android build, R8 shrinking, Lint & Baseline Profiles |
| **[Kotlin](https://kotlinlang.org/docs/releases.html)** | [`2.4.21`](https://github.com/JetBrains/kotlin/releases) | 100% Kotlin codebase + Compose compiler plugin |
| **[KSP (Kotlin Symbol Processing)](https://github.com/google/ksp)** | [`2.3.13`](https://github.com/google/ksp/releases) | Annotation processing for Room 3 |
| **[Gradle Wrapper](https://gradle.org/releases/)** | [`9.8.2`](https://docs.gradle.org/9.8.2/release-notes.html) | Reproducible build runner |

---

## 7. Key Design Decisions & Planned Evolution

- **No silent failures (`SafeExecution`)**: All 35 `!!` operators and 44 empty `catch` blocks have been eliminated in favor of null-safe idioms and `runSafeCatching` / `runSafeUnit`, which always rethrow `CancellationException` and JVM `Error`s.
- **Deterministic single-ABI builds**: Targeting `arm64-v8a` with R8, resource shrinking, and ART Baseline Profiles keeps the bundled-FFmpeg APK around ~14 MB with fast cold starts.
- **Completed architectural milestones (`v2.1.0`)**:
  - **Phase 4**: Reorganized 16 pure classes out of `tools/` into `playback/`, `library/`, and `core/` while preserving manifest entry points.
  - **Phase 5**: Extracted `AndroidAutoBrowseDelegate`, `AudioRoutingController`, and `PlaybackNotificationController` from `MusicService`, introduced `AppContainer` DI, and added `@Immutable` `PlaybackUiState` (`StateFlow`).
- **Upcoming architectural roadmap (`v2.2.0`)**:
  - **Phase 6**: Consolidate secondary settings/customization Activities into Navigation Compose (keeping `MainActivity`, `QuickPlayerActivity`, and `EqualizerActivity` independent) and finish remaining Lint resource/a11y cleanups.
