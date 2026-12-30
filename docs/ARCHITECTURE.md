# Music — System Architecture

This document describes the layered architecture, package structure, playback & power coordination, persistence layer, adaptive Home Screen widget system, Android Manifest components, flavor isolation (`full` vs `foss`), and dependency stack of **Music** (`dev.azagra.music`, `v2.4.3`, `versionCode = 30`).

---

## 1. High-Level Layer Overview

```mermaid
flowchart TD
    subgraph UI["Presentation Layer (Jetpack Compose + Material 3 1.5.0)"]
        Activities["Activities (MainActivity, QuickPlayerActivity, Settings, EQ, Widget Customization)"]
        Screens["Screens, Player, Synchronized Lyrics & Bottom Sheets"]
        VM["MusicViewModel (Library, Search & Filter State)"]
    end

    subgraph Domain["Domain, Power Policy & Settings"]
        PM["PlaybackManager (Queue, State, Visualizer, Routing)"]
        Power["PowerPolicy (StateFlow: Screen, Keyguard, Route, Thermal, Battery, Network)"]
        Settings["SettingsManager Facade → 5 Domain Stores (dev.azagra.music.settings)"]
        Vault["CredentialVault (AES-256-GCM + Android Keystore + Biometrics)"]
        Safe["SafeExecution (runSafeCatching / runSafeUnit)"]
        AI["MusicAiEngine (100% On-Device Habit Learning)"]
    end

    subgraph Engine["Playback, Audio Pipeline & Home Screen Widgets"]
        Service["MusicService (Media3 MediaLibraryService + SupervisorJob)"]
        Audio["Media3 ExoPlayer 1.11.1 + NextLib FFmpeg + 64-bit DSP + DirectOutputAudioSink + OffloadPolicy"]
        Widgets["WidgetRenderer + WidgetProgressRenderer → Expressive & Classic AppWidgetProviders"]
        Glyph["NothingGlyphController (full flavor only; no-op stub in foss)"]
    end

    subgraph Data["Data, RAM Cache & Remote Providers"]
        Room["MusicDatabase (Room 3, Schema v9: SongOverride, Playlist, PlaybackStats, AudioAnalysis)"]
        Local["LibraryCache (RAM + 2 s debounced disk) + MusicProvider + CueSheetParser + LyricsStorageManager"]
        Remote["ProvidersManager + Subsonic/Jellyfin/Ampache + OkHttpDataSource + SimpleCache (StableAudioCacheKey) + ScrobbleManager"]
    end

    Activities --> Screens
    Screens --> VM
    Screens --> PM
    VM --> Local
    VM --> Room
    VM --> Remote
    PM --> Service
    Service --> Audio
    Service --> Widgets
    Service --> Glyph
    Service --> Remote
    Service --> Settings
    Service --> Power
    PM --> Power
    Remote --> Vault
    Settings --> Vault
    Service -.-> Safe
    PM -.-> Safe
```

---

## 2. Package & Directory Layout

All Kotlin source resides under `app/src/main/java/dev/azagra/music/` (with flavor-specific overrides in `app/src/full/` and `app/src/foss/`):

