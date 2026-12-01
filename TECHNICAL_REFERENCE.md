# Music (`dev.azagra.music`) — Technical & Architecture Reference

This document provides a complete architectural and module-level reference for **Music** (`v2.0.3`, `versionCode = 19`), covering all **112 main Kotlin source files**, Android manifest components, audio/DSP signal pipeline, security vault, domain settings stores, Room database schema, remote streaming/scrobbling clients, Jetpack Compose UI layers, Gradle/CI tasks, and the **12 JVM unit test suites (47 tests)**.

---

## 1. High-Level Architecture & Audio Signal Pipeline

```mermaid
flowchart TD
    subgraph Sources["Audio & Library Sources"]
        Local["Local Storage (MediaStore + SAF + .cue Sheets)"]
        Remote["Remote Providers (Subsonic / Navidrome, Jellyfin, Ampache)"]
        Cache["Media3 SimpleCache (RemoteAudioCacheManager)"]
    end

    subgraph Playback["Media3 Playback & Service Layer (MusicService + PlaybackManager)"]
        Renderer["MusicRenderersFactory (MediaCodec + NextLib FFmpeg + MIDI)"]
        DSP["HiResDspAudioProcessor (64-bit Float 10-Band EQ, Auto-Preamp, BS2B Crossfeed, TPDF Dither)"]
        Balance["BalanceAudioProcessor (24/32-bit Stereo Balance)"]
        Sink["DirectOutputAudioSink (32-bit Float / MIXER_BEHAVIOR_BIT_PERFECT)"]
        AudioFX["Session AudioFX (LoudnessEffect Volume Boost, System EQ, BassBoost, Virtualizer, Reverb, Dynamics)"]
    end

    subgraph Outputs["Routing, Telemetry & External Integrations"]
        DAC["USB DAC / Wired / Speaker"]
        BT["Bluetooth A2DP (BluetoothAudioInspector: LDAC, LHDC, aptX HD, AAC, SBC)"]
        Auto["Android Auto (MediaLibraryService + ArtworkContentProvider + Quality Badges)"]
        Glyph["Nothing Phone Glyph (NothingGlyphController)"]
        Scrobble["ScrobbleManager (Subsonic, ListenBrainz, Last.fm, Broadcasts)"]
    end

    Local --> Renderer
    Remote --> Cache --> Renderer
    Renderer --> DSP --> Balance --> Sink
    Sink --> AudioFX
    AudioFX --> DAC
    AudioFX --> BT
    AudioFX --> Auto
    Playback --> Glyph
    Playback --> Scrobble
```

---

## 2. Package & Directory Layout

All application code lives under `app/src/main/java/dev/azagra/music/`:

```text
dev.azagra.music/
├── MusicApplication.kt             # Application entry point & custom Coil ImageLoaderFactory (AudioThumbnailFetcher)
├── ai/                             # 100% offline on-device habit learning & contextual mix generation
│   ├── MusicAiEngine.kt
│   ├── model/AiModels.kt
│   └── storage/AiTelemetryStorage.kt
├── audio/                          # Audiophile Media3 renderers, 64-bit Float DSP, Direct Output & AudioFX wrappers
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
├── core/                           # Safe execution & error-handling policy (never swallows CancellationException)
│   └── SafeExecution.kt
├── data/                           # Room 3 SQLite database (v8), entities & DAOs
│   └── MusicDatabase.kt
├── hardware/                       # Optional hardware integrations
│   └── NothingGlyphController.kt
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
├── tools/                          # MediaLibraryService, playback orchestrator, scanner, CUE parser, icons & widgets
│   ├── AppIconManager.kt
│   ├── ArtworkContentProvider.kt
│   ├── AudioThumbnailFetcher.kt
│   ├── CategoryCoverManager.kt
│   ├── ChangelogManager.kt
│   ├── CharsetUtils.kt
│   ├── CueSheetParser.kt
│   ├── ImageAnalyzer.kt
│   ├── LyricsStorageManager.kt
│   ├── MetadataManager.kt
│   ├── MusicAudioPlayerAdapter.kt
│   ├── MusicProvider.kt
│   ├── MusicService.kt
│   ├── MusicWidgetProvider.kt
│   ├── PlaybackManager.kt
│   ├── PlaybackStateSaver.kt
│   ├── PlaylistBackupManager.kt
│   ├── PlaylistCoverManager.kt
│   ├── SettingsManager.kt
│   ├── Song.kt
│   ├── SongResolver.kt
│   └── playlist/QueueManager.kt
└── ui/                             # Jetpack Compose + Material 3 Expressive presentation layer
    ├── activities/                 # 18 Activities (MainActivity, QuickPlayerActivity, EqualizerActivity, Settings, etc.)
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

## 3. Android Manifest Components (`AndroidManifest.xml`)

| Type | Component | Exported | Purpose |
|---|---|---|---|
| `application` | `.MusicApplication` | — | Configures Coil `ImageLoader` (25% memory cache, 64 MB `coil_cache`, `AudioThumbnailFetcher`), per-app locales (`@xml/locales_config`), and network security config |
| `activity` | `.ui.activities.MainActivity` | `true` | Primary `singleTask` host activity (`MAIN`, `APP_MUSIC`, `MEDIA_PLAY_FROM_SEARCH`, app shortcuts) |
| `activity-alias` | `dev.azagra.music.MainActivityDefault` | `true` (`enabled=true`) | Default launcher icon (`@mipmap/ic_launcher`) |
| `activity-alias` | `dev.azagra.music.MainActivityDynamic` | `true` (`enabled=false`) | Dynamic Material You launcher icon (`@mipmap/ic_launcher_dynamic`) |
| `activity-alias` | `dev.azagra.music.MainActivityMonoWhite` | `true` (`enabled=false`) | Monochrome White launcher icon (`@mipmap/ic_launcher_mono_white`) |
| `activity-alias` | `dev.azagra.music.MainActivityMonoBlack` | `true` (`enabled=false`) | Monochrome Black launcher icon (`@mipmap/ic_launcher_mono_black`) |
| `activity` | `.ui.activities.QuickPlayerActivity` | `true` | Floating `singleInstance` audio preview player handling `ACTION_VIEW` for local/network audio files and `.m3u8` streams |
| `activity` (×16) | `SettingsActivity`, `AboutActivity`, `PermissionsActivity`, `LyricsActivity`, `CustomizationActivity`, `ThemeSettingsActivity`, `PlayerCustomizationActivity`, `CoverCustomizationActivity`, `ControlsCustomizationActivity`, `GestureCustomizationActivity`, `BlurCustomizationActivity`, `FontCustomizationActivity`, `EqualizerActivity`, `AudioSettingsActivity`, `WidgetCustomizationActivity`, `HiddenSongsActivity`, `FolderBrowserActivity`, `ProvidersActivity` | `false` | Dedicated feature and customization screens |
| `service` | `.tools.MusicService` | `true` | Foreground `mediaPlayback` service (`MediaLibraryService` / `MediaSessionService` / `MediaBrowserService`) powering local, remote, and Android Auto playback |
| `service` | `AppLocalesMetadataHolderService` | `false` | AndroidX per-app language persistence |
| `receiver` | `MediaButtonReceiver` | `true` | Hardware and Bluetooth `MEDIA_BUTTON` intent routing |
| `receiver` | `.tools.MusicWidgetProvider` | `false` | Home screen widget provider (`music_widget_layout`, `2x2`, `2x3`) |
| `provider` | `androidx.core.content.FileProvider` | `false` | Authority `dev.azagra.music.fileprovider` for sharing audio/backups |
| `provider` | `.tools.ArtworkContentProvider` | `true` | Read-only authority `dev.azagra.music.artwork` serving `384×384` cached JPEG covers to Android Auto |

---

## 4. Core Backend & Audio Packages

### 4.1 Audio & DSP Engine (`dev.azagra.music.audio`)

| File | Types | Responsibility |
|---|---|---|
| `MusicRenderersFactory.kt` | `MusicRenderersFactory` | Extends `DefaultRenderersFactory` with `EXTENSION_RENDERER_MODE_ON` (`nextlib-media3ext` FFmpeg + MIDI), wires `HiResDspAudioProcessor` and `BalanceAudioProcessor`, and wraps `DefaultAudioSink` inside `DirectOutputAudioSink` |
| `DirectOutputAudioSink.kt` | `DirectOutputAudioSink` | Negotiates Android 14+ (`API 34+`) `AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT` on compatible USB/wired sinks while skipping exclusive locks on Bluetooth A2DP, Android Auto, and USB accessories; tracks active `AudioDeviceInfo` and `AudioTrackConfig` |
| `HiResDspAudioProcessor.kt` | `HiResDspAudioProcessor` | Internal `Double` (`64-bit` float) DSP `AudioProcessor`: 10-band ISO biquad EQ (31 Hz – 16 kHz), automatic headroom preamp, `tanh` soft anti-clipping limiter (`0.98` threshold), BS2B headphone crossfeed (3 profiles), TPDF 16-bit dithering, and zero-copy bypass (`AudioFormat.NOT_SET`) when flat/disabled |
| `ParametricEqPresets.kt` | `ParametricEqPreset`, `ParametricEqPresets` | Built-in 10-band EQ curves (*Flat*, *Harman Over-Ear*, *Harman IEM*, *Nothing Ear*, *Hi-Res Clarity*, *Warm Audiophile*, *Deep Bass*, *Vocal Focus*, *Car / Android Auto*) |
| `BalanceAudioProcessor.kt` | `BalanceAudioProcessor` | High-precision stereo L/R balance processor supporting PCM 16-bit, 24-bit packed, 32-bit, and 32-bit float with centered bypass |
| `AudioCodecInspector.kt` | `AudioCodecInspector` | Inspects file headers/containers (distinguishing ALAC vs AAC in `.m4a`, DSD rates, lossless vs lossy codecs) and computes Hi-Res / Hi-Fi quality tiers |
| `BluetoothAudioInspector.kt` | `BluetoothCodecInfo`, `BluetoothAudioInspector` | Queries active A2DP `BluetoothCodecStatus` (Android 15/16 `extendedCodecType` + API 29–34 fallback) for LDAC, LHDC, aptX/HD/Adaptive, LC3, Opus, AAC, and SBC |
| `OutputConfiguration.kt` & `OutputConfigurationUtils.kt` | `OutputConfiguration`, `OutputConfigurationUtils` | Models `Source`, `Transcoding`, `Device`, and `Verdict` (Bit-Perfect, Float, Downsampling, Lossy BT warning) for the live Signal Path sheet |
| `LoudnessEffect.kt` | `LoudnessEffect` | Wraps Android `LoudnessEnhancer` for Volume Boost across primary/secondary audio sessions |
| `DynamicsEffect.kt` | `DynamicsEffect` | Wraps Android `DynamicsProcessing` multi-band compressor/limiter |
| `ReverbEffect.kt` | `ReverbEffect` | Wraps `PresetReverb` with smooth transition handling across primary/secondary sessions |
| `BalanceEffect.kt` | `BalanceEffect` | Lightweight state holder complementing `BalanceAudioProcessor` |

### 4.2 Self-Hosted Providers, Cache & Scrobbling (`dev.azagra.music.providers`)

| File | Types | Responsibility |
|---|---|---|
| `RemoteProviderConfig.kt` | `ProviderType`, `RemoteProviderConfig`, `LocalStorageVolume` | Configuration models for `SUBSONIC`, `JELLYFIN`, and `AMPACHE` servers (`preferRawLossless = true` by default) |
| `ProvidersManager.kt` | `ProvidersManager` | Persists configured remote servers, credentials, and active state |
| `SharedHttpClient.kt` | `SharedHttpClient` | Shared `OkHttpClient` (`5.5.1`) connection pool with `CleartextGuardInterceptor` reused across all remote clients and scrobblers |
| `SubsonicClient.kt` | `SubsonicClient` | OpenSubsonic / Navidrome REST client with paginated `search3.view` + bounded concurrent fallback, `getScanStatus.view` incremental check, `stream.view?format=raw`, `getCoverArt.view`, `scrobble.view`, and `star.view` / `unstar.view` |
| `JellyfinClient.kt` | `JellyfinClient` | Jellyfin Audio library, lossless direct streaming, and cover art client |
| `AmpacheClient.kt` | `AmpacheClient` | Ampache handshake auth, catalog sync, and raw stream client |
| `RemoteLibraryRepository.kt` | `RemoteLibraryRepository` | Synchronizes and caches remote server catalogs as unified `Song` items |
| `RemoteAudioCacheManager.kt` | `RemoteAudioCacheManager` | Manages Media3 `SimpleCache` (`512 MB` – `5 GB` dynamic LRU eviction) and next-track prefetching |
| `ScrobbleManager.kt` | `ScrobbleManager` | Dispatches Now Playing and completed playback scrobbles to Subsonic/Navidrome, ListenBrainz, Last.fm, and Android broadcast scrobblers |

### 4.3 Hardware & On-Device AI (`dev.azagra.music.hardware`, `dev.azagra.music.ai`)

| File | Types | Responsibility |
|---|---|---|
| `hardware/NothingGlyphController.kt` | `NothingGlyphController` | Integrates `glyph-matrix-sdk-2.0.aar` for Nothing Phone LED progress & ambient pulse with automatic suppression while connected to Android Auto |
| `ai/MusicAiEngine.kt` | `MusicAiEngine` | 100% local heuristic & telemetry engine generating time-of-day, acoustic, discovery, and artist-radio mixes |
| `ai/model/AiModels.kt` | `TimeOfDay`, `DayType`, `MixCategory`, `SongInteraction`, `AiMix` | Domain models for local listening context and generated mixes |
| `ai/storage/AiTelemetryStorage.kt` | `AiTelemetryStorage` | Stores local skip/completion/play-time interactions on-device with full reset support |

### 4.4 Persistence, Security, Core & Domain Settings (`data`, `security`, `core`, `settings`)

- **`data/MusicDatabase.kt`**: Room 3 database `music_database` (`version = 8`, `exportSchema = true`, auto-migrations `5 → 6 → 7 → 8`), entities `SongOverride`, `Playlist`, `PlaylistSong`, `PlaybackStats`, and DAOs `SongOverrideDao`, `PlaylistDao`, `PlaybackStatsDao`.
- **`security/`**: `CredentialCrypto.kt` (AES-256-GCM + PBKDF2-HMAC-SHA256 + pure-Kotlin RFC 4648 Base64), `CredentialVault.kt` (encrypted secrets at rest, transparent Android Keystore runtime auto-unlock for cold start / Android Auto, and `isSensitiveVerifiedFlow` biometric/password gate for sensitive UI actions), `BiometricPromptHelper.kt` (`VaultUnlockDialog`), and `NetworkSecurityHelper.kt` (`CleartextGuardInterceptor` allowing HTTPS + private LAN/Tailscale/localhost while blocking public HTTP).
- **`core/SafeExecution.kt`**: Centralized `runSafeCatching`, `runSafeOrNull`, `runSafeOrDefault`, and `runSafeUnit` helpers that always rethrow `CancellationException` / `Error` and log warnings via `Log.w` instead of swallowing failures silently.
- **`settings/`**: 5 cohesive domain stores (`AudioSettingsStore`, `AppearanceSettingsStore`, `LibrarySettingsStore`, `WidgetSettingsStore`, `ScrobbleSettingsStore`) sharing the `"music_settings"` `SharedPreferences` file and exposed through the thin `SettingsManager` facade.

### 4.5 Services, Media Scanner & Utilities (`dev.azagra.music.tools`)

| File | Types | Responsibility |
|---|---|---|
| `MusicService.kt` | `MusicService` | Media3 `MediaLibraryService`: dual-ExoPlayer gapless/crossfade engine, Android Auto browse tree + voice search + Auto-only quality badges, AudioFocus, Bluetooth/Car auto-resume, Sleep Timer fade-out, AudioFX & DSP lifecycle |
| `PlaybackManager.kt` | `PlaybackManager`, `AudioDeviceOption`, `QueuedSection` | Application-wide singleton binding UI state to `MusicService`, queue management, visualizer FFT/waveform smoothing, sleep timer, EQ/DSP presets, and output routing |
| `MusicProvider.kt` | `MusicProvider`, `UriTypeAdapter` | Scans `MediaStore`, custom SAF/folder filters, `.cue` sheets, WAV metadata, and JSON library cache; merges local overrides and remote repositories |
| `ArtworkContentProvider.kt` | `ArtworkContentProvider` | Serves `content://dev.azagra.music.artwork/song/<id>` covers with bounded `384×384` JPEG disk cache for Android Auto browse tabs |
| `CueSheetParser.kt` & `CharsetUtils.kt` | `CueSheetParser`, `ParsedCueSheet`, `ParsedCueTrack`, `CharsetUtils` | Parses single-file `.cue` sheets into virtual clipped `Song` tracks and resolves UTF-8/BOM/Windows-1252/Shift-JIS text encodings |
| `SettingsManager.kt` | `SettingsManager` | Thin delegation facade over the 5 domain stores in `dev.azagra.music.settings` (`audio`, `appearance`, `library`, `widgets`, `scrobble`) preserving 100% key and API backwards compatibility |
| `AppIconManager.kt` | `AppIconManager` | Toggles launcher `<activity-alias>` components (`default`, `dynamic`, `mono_white`, `mono_black`) via `PackageManager` |
| `ChangelogManager.kt` | `ChangelogManager` | Reads offline release notes from `assets/changelogs/<versionCode>.txt` with automatic fallback to the latest bundled changelog |
| `LyricsStorageManager.kt` | `LyricsStorageManager`, `LyricBackupItem` | Discovers external `.lrc` files, persists custom edited lyrics, and exports/imports JSON lyrics backups |
| `MetadataManager.kt`, `SongResolver.kt`, `Song.kt` | `MetadataManager`, `SongResolver`, `Song`, `SongArtwork` | Tag editing/overrides (`Jaudiotagger` + MediaStore `IntentSender`), URI resolution, and core `Song` model |
| `AudioThumbnailFetcher.kt`, `ImageAnalyzer.kt`, `CategoryCoverManager.kt`, `PlaylistCoverManager.kt` | `AudioThumbnailFetcher`, `ImageAnalyzer`, `CategoryCoverManager`, `PlaylistCoverManager` | Embedded cover extraction for Coil, dominant color/luminance analysis, and custom playlist/category cover persistence |
| `PlaylistBackupManager.kt`, `PlaybackStateSaver.kt`, `playlist/QueueManager.kt` | `PlaylistBackupManager`, `PlaybackStateSaver`, `QueueManager` | JSON playlist import/export, queue/position persistence across restarts, and queue shuffling/ordering helpers |
| `MusicWidgetProvider.kt`, `MusicAudioPlayerAdapter.kt` | `MusicWidgetProvider`, `MusicAudioPlayerAdapter` | RemoteViews home screen widgets (`music_widget_layout`, `2x2`, `2x3`) with curvy/wavy progress styles, plus standalone `QuickPlayerActivity` adapter |