```text
dev.azagra.music/
├── MusicApplication.kt             # Initializes PowerPolicy, Coil 3.7.0 ImageLoader (25% RAM / 64 MB disk), onTrimMemory
├── ai/                             # 100% offline on-device habit learning & contextual mixes
│   ├── MusicAiEngine.kt
│   ├── model/AiModels.kt
│   └── storage/AiTelemetryStorage.kt
├── audio/                          # Media3 renderers, 64-bit DSP, loudness/quality analyzers, offload & routing
│   ├── AudioAnalysisManager.kt     # Priority background loudness + quality scanner (PowerPolicy-gated)
│   ├── AudioCodecInspector.kt      # Container/header inspection (ALAC vs AAC, DSD)
│   ├── AudioPcmDecoder.kt          # Reusable MediaCodec/FFmpeg PCM decoder for analysis
│   ├── AudioQualityAnalyzer.kt     # 3×10 s 24-bit padding + 8192-pt Hann FFT spectral cutoff detector
│   ├── AudioQualityTier.kt         # Unified HI_RES / HI_FI / HQ classifier (Strict vs Catalog)
│   ├── BalanceAudioProcessor.kt
│   ├── BalanceEffect.kt
│   ├── BluetoothAudioInspector.kt  # Live A2DP codec/rate/depth inspection (LDAC, LHDC, aptX, AAC, SBC)
│   ├── DirectOutputAudioSink.kt    # Android 14+ MIXER_BEHAVIOR_BIT_PERFECT & Float32 PCM
│   ├── DynamicsEffect.kt
│   ├── HiResDspAudioProcessor.kt   # Flat-array 64-bit Double DSP (ReplayGain, EQ, BS2B, TPDF dither)
│   ├── LoudnessAnalyzer.kt         # Pure-Kotlin ITU-R BS.1770-4 / EBU R128 + 4× polyphase true peak
│   ├── LoudnessEffect.kt
│   ├── MusicRenderersFactory.kt
│   ├── OffloadPolicy.kt            # Pure screen-off local hardware offload eligibility policy
│   ├── OutputConfiguration.kt
│   ├── OutputConfigurationUtils.kt
│   ├── OutputDepthPolicy.kt        # Pure bit-depth / dither / USB bit-perfect bypass policy
│   ├── ParametricEqPresets.kt      # 4 curated profiles (Flat, Ear BT, Hi-Res, Android Auto) + legacy ID fallback
│   ├── ReplayGainCalculator.kt
│   ├── ReplayGainTagReader.kt
│   └── ReverbEffect.kt
├── core/                           # DI container, PowerPolicy, in-app updater, icons, changelog & error safety
│   ├── AppContainer.kt
│   ├── AppIconManager.kt
│   ├── AppUpdateManager.kt         # Opt-in GitHub Releases APK updater (gated to full flavor)
│   ├── ChangelogManager.kt
│   ├── PowerPolicy.kt              # Reactive StateFlow<PowerPolicyState> (screen, keyguard, thermal, battery, net)
│   └── SafeExecution.kt
├── data/                           # Room 3 SQLite database (v9), entities & DAOs
│   └── MusicDatabase.kt            # SongOverride, Playlist, PlaylistSong, PlaybackStats, AudioAnalysis
├── hardware/                       # Optional hardware integrations (full: Glyph SDK; foss: no-op stub)
│   └── NothingGlyphController.kt   # Flip-to-Glyph track-change cue (face-down, >=20% battery, no Battery Saver/Auto)
├── library/                        # In-memory LibraryCache, strict folder scope, TagLib in-file editor, CUE & lyrics
│   ├── AudioThumbnailFetcher.kt    # ContentResolver/TagLib/MMR/JAudioTagger fetcher + per-URI Compose revision map
│   ├── CategoryCoverManager.kt
│   ├── CharsetUtils.kt
│   ├── CueSheetParser.kt
│   ├── EditableAudioFormats.kt     # Supported in-file tag formats (MP3/FLAC/M4A/AAC/OGG/Opus/etc.; WAV blocked)
│   ├── ImageAnalyzer.kt
│   ├── LibraryCache.kt             # Singleton RAM cache + O(1) ID lookup + 2 s debounced disk flush
│   ├── LyricsStorageManager.kt
│   ├── MetadataManager.kt          # Safe TagLib 1.0.6 in-file tag/cover writer + backup + MediaStore write consent
│   ├── MusicFolderScope.kt         # Strict active folder root resolver (configured SAF/path or default Music dir)
│   ├── MusicProvider.kt
│   ├── PlaylistBackupManager.kt
│   ├── PlaylistCoverManager.kt
│   ├── SongResolver.kt
│   └── TagMetadataMerger.kt        # Pure tag-map preservation, Front Cover replacement & audio integrity checks
├── playback/                       # MusicService delegates, reactive UI state, queue, scrobble timer & adapter
│   ├── AndroidAutoBrowseDelegate.kt # Memoized DerivedAutoIndex by library version (String.CASE_INSENSITIVE_ORDER)
│   ├── AudioRoutingController.kt
│   ├── MusicAudioPlayerAdapter.kt
│   ├── PlaybackNotificationController.kt # Notifications, Binder-safe art, smooth partial widget updates
│   ├── PlaybackStateSaver.kt
│   ├── PlaybackUiState.kt
│   ├── QueueManager.kt
│   └── ScrobbleTimeTracker.kt      # Monotonic elapsedRealtime scrobble accumulator
├── providers/                      # Self-hosted streaming clients, HTTP/2 OkHttp, SimpleCache & scrobbling
│   ├── AdaptiveLoadControlFactory.kt # RAM-bounded DefaultLoadControl (16/24/48/64 MB)
│   ├── AmpacheClient.kt
│   ├── JellyfinClient.kt
│   ├── ProvidersManager.kt
│   ├── RemoteAudioCacheManager.kt  # OkHttpDataSource + SimpleCache + metered/Data Saver prefetch guard
│   ├── RemoteLibraryRepository.kt
│   ├── RemoteProviderConfig.kt
│   ├── ScrobbleManager.kt          # 2.5 s debounced Now Playing, client reuse & batch scrobble builders
│   ├── SharedHttpClient.kt
│   ├── StableAudioCacheKey.kt      # Token-free CacheKeyFactory for rotating Subsonic/Jellyfin auth
│   └── SubsonicClient.kt
├── security/                       # Optional AES-256-GCM credential vault, Keystore auto-unlock & cleartext guard
│   ├── BiometricPromptHelper.kt
│   ├── CredentialCrypto.kt
│   ├── CredentialVault.kt
│   └── NetworkSecurityHelper.kt
├── settings/                       # 5 domain-scoped SharedPreferences stores backing SettingsManager
│   ├── AppearanceSettingsStore.kt
│   ├── AudioSettingsStore.kt
│   ├── LibrarySettingsStore.kt
│   ├── ScrobbleSettingsStore.kt
│   └── WidgetSettingsStore.kt
├── tools/                          # Manifest entry points & core facades
│   ├── ArtworkContentProvider.kt   # O(1) LibraryCache lookup + 30 s negative cache for Android Auto
│   ├── MusicService.kt
│   ├── MusicWidgetProvider.kt      # Expressive M3 AppWidgetProvider
│   ├── PlaybackManager.kt
│   ├── SettingsManager.kt
│   └── Song.kt
├── widget/                         # Dual Home Screen widget subsystem (Expressive M3 + Classic)
│   ├── ClassicMusicWidgetProvider.kt # Dedicated Classic AppWidgetProvider
│   ├── WidgetColors.kt             # Dynamic/App/Custom M3 Expressive color tokens
│   ├── WidgetLayoutSelector.kt     # Pure dp-to-variant selector (STRIP, CIRCLE, SQUARE, WIDE, LARGE, TALL)
│   ├── WidgetProgressRenderer.kt   # Cached M3 Expressive wavy linear & arc progress bitmap renderer
│   └── WidgetRenderer.kt           # Orientation-aware single-variant & partial-update RemoteViews builder
└── ui/                             # Jetpack Compose + Material 3 Expressive 120 Hz presentation layer
    ├── activities/                 # MainActivity (120 Hz negotiation, TopAppBar, ExpressiveBottomNavBar), QuickPlayerActivity, EqualizerActivity, Settings & Customization
    ├── audio/                      # M3 Expressive EQ spline curve, 2×2 rotary dials, collapsible cards & route banner
    ├── components/                 # AudioOutputRouteComponents.kt (live Car/BT/DAC/Speaker switcher), SharedComponents.kt & FastScrollbar.kt
    ├── data/                       # Album.kt (Album model + AlbumGrid / AlbumCard)
    ├── lyrics/                     # LyricsParser.kt & LyricsEditorSheet.kt
    ├── player/                     # PlayerComponents.kt (FullPlayer, MiniPlayer, ScallopPlayPauseButtonWithProgress), CoverLyricsView.kt & PlayerGradientBackground.kt (LruCache palette)
    ├── playlist/                   # PlaylistViews.kt
    ├── screens/                    # ResumeScreen.kt (HomeScreen), DetailViews.kt, OnboardingScreen.kt, ai/, resume/ (HeroSection, RecommendationSection, TopArtistsSection, RecentlyAddedSection)
    ├── search/                     # SearchScreen.kt (standalone & embedded bottom-nav mode)
    ├── sheets/                     # BottomSheets.kt, AppUpdateAvailableSheet.kt, UpdateChangelogSheet.kt, etc.
    ├── theme/                      # Color.kt, Theme.kt (4-mode cycle: System → Light → Dark → AMOLED), Type.kt
    ├── utils/                      # Extensions.kt & Reorderable.kt
    ├── viewmodels/                 # MusicViewModel.kt
    └── widget/                     # WidgetExpressiveSettings.kt (live preview + customization panel)
```