---

## 5. Jetpack Compose UI Layer (`dev.azagra.music.ui`)

### 5.1 Activities (`ui/activities/`)

| File | Class / Main Composables | Description |
|---|---|---|
| `MainActivity.kt` | `MainActivity`, `MainScreen`, `AnimatedLogo`, `UnifiedHeaderPill` | Main `AppCompatActivity` orchestrating library tabs, `HorizontalPager`, search overlay, detail views, `MiniPlayer` / `FullPlayer` transitions, bottom sheets, and `UpdateChangelogSheet` |
| `EqualizerActivity.kt` | `EqualizerActivity`, `EqualizerScreen`, `VolumeBoostDialog` | Material 3 Expressive card-based Equalizer hosting 64-bit Float Parametric EQ, AutoEQ presets, Crossfeed, Volume Boost (`LoudnessEnhancer`) with safety warnings, Balance, Spatial Audio, Reverb, and Dynamics |
| `AudioSettingsActivity.kt` | `AudioSettingsActivity`, `AudioSettingsScreen` | Audiophile engine settings: 32-bit Float, Exclusive Bit-Perfect mode, Offload, Skip Silence, Preferred Output Device, Bluetooth/Android Auto Auto-Resume, Remote Cache, Scrobbling, and Nothing Glyph |
| `SettingsActivity.kt` | `SettingsActivity`, `SettingsScreen`, `SearchableSetting` | Reorganized settings hub with live instant search, Privacy & On-Device AI habit reset, Library & Organization, Backup/Restore, and changelog viewer |
| `ProvidersActivity.kt` | `ProvidersActivity`, `ProvidersScreen` | Self-hosted server management (Subsonic / Navidrome, Jellyfin, Ampache) and catalog sync |
| `FolderBrowserActivity.kt` | `FolderBrowserActivity`, `FolderBrowserScreen` | Storage volume & directory tree browser for granular audio folder inclusion/exclusion |
| `HiddenSongsActivity.kt` | `HiddenSongsActivity`, `HiddenSongsScreen` | View and restore songs hidden from the library |
| `LyricsActivity.kt` | `LyricsActivity`, `LyricsScreen` | Dedicated full-screen synchronized lyrics view with click-to-seek and editor access |
| `QuickPlayerActivity.kt` | `QuickPlayerActivity` | Compact floating player launched when opening external audio files from file explorers |
| `CustomizationActivity.kt` | `CustomizationActivity`, `CustomizationScreen`, `AppIconDialog` | General UI customization hub and App Icon Switcher dialog |
| `ThemeSettingsActivity.kt` | `ThemeSettingsActivity`, `ThemeSettingsScreen` | Light / Dark / System mode, Material You dynamic colors, AMOLED black, and custom color palettes |
| `PlayerCustomizationActivity.kt`, `CoverCustomizationActivity.kt`, `ControlsCustomizationActivity.kt`, `GestureCustomizationActivity.kt`, `BlurCustomizationActivity.kt`, `FontCustomizationActivity.kt`, `WidgetCustomizationActivity.kt` | Respective `*Activity` & `*Screen` composables | Granular customization for Full Player layout, Cover Lyrics toggle, vinyl/cover shapes, progress bar styles, swipe gestures, RenderEffect blur, typography, and home screen widgets |
| `PermissionsActivity.kt` | `PermissionsActivity`, `PermissionsScreen` | Runtime permission status and management (`READ_MEDIA_AUDIO`, `POST_NOTIFICATIONS`, `RECORD_AUDIO`, `BLUETOOTH_CONNECT`) |
| `AboutActivity.kt` | `AboutActivity`, `AboutScreen`, `DonateDialog` | Fork author info (`Joselazagra / @azagramac`), version details, links, and credits to `MrDemonc (Lune)` & `LineageOS Twelve` |

### 5.2 Player, Lyrics & Screens (`ui/player/`, `ui/lyrics/`, `ui/screens/`, `ui/playlist/`, `ui/search/`)

| File | Key Types & Composables | Description |
|---|---|---|
| `player/PlayerComponents.kt` | `FullPlayer`, `MiniPlayer`, `MiniPlayerMinimized`, `AlbumStackedCarousel`, `AudioQualityBadges`, `UnifiedMarqueeHeader`, `PlayerActionButton`, `ScallopPlayPauseButtonWithProgress`, `ReusableSkipIcon`, `CavaThreeDots` | Full-screen & mini player bars, stacked cover carousel, live Hi-Res / Bluetooth / Android Auto / Bit-Perfect pills, and animated controls |
| `player/CoverLyricsView.kt` | `CoverLyricsView` | Synchronized lyrics overlay rendered directly inside the Full Player album cover area |
| `player/PlayerGradientBackground.kt` | `CoverPalette`, `rememberCoverPalette`, `PlayerGradientBackground` | Dynamic multi-stop gradient background extracted from the current track's artwork |
| `lyrics/LyricsParser.kt` & `LyricsEditorSheet.kt` | `LyricsLine`, `LyricWord`, `LyricsEditorSheet` | `.lrc` line and word-level timestamp parser plus interactive lyrics editor bottom sheet |
| `screens/ResumeScreen.kt` & `screens/resume/*` | `HomeScreen`, `ResumeScreen`, `HeroSection`, `RecommendationSection`, `TopArtistsSection`, `TopGenresSection`, `PlaylistGridSection`, `RecentlyAddedSection`, `ArtistAlbumsSection` | Modular **Home / Inicio** tab with animated hero banner and personalized library shelves |
| `screens/ai/AiMixesScreen.kt` | `AiMixesScreen`, `M3WavyProgressIndicator` | Offline AI Mixes tab powered by `MusicAiEngine` |
| `screens/DetailViews.kt` | `PlaylistDetailView`, `AlbumDetailView`, `FolderDetailView` | Collapsible header detail screens for playlists, albums (multi-disc aware), and folders |
| `screens/OnboardingScreen.kt` | `OnboardingScreen` + step composables | First-run onboarding flow for permissions, folder visibility, and key features |
| `playlist/PlaylistViews.kt` | `PlaylistListScreen`, `PlaylistPreviewCovers`, `PlaylistOptionsSheet`, `PlaylistOptionsAndRename`, `DeletePlaylistDialog` | Playlist grid/list browser, 4-cover collage generator, and management dialogs |
| `search/SearchScreen.kt` | `SearchResults`, `SearchScreen` | Instant sectioned search across songs, favorites, albums, playlists, and genres/tags |