---

## 3. Playback, Power Policy & Lifecycle Coordination

1. **In-Memory Library & Android Auto (`LibraryCache` + `AndroidAutoBrowseDelegate`)**:
   - Local `songs_cache.json` and remote `remote_songs_<id>.json` catalogs load once asynchronously into `LibraryCache` (`InMemorySongStore<T>`) with O(1) `songsById` lookup, monotonic versioning, and 2 s debounced disk writes.
   - `AndroidAutoBrowseDelegate` memoizes derived album, artist, folder, genre, and recent views per library version using `String.CASE_INSENSITIVE_ORDER` off the main thread, preventing FLAC micro-stutters alongside GPS navigation.
   - `ArtworkContentProvider.resolveSong()` resolves covers in O(1) from `LibraryCache` with a 30 s negative cache for missing IDs.
2. **Reactive Power Policy (`PowerPolicy`)**:
   - Initialized in `MusicApplication.onCreate()`, exposes a single `StateFlow<PowerPolicyState>` tracking interactive screen, keyguard lock, UI foreground (`ActivityLifecycleCallbacks`), output route, Battery Saver, `PowerManager` thermal status, battery/charging state, metered network, and Data Saver.
   - Consumed uniformly by `MusicService`, `PlaybackManager` (visualizer gating ≤ 20 Hz FFT-only, stops on `ACTION_SCREEN_OFF`), `PlaybackNotificationController` (adaptive widget refresh), `AudioAnalysisManager` (background scan throttling), `AdaptiveLoadControlFactory`, and `RemoteAudioCacheManager`.
3. **Zero-Waste Screen-Off UI**:
   - Compose `StateFlow` collectors use `collectAsStateWithLifecycle()`, and all UI progress / synchronized lyrics tickers (`MainActivity`, `CoverLyricsView`, `LyricsActivity`, `QuickPlayerActivity`, `LyricsEditorSheet`) are scoped with `repeatOnLifecycle(Lifecycle.State.STARTED)` (and gated to `isPlaying`), eliminating main-thread wakeups while the screen is off or the app is backgrounded.
   - `MusicApplication` and `MusicService` implement `onTrimMemory()` to release widget bitmap caches and derived Android Auto indices under memory pressure.
4. **Hardware-Accelerated 120 Hz Presentation Pipeline**:
   - `MainActivity.requestHighRefreshRateDisplayMode()` negotiates the native-resolution peak `Display.Mode` (`preferredDisplayModeId`, `preferredRefreshRate`, `frameRateBoostOnTouchEnabled`, and API 35+ `requestedFrameRate`) while respecting user refresh-rate caps and Battery Saver.
   - Continuous playback progress (`progressProvider: () -> Float`) and player expansion (`expansionFractionProvider: () -> Float`) are deferred into `graphicsLayer` lambdas and isolated `RenderNode`s (`ScallopPlayPauseButtonWithProgress`, `LinearWavyProgressIndicator`, `FullPlayerProgressBarAndTimes` 1 Hz `derivedStateOf`), preventing full-screen Compose recompositions per frame (`< 8 ms` UI, RenderThread, and GPU frame stages at 120 Hz).
   - `PlayerGradientBackground.rememberArtworkPalette()` caches extracted `CoverPalette` entries in an in-memory `LruCache(64)` backed by downsampled `64×64` Coil requests on `Dispatchers.IO`/`Default`.

---

## 4. Adaptive Home Screen Widget Architecture (`widget/`)