### 5.3 Bottom Sheets, Shared Components, Theme, Utils & ViewModel

| File | Key Types & Composables | Description |
|---|---|---|
| `sheets/BottomSheets.kt` | `SongOptionsBottomSheet`, `SortBottomSheet`, `EqBottomSheet`, `QueueBottomSheet`, `PlayerOptionsBottomSheet`, `VisualizerSettingsBottomSheet`, `EditSongBottomSheet`, `CustomSleepTimerDialog`, `FilterDurationDialog`, `CustomRepeatDialog`, `AudioDetailsBottomSheet`, `GoToArtistOrAlbumBottomSheet` | Modal bottom sheets and dialogs, including Signal Path diagnostics (`AudioDetailsBottomSheet`) and short-audio duration filter (`FilterDurationDialog`) |
| `sheets/UpdateChangelogSheet.kt` | `UpdateChangelogSheet` | Post-update modal sheet presenting offline release notes and version transition badge |
| `sheets/PlaylistDialogs.kt`, `EditPlaylistSheet.kt`, `EditCategoryCoversSheet.kt` | `CreatePlaylistDialog`, `AddToPlaylistDialog`, `AddSongsToPlaylistDialog`, `EditPlaylistSheet`, `EditCategoryCoversSheet` | Playlist creation/assignment dialogs, drag-to-reorder playlist editor, and custom category cover picker |
| `components/SharedComponents.kt` & `FastScrollbar.kt` | `AppBlurBackdrop`, `rememberBlurSheetColors`, `SongItem`, `SongGridItem`, `HeaderSurface`, `AlbumsListHeader`, `SongsListHeader`, `FolderFilterContent`, `WaveformVisualizer`, `OptionButton`, `ScrollToCurrentButton`, `ScrollToTopPill`, `VinylRecordAsyncCover`, `BouncySwitch`, `SongCoverImage`, `ResponsiveText`, `FastScrollbar` | Reusable Material 3 Expressive building blocks, blur backdrop container, waveform visualizer, and haptic alphabetical fast-scrollbar |
| `data/Album.kt` | `Album`, `AlbumGrid`, `AlbumCard` | Album UI model and adaptive grid cards |
| `theme/Color.kt`, `Theme.kt`, `Type.kt` | `MusicTheme`, `getControlsPrimaryColor`, `quicksand` | Material 3 dynamic/custom color schemes, AMOLED black mode, and Quicksand / custom font typography |
| `utils/Extensions.kt` & `Reorderable.kt` | `triggerLightVibration`, `formatDuration`, `formatDurationCompact`, `formatLongDuration`, `Modifier.bounceClick`, `Modifier.songSwipeGestures`, `MaterialExpressiveScallopShape`, `fastSmoothScrollToItem`, `ReorderableState` | Haptics, duration formatters, spring bounce click, swipe-to-skip gestures, expressive scallop geometry, lag-free long-list scrolling, and drag-and-drop list state |
| `viewmodels/MusicViewModel.kt` | `MusicViewModel` | Lifecycle-aware state holder managing scanned songs, short-duration & hidden-song filtering (`filteredSongs`), albums, artists, genres, playlists, and sort preferences |

---

## 6. Build System, Lint & Custom Gradle Tasks (`app/build.gradle.kts`)

- **Namespace & ID**: `dev.azagra.music` (`versionCode = 19`, `versionName = "2.0.3"`, `archivesName = "Music"`).
- **SDK & Java**: `minSdk = 33`, `compileSdk = 37.1`, `targetSdk = 37`, `JavaVersion.VERSION_21`, core library desugaring enabled (`desugar_jdk_libs_nio:2.1.5`).
- **ABI, Shrinking & Baseline Profiles**: Restricted to `arm64-v8a`; `release` enables R8 (`isMinifyEnabled = true`), resource shrinking (`isShrinkResources = true`), ART Baseline Profiles (for faster cold starts and smoother scrolling), fail-fast release signing, and disables dependency metadata blocks (`includeInApk = false`, `includeInBundle = false`).
- **Static Analysis & CI**: `.github/workflows/release.yml` runs `:app:lintRelease` (uploading HTML/XML Lint reports), `:app:assembleRelease`, `apksigner` verification, commit-based release notes generation, GitHub Releases publishing, and Telegram delivery.
- **`copyChangelogs` Task (hooked to `preBuild`)**: Scans `fastlane/metadata/android/en-US/changelog/*.txt`, picks the highest numeric `<versionCode>.txt` (currently `19.txt`), and copies it into `app/src/main/assets/changelogs/` (gitignored) so `ChangelogManager` can display offline update notes with zero network calls.