- **Two Independent Launcher Providers**:
  - **Music · Expressive** (`tools/MusicWidgetProvider.kt`, `@xml/music_widget_info`): Material 3 Expressive adaptive widget (`STRIP`, `CIRCLE`, `SQUARE`, `WIDE`, `LARGE`, `TALL`).
  - **Music · Classic** (`widget/ClassicMusicWidgetProvider.kt`, `@xml/music_widget_classic_info`): Classic blurred/solid artwork widget.
  - Both appear side-by-side in Android's launcher widget picker and can be pinned directly from `WidgetCustomizationActivity` via `AppWidgetManager.requestPinAppWidget`.
- **Orientation-Aware Single-Variant & Partial Updates**:
  - `WidgetRenderer.resolveVariant()` reads portrait (`MIN_WIDTH × MAX_HEIGHT`) or landscape (`MAX_WIDTH × MIN_HEIGHT`) dimensions from `AppWidgetManager.getAppWidgetOptions()`, building only the single variant needed for each instance (~6× smaller Binder payload).
  - Full `updateAppWidget()` runs only on track change, play/pause, favorite toggle, output change, resize, or settings change.
  - During active playback with screen ON & unlocked, `PlaybackNotificationController` reads `ExoPlayer` position/duration directly from `MusicService` and pushes only the ~15 KB wavy progress bitmap via `AppWidgetManager.partiallyUpdateAppWidget()` every 350 ms (or 5 s in power-save mode, and **0 wakeups** when screen is off, locked, or in Android Auto).

---

## 5. Persistence & Domain Settings

### 5.1 Room 3 Database (`dev.azagra.music.data.MusicDatabase`)
- Database name: `music_database`, **schema version `9`** (`exportSchema = true`, auto-migrations `5 → 6 → 7 → 8 → 9`).
- **Entities**:
  - `SongOverride` (`song_overrides`) — non-destructive metadata/cover overrides.
  - `Playlist` (`playlists`) — user playlists.
  - `PlaylistSong` (`playlist_songs`) — ordered junction table (`position`, `CASCADE` delete).
  - `PlaybackStats` (`playback_stats`) — local play counts and timestamps.
  - `AudioAnalysis` (`audio_analysis`) — cached BS.1770-4 loudness (`loudnessLufs`), 4× true peak (`truePeakDbtp`), effective bit depth, spectral cutoff, and real-quality hint keyed by path/URI + size + `lastModified`.
- **DAOs**: `SongOverrideDao`, `PlaylistDao`, `PlaybackStatsDao`, `AudioAnalysisDao`.

### 5.2 Domain Settings Stores (`dev.azagra.music.settings`)
`SettingsManager` is a thin delegation facade over **5 cohesive stores** sharing `"music_settings"` `SharedPreferences` (100 % backwards-compatible):

| Store | Scope |
|---|---|
| `AudioSettingsStore` | Direct Output, Float32, Smart Offload, Skip Silence, 64-bit EQ, Crossfeed, Lossy Headroom, Hi-Res Criterion, ReplayGain (mode/target/clip-guard/charging-only), Auto-Car EQ, TPDF Dither, AudioFX, Crossfade, Auto-Resume, Remote Cache & Metered Prefetch, Nothing Glyph |
| `AppearanceSettingsStore` | Theme, AMOLED, Blur, Palettes, Cover/Controls/Progress styles, Cover Lyrics, Gestures, App Icon, Language, Custom Fonts |
| `LibrarySettingsStore` | Hidden songs/folders, short-track filter, per-section sort, active provider, folder browser, stats, AI toggle, backup URIs, changelog version |
| `WidgetSettingsStore` | Expressive & Classic widget customization (style, 2×2 shape, color source/seed/contrast/opacity, visibility toggles, power-save interval, classic blur/solid/vinyl) |
| `ScrobbleSettingsStore` | Subsonic sync/broadcast toggles and encrypted ListenBrainz / Last.fm secrets backed by `CredentialVault` |

---

## 6. Flavors (`full` vs `foss`) & Manifest Components

| Flavor | Target | Proprietary SDKs / Permissions |
|---|---|---|
| **`full`** (default) | GitHub Releases | Bundles `glyph-matrix-sdk-2.0.aar` (`HAS_NOTHING_GLYPH = true`) and opt-in GitHub Releases APK updater (`HAS_IN_APP_UPDATER = true`, `REQUEST_INSTALL_PACKAGES` in `app/src/full/AndroidManifest.xml`) |
| **`foss`** | F-Droid | 100 % FOSS: no-op `NothingGlyphController` stub, updater disabled, zero proprietary AARs, verified by `.github/workflows/fdroid-check.yml` |

### Core Manifest Components (`AndroidManifest.xml`)

| Type | Component | Exported | Purpose |
|---|---|---:|---|
| `application` | `.MusicApplication` | — | `PowerPolicy` init, Coil `ImageLoader`, `onTrimMemory`, per-app locales (`@xml/locales_config`), network security config |
| `activity` | `.ui.activities.MainActivity` | `true` | Primary `singleTask` host (`MAIN`, `APP_MUSIC`, `MEDIA_PLAY_FROM_SEARCH`, shortcuts) |
| `activity-alias` (×5) | `MainActivityDefault` / `Dynamic` / `Classic` / `MonoWhite` / `MonoBlack` | `true` | Runtime-switchable adaptive launcher icons (`AppIconManager`) |
| `activity` | `.ui.activities.QuickPlayerActivity` | `true` | Floating `singleInstance` preview player for `ACTION_VIEW` local/network audio & `.m3u8` streams |
| `activity` (×18) | `SettingsActivity`, `EqualizerActivity`, `AudioSettingsActivity`, `WidgetCustomizationActivity`, `ProvidersActivity`, `FolderBrowserActivity`, `HiddenSongsActivity`, `LyricsActivity`, customization & info screens | `false` | Dedicated feature and customization screens |
| `service` | `.tools.MusicService` | `true` | Foreground `mediaPlayback` service (`MediaLibraryService`) with caller validation in `onConnect` |
| `receiver` | `MediaButtonReceiver` | `true` | Hardware & Bluetooth `MEDIA_BUTTON` routing |
| `receiver` | `.tools.MusicWidgetProvider` | `false` | **Music · Expressive** adaptive Home Screen widget (`@xml/music_widget_info`) |
| `receiver` | `.widget.ClassicMusicWidgetProvider` | `false` | **Music · Classic** Home Screen widget (`@xml/music_widget_classic_info`) |
| `provider` | `FileProvider` (`dev.azagra.music.fileprovider`) | `false` | Internal file sharing for audio, backups, and `full`-flavor APK updates |
| `provider` | `.tools.ArtworkContentProvider` (`dev.azagra.music.artwork`) | `true` | Read-only `384×384` JPEG cover provider for Android Auto (O(1) `LibraryCache`) |

---

## 7. Core Dependencies & Build Toolchain

All versions are centralized in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml).

### Runtime Libraries & SDKs