---

## 7. Automated JVM Unit Test Suites (`app/src/test/`)

Run all **47 unit tests** across the **12 suites** with `./gradlew testDebugUnitTest`:

| Test Suite | Tests | Coverage Focus |
|---|---:|---|
| `tools/AndroidAutoSessionTest.kt` | 12 | Android Auto browse tree IDs, Spanish/English voice query normalization, Auto-only Hi-Res/Hi-Fi subtitle badges, and `ArtworkContentProvider` URI generation |
| `audio/HiResDspAudioProcessorTest.kt` | 6 | 64-bit Float biquad EQ filtering, zero-bypass (`NOT_SET`) when flat/disabled, Auto-Preamp soft limiter anti-clipping, BS2B crossfeed, and 16/24/32-bit PCM handling |
| `core/SafeExecutionTest.kt` | 5 | `runSafeCatching` / `runSafeOrDefault` / `runSafeOrNull` logging, strict rethrow of `CancellationException` and JVM `Error`s |
| `audio/OutputConfigurationUtilsTest.kt` | 4 | Signal Path classification (Bit-Perfect USB verdict, float transcoding, sample-rate downsampling detection) and `DirectOutputAudioSink` reflection fallback |
| `security/CredentialSecurityTest.kt` | 4 | AES-256-GCM + PBKDF2-HMAC-SHA256 round-trip, wrong-password/AAD rejection, and `NetworkSecurityHelper` cleartext policy |
| `providers/AudioCodecAndProvidersTest.kt` | 3 | Container/codec inspection (ALAC vs AAC in `.m4a`, DSD/FLAC Hi-Res badges) and remote provider raw stream URLs |
| `providers/ScrobbleManagerTest.kt` | 3 | Scrobble threshold rules (50% duration / 4-minute cap), metadata sanitization, and multi-target dispatch |
| `settings/SettingsStoresTest.kt` | 3 | Domain settings stores defaults, numeric clamping (`crossfeedMode`, `autoResumeDelaySeconds`, `nothingGlyphMode`, `remoteAudioCacheSizeMb`), sorting fallbacks, and duration filtering |
| `tools/CueSheetParserTest.kt` | 2 | Single-file `.cue` sheet parsing, `INDEX 01` frame-to-millisecond math, `PERFORMER`, and `REM DISCNUMBER` |
| `CharsetUtilsTest.kt` | 2 | BOM & legacy encoding detection (`UTF-8`, `Windows-1252`, `ISO-8859-1`) for `.lrc` and `.cue` files |
| `WavMetadataTest.kt` | 2 | RIFF/WAV `LIST INFO` and embedded ID3v2 tag extraction |
| `ExampleUnitTest.kt` | 1 | Base JUnit sanity check |