| Library / SDK | Version | Role | License |
|---|---|---|---|
| **[Jetpack Compose BOM](https://developer.android.com/develop/ui/compose/bom/bom-mapping)** | `2026.12.00` | Aligned Compose UI `1.13.1`, Graphics, Animation & Icons | Apache 2.0 |
| **[Material 3 (Compose)](https://developer.android.com/jetpack/androidx/releases/compose-material3)** | `1.5.0` | Material 3 Expressive components & edge-to-edge theming | Apache 2.0 |
| **[AndroidX Media3](https://developer.android.com/jetpack/androidx/releases/media3)** | `1.11.1` | ExoPlayer, `media3-datasource-okhttp`, HLS/RTSP/SmoothStreaming, MIDI, `SimpleCache`, `MediaLibraryService` | Apache 2.0 |
| **[NextLib Media3 Extensions](https://github.com/anilbeesetti/nextlib)** | `1.11.1-0.16.0` | Bundled `arm64-v8a` FFmpeg `FfmpegAudioRenderer` | GPL-3.0 / LGPL 2.1 |
| **[OkHttp](https://square.github.io/okhttp/)** | `5.5.1` | Shared HTTP/2 pool (`SharedHttpClient`) for streaming, providers & scrobbling | Apache 2.0 |
| **[AndroidX Room 3](https://developer.android.com/jetpack/androidx/releases/room3)** | `3.0.3` | Local SQLite database (`music_database`, schema v9) | Apache 2.0 |
| **[AndroidX ProfileInstaller](https://developer.android.com/jetpack/androidx/releases/profileinstaller)** | `1.4.1` | Installs compiled `assets/dexopt/baseline.prof` for ART `speed-profile` compilation | Apache 2.0 |
| **[Coil Compose](https://coil-kt.github.io/coil/)** | `3.7.0` | Async image loading + custom `AudioThumbnailFetcher` | Apache 2.0 |
| **[TagLib (Android)](https://github.com/Kyant0/taglib)** | `1.0.6` | Native FD-based in-file metadata & embedded cover writing (MP3, FLAC, M4A, AAC, OGG, Opus, AIFF, WMA, APE, WV, DSF) | Apache 2.0 |
| **[Jaudiotagger](https://bitbucket.org/ijabz/jaudiotagger)** | `3.0.1` | Embedded tag & audio header inspection fallback (FLAC, ID3, Vorbis, WAV, DSF, MP4) | LGPL 2.1 |
| **[Gson](https://github.com/google/gson)** | `2.15.0` | JSON serialization for caches, remote catalogs, lyrics, and backups | Apache 2.0 |
| **[AndroidX Biometric](https://developer.android.com/jetpack/androidx/releases/biometric)** | `1.4.0` | `BiometricPrompt` + `CryptoObject` vault authentication | Apache 2.0 |
| **[AndroidX Core / Activity / Lifecycle / AppCompat / Media / DocumentFile](https://developer.android.com/jetpack/androidx/versions)** | `core-ktx 1.20.0` · `activity 1.13.1` · `lifecycle 2.11.1` · `appcompat 1.8.0` · `media 1.8.0` · `documentfile 1.1.0` | Edge-to-edge UI, `collectAsStateWithLifecycle()`, `repeatOnLifecycle()`, SAF folders, per-app locales & media buttons | Apache 2.0 |
| **[Kotlinx Coroutines Android](https://github.com/Kotlin/kotlinx.coroutines)** | `1.11.0` | Structured concurrency, `StateFlow` UI pipelines & background I/O dispatchers | Apache 2.0 |
| **[Desugar JDK Libs NIO](https://github.com/google/desugar_jdk_libs)** | `2.1.5` | Core `java.time` / `java.nio` library desugaring | GPL-2.0 w/ CPE |
| **[Nothing Glyph Matrix SDK](https://github.com/Nothing-Developer-Programme/Glyph-Developer-Kit)** | `2.0` (`full` flavor only) | Optional rear LED Glyph support on Nothing phones | Proprietary |

### Build Toolchain

| Tool / Plugin | Version | Role |
|---|---|---|
| **Android Gradle Plugin (AGP)** | `9.5.3` | Android build, R8 shrinking, Lint & Baseline Profiles |
| **Kotlin** | `2.5.0` | 100 % Kotlin codebase + Compose compiler plugin |
| **KSP** | `2.3.16` | Annotation processing for Room 3 |
| **Gradle Wrapper** | `9.8.2` | Reproducible build runner |

---

## 8. Key Design Decisions & Future Evolution

- **No Silent Failures (`SafeExecution`)**: Zero `!!` operators and zero empty `catch` blocks; `runSafeCatching` / `runSafeUnit` always rethrow `CancellationException` and JVM `Error`s.
- **Deterministic Single-ABI Builds**: Targeting `arm64-v8a` with R8, resource shrinking, and ART Baseline Profiles (`baseline-prof.txt`) keeps the bundled-FFmpeg APK lean with fast cold starts and low steady-state RAM (~137–170 MB PSS in background playback).
- **Strict F-Droid Isolation**: Proprietary SDKs (`NothingGlyphController`) and in-app APK installation (`AppUpdateManager`, `REQUEST_INSTALL_PACKAGES`) live exclusively in the `full` flavor and are audited on every release by CI.
- **Planned Future Work**: Consolidate secondary settings/customization Activities into Navigation Compose (keeping `MainActivity`, `QuickPlayerActivity`, and `EqualizerActivity` independent), plus upcoming audio features (parametric/AutoEQ import, lookahead limiter, equal-power crossfade, custom SRC, and native DSD).
