# Changelog

All notable changes to **Music** (`dev.azagra.music`) are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [2.4.3] — `versionCode 30`

### Added & Improved
- **Direct In-File Metadata & Embedded Cover Editing via TagLib (`io.github.kyant0:taglib:1.0.6`) (`MetadataManager.kt`, `EditableAudioFormats.kt`, `TagMetadataMerger.kt`)**:
  - Writes title, artist, album, genre, and `Front Cover` artwork **directly inside the audio file** (`MP3`, `FLAC`, `M4A`, `AAC`, `OGG`, `Opus`, `AIFF`, `WMA`, `APE`, `WV`, `DSF`, `MKA`) without re-encoding the audio stream or altering codec/sample rate/bit depth.
  - Preserves all other existing tags (`REPLAYGAIN_*`, track/disc numbers, lyrics, etc.) and secondary embedded pictures, creates a temporary byte-for-byte safety backup in `cacheDir`, verifies post-write `AudioProperties` integrity (`length`, `sampleRate`, `channels`), and restores the exact original bytes automatically on failure.
  - Supports Android 13–16 Scoped Storage via SAF tree descriptors, direct `ContentResolver` `rw` descriptors, and native `MediaStore.createWriteRequest` consent flow.
  - Explicitly blocks `.wav` files (extension and MIME) and remote/CUE virtual tracks with clear localized feedback.
- **Instant In-Place Cover Refresh (`AudioThumbnailFetcher.kt`, `SharedComponents.kt`)**: Added a per-URI Compose `SnapshotStateMap` revision tracker so editing a track's embedded cover updates that single song card immediately without leaving the screen and with zero recomposition overhead on untouched rows.
- **Strict Single-Directory Library Scope (`MusicFolderScope.kt`, `MusicProvider.kt`, `MusicViewModel.kt`)**:
  - Local MediaStore queries, fallback disk scans, and `refreshLibrary()` now strictly read **only** from the user's configured directory (`musicFolderUri`, supporting direct paths, `file://`, and SAF `primary:` / external SD trees) or **exclusively Android's `Music` directory** (`Environment.DIRECTORY_MUSIC`) when unconfigured.
  - Eliminated hardcoded scans of `Downloads` and `Documents` and fragile folder-name hiding workarounds.
- **New Default Adaptive App Icon (`AppIconManager.kt`, `CustomizationActivity.kt`, `SettingsActivity.kt`, `AndroidManifest.xml`)**: Updated the default Android Adaptive Icon (`108×108 dp`, verified `28.97 dp` max opaque radius inside the `33 dp` safe zone + monochrome silhouette) while preserving the previous icon as the selectable **`Classic`** option (**5 adaptive icons total**).
- **Unit Tests (`150` tests across `29` suites)**: Added `MusicFolderScopeTest`, `EditableAudioFormatsTest`, and `TagMetadataMergerTest`.

### Verified (`Nothing Phone 2`, Android 16, `v2.4.3-3-testing`)
- **Live Hardware Verification**: Confirmed in-file cover and tag writing + MediaScanner indexing on `.flac`, `.mp3`, and `.m4a` tracks with instant in-place UI refresh, **0** `FATAL EXCEPTION` / `ANR` / audio errors, **`238 ms` cold start**, **`64.8–133.8 MB PSS`**, and **`0.62%` jank** across `7,733` frames (`P50 8 ms`, `P90 10 ms`).
- **Audio Engine Integrity**: Verified byte-for-byte identical SHA-256 checksums across all 28 audio engine, DSP, `MusicService`, `PlaybackManager`, `PowerPolicy`, and Android Auto files.

---

## [2.4.2] — `versionCode 29`

### Fixed — Audio Engine, Bluetooth & Android Auto
- **32-Bit Float Transparency on Bluetooth & Android Auto (`OutputDepthPolicy.kt`, `HiResDspAudioProcessor.kt`, `AudioSettingsStore.kt`)**: Eliminated premature 16-bit integer down-quantization + TPDF dither before Android's `AudioFlinger` 32-bit float mixer/resampler whenever DSP and lossy headroom are inactive, preserving untouched `PCM_FLOAT` / high-depth streams with 0% extra CPU overhead. Aligned `HiResDspAudioProcessor` and `AudioSettingsStore` 1:1 with `v2.3.0` so 16-bit integer pipelines avoid raw truncation by Media3's `ToInt16PcmAudioProcessor`.
- **Stale Bit-Perfect Mixer Lock & MP3 Skip Protection (`DirectOutputAudioSink.kt`, `MusicRenderersFactory.kt`, `MusicService.kt`)**: Released stale `MIXER_BEHAVIOR_BIT_PERFECT` locks inside `DirectOutputAudioSink.configure()` whenever sample rate or PCM encoding changes (e.g. `FLAC PCM_FLOAT` → `MP3 PCM_16BIT`), added full `onPlayerError` diagnostic logging, single sink-reset retry on `ERROR_CODE_AUDIO_TRACK_INIT_FAILED` / `WRITE_FAILED`, and a `MAX_CONSECUTIVE_PLAYBACK_ERRORS = 5` guard to prevent runaway skipping.
- **Bluetooth & Android Auto Routing Isolation (`MusicService.kt`, `AudioRoutingController.kt`, `AndroidAutoBrowseDelegate.kt`, `PlaybackManager.kt`)**:
  - Restricted `connectedCarControllers` strictly to projected car / automotive sessions so companion controllers never hijack Bluetooth headphones into Car Mode.
  - Prioritized `TYPE_BLUETOOTH_A2DP` / `TYPE_BLE_HEADSET` / `TYPE_BLE_SPEAKER` over narrowband `TYPE_BLUETOOTH_SCO`, hid duplicate `BLE_HEADSET` entries in the route selector when A2DP is active, cleared pinned speaker IDs when external sinks connect, and isolated Android Auto routing from local `preferredAudioDeviceId` overrides.
  - Cleared stale bit-perfect mixer attributes when switching to Bluetooth or remote routes.
- **Android Auto Seek, Play/Pause & Quality Badges (`MusicAudioPlayerAdapter.kt`, `MusicService.kt`, `AndroidAutoBrowseDelegate.kt`)**: Used atomic `PositionSupplier.getExtrapolating()` during active playback, stabilized `MediaSession` state transitions to avoid `STATE_BUFFERING` IPC storms, deduplicated `setCustomLayout` / quality badge IPC updates, and exposed live `HI-RES` / `HI-FI` quality badges classified from real track/output specs.
- **False `PCM 32-bit float` Warning (`OutputConfigurationUtils.kt`, `AudioRoutingController.kt`, `MusicService.kt`)**: Unified source-of-truth checks using persisted `pcmFloatModeEnabled` and `intentional16BitQuantization` flags so Hi-Res / FLAC / Hi-Fi tracks never falsely report 32-bit float as disabled.

### Fixed — Cold Start, Settings & About
- **Reliable First-Tap Cold Start (`PlaybackManager.kt`, `MainActivity.kt`)**: Wrapped initial Compose snapshot reads in `Snapshot.withoutReadObservation` to eliminate the cold-start `IllegalStateException` that required a second tap after `force-stop` (**verified `209 ms` cold launch** on Nothing Phone 2).
- **About & Settings Cleanup (`AboutActivity.kt`, `SettingsActivity.kt`)**: Removed the duplicate *"Check for updates"* entry from Settings (kept exclusively in About), split grouped Open Source License entries so every library displays its single exact `BuildConfig.LIB_*_VERSION`, and fixed clipped text on the Support button.
- **Updated Coil to `3.7.0` (`gradle/libs.versions.toml`, `MusicApplication.kt`, `AudioThumbnailFetcher.kt`, UI)**: Migrated image loading cleanly to `coil3` (`coil-compose` + `coil-network-okhttp` `3.7.0`).

### Verified (`Nothing Phone 2`, Android 16, `v2.4.2-testing`)
- **Live Android Auto In-Car Test (`REMOTE_SUBMIX`)**: Clean audiophile playback confirmed with **0** `FATAL EXCEPTION`, **0** `ANR`, **0** `ExoPlayer error` / `PlaybackException`, **0** `MediaSession` errors, and `Delayed writes: 0`.
- **Efficiency & 120 Hz Fluidity**: `0.0%` idle CPU, `7.6%` of 1 core during playback (`<1%` total), `111.5–141.5 MB PSS`, **`0.48%` jank** across `49,406` frames (`P50 8 ms`, GPU `P50 4 ms`), and **`209 ms` cold start**.

---

## [2.4.1] — `versionCode 28`

### Added
- **Channel-Aware OTA Updater with SHA-256 Verification (`AppUpdateManager.kt`, `AppUpdateAvailableSheet.kt`)**: Upgraded the integrated GitHub Releases updater (`full` flavor only; strictly disabled in `foss` / F-Droid):
  - **Stable & Pre-release Channels (`OtaVersion`, `OtaReleaseSelector`)**: Full SemVer + pre-release (`-develop`, `-testing`, `-beta`, `-rc`, `-alpha`) ordering with anti-downgrade protection and optional non-downgrade **"Switch to stable"** graduation button for pre-release testers.
  - **Atomic `.tmp` Download & Streaming SHA-256 Verification**: Downloads APKs to `cacheDir/updates/*.tmp` with 64 KB buffered streaming, verifies byte length and `.apk.sha256` release checksums via `MessageDigest` before atomic rename, and cleans up residual `.apk`/`.tmp` files automatically after startup.
  - **NAND-Friendly `.version` State & Expressive UI**: Flat `filesDir/.version` state file with 48-hour snooze ("Later"), zero redundant NAND writes when unchanged, Material 3 Expressive `LinearWavyProgressIndicator`, and `ON_RESUME` auto-launch after granting `ACTION_MANAGE_UNKNOWN_APP_SOURCES`.
- **Refactored About & Open Source Licenses (`AboutActivity.kt`)**: Rebuilt `AboutScreen` in Material 3 Expressive across all 4 theme modes (**System**, **Light**, **Dark**, **AMOLED**) featuring an active version/channel badge, integrated manual OTA update check card (`full` flavor), streamlined standalone attribution, and a structured **Open Source Licenses** section displaying every library's exact build-time version (`vX.Y.Z`) injected via `BuildConfig.LIB_*_VERSION`.
- **Expanded OTA Unit Tests (`AppUpdateManagerTest.kt`)**: Added pure-JVM tests for SemVer/pre-release ordering, anti-downgrade channel selection, 48 h snooze & NAND write-avoidance, `.apk.sha256` asset matching, and constant-time SHA-256 verification (**137 tests across 26 suites**).

### Changed & Performance
- **Expanded ART `speed-profile` (`app/src/main/baseline-prof.txt`)**: Upgraded AOT compilation rules to preload all `dev.azagra.music.**` classes and pre-compile hot paths across `dev.azagra.music.**`, Jetpack Compose (`runtime`, `ui`, `foundation`, `animation`, `material3`), Media3, Room 3, Coil, and OkHttp.
- **Toolchain & Library Updates (`gradle/libs.versions.toml`, `gradle.properties`)**: Updated **AGP `9.5.3`**, **Kotlin `2.5.0`**, **KSP `2.3.16`**, **AndroidX Core KTX `1.20.0`**, **Activity Compose `1.13.1`**, **Lifecycle `2.11.1`**, and **Kotlinx Coroutines `1.11.0`**, and enabled Gradle build caching and parallel execution.

---

## [2.4.0] — `versionCode 27`

### Added
- **Material 3 Expressive Home & Navigation Redesign (`ui/screens/`, `MainActivity.kt`)**: Rebuilt the main dashboard and navigation hierarchy using pure `MaterialTheme.colorScheme` tokens across all 4 theme modes (**System**, **Light**, **Dark**, and **AMOLED Pitch Black**), while keeping the Media3 + FFmpeg audio engine, 64-bit DSP, USB DAC Bit-Perfect output, Android Auto, and track quality badges 100% untouched:
  - **Expressive Top App Bar**: Scalloped `ExpressiveScallopLogo` (rotating smoothly only during active `RESUMED` playback without offscreen stencil FBO clipping), `Music` / `Música` title, dynamic Audio Output Route button, 4-mode theme toggle, and Settings shortcut.
  - **Top Artist Hero Card (`HeroSection.kt`)**: Tonal surface tinted asynchronously via `LruCache`-backed 64×64 artwork palette extraction (`rememberArtworkPalette`) paired with an organic morphing `MaterialShapes` cover cutout (`Path`/`Matrix` preallocated) and clean `TOP ARTIST` / `MOST PLAYED SONG` / `FAVORITE GENRE` hierarchy.
  - **Active Playing Track Card (`HeroSection.kt`)**: Clean rounded card under Top Artist displaying cached artwork, track title, artist, swipe-to-skip gestures, and `ScallopPlayPauseButtonWithProgress` (circular wavy Material 3 Expressive progress ring around play/pause) matching the compact `MiniPlayer`.
  - **Discovery Rows & Floating Bottom Capsule**: Flat `LazyColumn` Home layout with stable `key` and `contentType` across `Recommendations` (`LazyRow` cards), `Popular artists` (circular cached avatars), `Top Playlists`, `Genres`, and `Recently Added`, paired with a floating `ExpressiveBottomNavBar` capsule (`Home`, `Search`, `Library`).
- **Dynamic Audio Output Route Selector (`AudioOutputRouteComponents.kt`)**: Live `AudioDeviceCallback` + `PlaybackUiState` route button and `AudioOutputSelectorSheet` displaying context-aware icons (**Car** in Android Auto, **Bluetooth Audio** on A2DP/BLE speakers/earbuds, **Headphones** on wired/USB DAC sinks, **Speaker** on built-in output) and switching preferred `AudioDeviceInfo` routes seamlessly without interrupting active playback.
- **4-Mode Theme Switcher (`Theme.kt`)**: Added `nextAppThemeState` cycling `System → Light → Dark → AMOLED Pitch Black` directly from the header while preserving full contrast across tonal containers (`secondaryContainer`, `surfaceContainerLowest..Highest`) in AMOLED mode.
- **Cohesive Now Playing Controls (`PlayerComponents.kt`, `BottomSheets.kt`)**: Updated `FullPlayer` header and action layout (context pill, dynamic `AudioOutputRouteButton`, real-time Signal Path button, `[Equalizer | Favorite]` split pills, untouched `AudioQualityBadges`, wavy progress bar, stadium Play/Pause morph, Expressive `Shuffle / Repeat / Queue` pills, and `Lyrics` option in `PlayerOptionsBottomSheet`) and added localized strings across all **10 languages**.
- **Unit Tests (`HomePresentationLogicTest.kt`)**: Added 6 pure-JVM tests covering 4-mode theme state transitions and `classifyAudioRouteKind` priority (`ANDROID_AUTO > BLUETOOTH > HEADPHONES_DAC > SPEAKER`), bringing the suite to **133 tests across 26 test suites**.

### Performance
- **Native 120 Hz Display Mode & Sub-8 ms Frame Pipeline**: Added `requestHighRefreshRateDisplayMode()` in `MainActivity` (`preferredDisplayModeId`, `preferredRefreshRate`, `frameRateBoostOnTouchEnabled`, and Android 15/16 `requestedFrameRate`) to unlock true **120 Hz** rendering on devices such as Nothing Phone 2 (`NothingOS` / Android 16) while respecting user refresh-rate caps and Battery Saver.
- **Zero Per-Frame Tree Recompositions**: Isolated `progressProvider` and `expansionFractionProvider` reads strictly inside `graphicsLayer` and leaf composables (`FullPlayerProgressBarAndTimes` with 1 Hz `derivedStateOf` elapsed-seconds counter and `ScallopPlayPauseButtonWithProgress` with `.graphicsLayer()` RenderNode isolation), eliminated idle `InfiniteTransition` tickers when cinematic/vinyl spin modes are inactive, cached `SettingsManager` preferences across `ON_RESUME`, and downsampled Coil `ImageRequest`s across all Home sections. Verified on Nothing Phone 2 at 120 Hz (`fullRelease` AOT): **91.3% of frames ≤ 8 ms** (`0.24%–0.63%` jank, `0` slow bitmap uploads, UI P50 `0.66 ms`, RenderThread P50 `2.25 ms`, GPU P50 `3.35 ms`).

### Fixed
- **AMOLED Tonal Container Contrast (`Theme.kt`)**: Preserved `baseColorScheme.secondaryContainer` luminance in `useAmoledPitchBlack` mode so active chips and bottom sheets maintain crisp text/icon legibility.
- **Unit Test Fixture (`AppUpdateManagerTest.kt`)**: Fixed top-level `ReleaseAsset` reference in `AppUpdateManagerTest`.

---

## [2.3.0] — `versionCode 26`

### Added
- **Material 3 Expressive Equalizer Redesign (`ui/audio/`)**: Built a new modular audiophile equalizer and effects interface with dynamic Material You colors while keeping the 64-bit Double DSP, bit-perfect USB Direct output, and automatic Android Auto profile switching 100% untouched:
  - **Interactive Cubic Spline EQ Curve (`EqSplineCurveSlider.kt`)**: Smooth 10-band (64-bit) and 5-band (system) vertical sliders with cubic Bezier curve, subtle vertical gradient fill, exact 0.1 dB precision, 0.0 dB snap detent, and double-tap per-band reset.
  - **4 Curated Audiophile Profiles (`ParametricEqPresets.kt`)**: Streamlined preset picker to **Flat** (dynamic theme), **Ear BT** (`#4285F4` blue), **Hi-Res** (gold matching track badge), and **Android Auto** (`#A4C639` green, auto-applied hands-free on car connection), with full legacy preset ID fallback.
  - **Hero Equalizer Card & Live Route Banner (`HeroEqualizerSection.kt`)**: Unified top route banner showing active output, Bluetooth codec, and Bit-Perfect / 64-bit DSP status, inline Auto-Preamp and Crossfeed chips, and overflow menu (`⋮`) for engine switch, reset, and custom preset management.
  - **2×2 Rotary Arc Dials & Collapsible Effect Cards (`AudioEffectsSection.kt`, `RotaryEffectDial.kt`, `CollapsibleEffectCard.kt`)**: Tactile 240° rotary dials for Bass Boost, Virtualizer, Volume Boost, and bipolar Audio Balance, plus collapsible cards with discrete step sliders for Reverb, Dynamics, and Pitch / 432 Hz tuning.
- **Reorganized Audio Settings (`AudioSettingsActivity.kt`)**: Grouped all 26 audio settings into 4 clear Material 3 Expressive sections (*Output & Fidelity*, *Loudness & Real Quality*, *Playback & Automation*, *Streaming, Scrobbling & Extras*) with an `ActiveAudioRouteBanner` and quick Equalizer shortcut at the top.
- **Flip-to-Glyph Track-Change Cue (`NothingGlyphController.kt`)**: Replaced the continuous 1 Hz Glyph progress loop with a brief one-shot Channel C pulse on track change when resting face-down (one-shot gravity/accelerometer read, zero background sensor drain), automatically disabled in Battery Saver, below 20% battery, or in Android Auto, and hidden from Settings and Settings Search on non-Nothing devices.
- **Unit Tests**: Added `EqMathUtilsTest.kt` and expanded `AndroidAutoSessionTest.kt` with Flip-to-Glyph, Battery Saver, and 20% battery threshold tests.

### Changed
- **Dependencies & CI**: Upgraded Jetpack Compose BOM to `2026.12.00` (Compose `1.13.1`), AndroidX Biometric to `1.4.0`, migrated the pitch slider to Material 3 `1.5.0` `rememberSliderState`, and switched GitHub Actions SDK setup to `android-actions/setup-android@v4` (`platforms;android-37.1`, `build-tools;37.0.0`).

### Fixed
- **Cold-Start Crash in `PlaybackManager`**: Moved the `PowerPolicy.state` collector `init` block after all delegated `mutableStateOf` / `StateFlow` property declarations, preventing a startup `NullPointerException` in `isFullPlayerVisualizerEnabled`.
- **Truncated Remote Queue on Cold Start**: Updated `PlaybackManager.restorePlaybackState()` to include cached remote provider songs (Jellyfin/Subsonic/Ampache) alongside local songs and allow hydrating 1-song queues once the full library loads.
- **Notification Rate-Limit Shedding on Rapid Skips**: Cached `NotificationChannel` creation and coalesced rapid notification updates (260 ms minimum interval after initial `startForeground`) in `PlaybackNotificationController` to stay below Android's 5/sec limit.
- **Android Lint `AutoboxingStateCreation` & `StringFormatInvalid`**: Switched primitive Compose states in `PlaybackManager` to `mutableFloatStateOf`/`mutableIntStateOf` and marked `nothing_glyph_desc` as `formatted="false"`.

---

## [2.2.3] — `versionCode 25`

### Added
- **Dual Home Screen Widget Providers (`Music · Expressive` & `Music · Classic`)**: Registered a dedicated `ClassicMusicWidgetProvider` (`@xml/music_widget_classic_info`) alongside `MusicWidgetProvider` (`@xml/music_widget_info`) so both styles appear independently in Android's launcher widget picker, plus a direct **"Add to Home Screen"** (`requestPinAppWidget`) button in `WidgetCustomizationActivity`.

### Changed
- **Smooth Material 3 Expressive Wavy Progress Updates**: Refactored `WidgetRenderer` to render only the single variant matching each placed widget instance (~6× smaller Binder payload) and push ~15 KB wavy progress bitmaps via `AppWidgetManager.partiallyUpdateAppWidget()` every 350 ms (~3 fps, 24 phase steps) while playing with screen unlocked (5 s in power-save, 0 wakeups with screen off/locked/car).
- **Direct ExoPlayer Position & `onIsPlayingChanged` Widget Sync**: `PlaybackNotificationController` now reads track position/duration directly from `MusicService`'s `ExoPlayer` and `MusicService.onIsPlayingChanged` starts/stops the widget timer reliably regardless of how playback was triggered.
- **Refactored Technical Documentation**: Updated `docs/AUDIO-ENGINE.md`, `docs/ARCHITECTURE.md`, `docs/POWER.md`, `docs/FDROID.md`, `docs/QUALITY-ASSURANCE.md`, and `docs/BUILDING.md` to `v2.2.3`.

### Fixed
- **Portrait Widget Layout & Missing Output/Cast Icon**: Fixed `WidgetRenderer.resolveVariant()` to read portrait dimensions (`OPTION_APPWIDGET_MIN_WIDTH × OPTION_APPWIDGET_MAX_HEIGHT`) in portrait mode instead of `MIN_HEIGHT` (which caused 4×2 widgets to collapse into 4×1 `STRIP` and lose the top-right output/Cast button, equalizer, playlist, and favorite controls).
- **4×2 Settings Preview Parity**: Aligned the `WIDE` (4×2) live preview in `WidgetExpressiveSettings` with the actual 2-row `music_widget_expressive_wide.xml` layout.
- **Android Lint `LocalContextGetResourceValueCall`**: Replaced `context.getString(...)` inside `WidgetCustomizationActivity` with `stringResource(...)` for configuration-aware Compose strings.

---

## [2.2.2] — `versionCode 24`

### Performance
- **Screen-Off & Background UI Ticker Suspension**: Wrapped Compose progress and synchronized lyrics tickers in `MainActivity`, `CoverLyricsView`, `LyricsActivity`, `QuickPlayerActivity`, and `LyricsEditorSheet` with `repeatOnLifecycle(Lifecycle.State.STARTED)` (and gated lyrics tickers to `isPlaying`), eliminating main-thread wakeups and recompositions while the screen is off or the app is backgrounded (verified on Nothing Phone 2: main-thread CPU dropped from 3.7–9.5% to 0.80% of 1 core and total PSS from ~212 MB to ~152 MB).
- **Reduced Foreground State Writes**: Lowered periodic `savePlaybackState` writes in `MainActivity` from every 5 s to every 30 s while visible (`ON_PAUSE` continues to save immediately on exit).

### Fixed
- **Stalled Expressive Widget Progress Bar**: Switched `PlaybackNotificationController.startWidgetUpdateTimer()` to `PowerPolicy.state.collectLatest` and updated `PlaybackManager.updatePlayingState(true)` before starting the timer in `MusicService`, preventing transient track-transition/buffering states from permanently stopping widget progress updates while keeping 0 wakeups when screen is off or locked.
- **Clipped Widget Time Labels**: Removed the elapsed/total time row (`Chronometer` + total time) from the `wide`, `large`, and `tall` Expressive widget layouts and settings preview so the wavy progress bar renders cleanly without clipping.

---

## [2.2.1] — `versionCode 23`

### Added
- **Centralized Power, Thermal & Display Policy (`PowerPolicy.kt`)**: Reactive `StateFlow<PowerPolicyState>` tracking interactive screen, keyguard lock, UI foreground (`ActivityLifecycleCallbacks`), output route, Battery Saver, `PowerManager` thermal status, battery/charging state, metered network, and Android Data Saver.
- **In-Memory `LibraryCache` & Memoized Android Auto Index**: Single-load RAM cache (`LibraryCache.kt`) with O(1) `songsById` lookup, monotonic versioning, and 2 s debounced disk writes; `AndroidAutoBrowseDelegate` memoizes derived album/artist/folder/genre views with `String.CASE_INSENSITIVE_ORDER` to eliminate FLAC micro-stutters alongside GPS navigation.
- **Stable Streaming Cache Keys, `OkHttpDataSource` & `AdaptiveLoadControl`**: Added `StableAudioCacheKey` (strips rotating Subsonic/Jellyfin auth tokens while preserving quality/transcode params), migrated remote playback to `media3-datasource-okhttp` (`SharedHttpClient` with HTTP/2), added RAM-bounded `AdaptiveLoadControlFactory` (16/24/48/64 MB profiles with `prioritizeTimeOverSizeThresholds = false`), and added metered/Data Saver prefetch gating (`allowPrefetchOnMetered`).
- **Baseline Profile (`baseline-prof.txt` + `androidx.profileinstaller:1.4.1`)**: Ships a compiled ART `baseline.prof` pre-compiling startup, playback, 64-bit DSP, `LibraryCache`, Android Auto, EQ, and widget hot paths across app updates.
- **Smart Hardware Offload (`OffloadPolicy.kt`)**: Screen-off, local-only hardware offload policy (opt-in, off by default) that respects internal 64-bit DSP, USB Direct Bit-Perfect, Android Auto, visualizer, and crossfade, with ReplayGain attenuation routed via `player.volume` and clean PCM return when the screen wakes or effects activate.
- **Power & Performance Protocol (`docs/POWER.md`)**: Reproducible 30-minute screen-off ADB/Perfetto measurement protocol and codebase audit.

### Changed
- **Zero-Polling Playback Engine**: Replaced the 200 ms `startCrossfadeMonitor()` loop with event-driven crossfade scheduling, `onPositionDiscontinuity` loop detection, monotonic `ScrobbleTimeTracker`, and ≤ 1 Hz Nothing Glyph updates; switched `ExoPlayer` to dynamic `C.WAKE_MODE_LOCAL` for local files (`WAKE_MODE_NETWORK` only for HTTP/HTTPS/RTSP); flushed listening stats every 60 s instead of 1 Hz `SharedPreferences` writes.
- **Visualizer, Widget & Background Analysis Efficiency**: Gated `Visualizer` via `PowerPolicy` (UI foreground + unlocked screen, ≤ 20 Hz FFT-only, stops on `ACTION_SCREEN_OFF`); adaptive widget refresh (1 s / 5 s power-save / 0 screen-off or car), quantized `WidgetProgressRenderer` bitmap cache, removed `runBlocking` in `MusicWidgetProvider`, and paused `AudioAnalysisManager` on car playback / thermal ≥ `MODERATE` / Battery Saver / < 20 % unplugged.
- **DSP 64-Bit Hot Loop Optimization (`HiResDspAudioProcessor`)**: Flattened biquad coefficients and states into `DoubleArray`s, lifted encoding dispatch out of sample loops, added bulk buffer fast paths (bit-for-bit identical output verified by `HiResDspEquivalenceTest`).
- **Hands-Free Car / Android Auto EQ & CI Hygiene**: Tuned `Car / Android Auto` EQ curve (`+3.0 / +4.5 / 0.0 / -0.5` + Nothing Ear mids/highs), auto-switched on Android Auto even when headphone EQ is active, added 800 ms Bluetooth reconfigure debounce, added `onTrimMemory`, added 2.5 s `"now playing"` debounce + `SubsonicClient` reuse + batch scrobble builders, and limited `fdroid-check.yml` to `master` PRs, `v*` tags, and manual dispatch.

### Fixed
- **Android Auto Car Session Drop on Wireless BT**: Prevented `connectedCarControllers.clear()` from clearing active Android Auto sessions when A2DP/BLE devices connect simultaneously.
- **Artwork Lookup I/O**: Replaced `MusicProvider` JSON reparsing in `ArtworkContentProvider.resolveSong` with O(1) `LibraryCache.findSongById` + 30 s negative cache.

---

## [2.2.0] — `versionCode 22`

### Added
- **Unified Audio Quality Tier & Hi-Res Criterion (Phase 1)**: Centralized Hi-Res / Hi-Fi / HQ classification into `AudioQualityTier.classify(...)` across local scanning, URI resolution, remote providers (Subsonic, Jellyfin, Ampache), player badges, and Audio Details, with a new **Strict** vs **Catalog** (24-bit / 44.1 kHz) Hi-Res criterion in Audio Settings.
- **Adaptive Bit-Depth Policy, 16-Bit TPDF Dithering & Lossy Headroom (Phase 2)**: Added `OutputDepthPolicy`, allocation-free `xorshift64` TPDF dithering with `roundToInt()` quantization in `HiResDspAudioProcessor` when targeting 16-bit outputs (Android Auto / 16-bit Bluetooth codecs) from 24-bit/float sources, and configurable lossy headroom (`-1.5 dB` default) while keeping direct USB bit-perfect output untouched when DSP is off.
- **Pure-Kotlin ITU-R BS.1770-4 / EBU R128 ReplayGain & Room v9 Cache (Phase 3)**: Added ReplayGain & Opus R128 tag reading (`ReplayGainTagReader`), streaming BS.1770-4 loudness + 4x oversampled true-peak analyzer (`LoudnessAnalyzer`), Room v9 `AudioAnalysis` entity (`AutoMigration(8 → 9)`), priority background scanner (`AudioAnalysisManager`) with charging-only throttling and live progress in Settings, and a 64-bit ReplayGain DSP stage before EQ with 5–20 ms smooth gapless ramps and independent crossfade gains.
- **Real Quality Analyzer & Quality Report (Phase 4)**: Added `AudioQualityAnalyzer` (3 × 10 s windows, 24-bit zero-padding detector, 8192-point Hann radix-2 FFT spectral cutoff detector) with heuristic **Real Quality Hint** card in Audio Details and a filterable **Quality Report** in Audio Settings.
- **Adaptive Material 3 Expressive Widget**: Rebuilt home screen widget (`dev.azagra.music.widget`) with 6 adaptive layouts (`strip`, `circle`, `square`, `wide`, `large`, `preview`), animated wavy progress, Cast shortcut, instant favorite heart sync, and live customization screen.
- **Opt-In GitHub Releases In-App Updater (`full` flavor)**: Added `AppUpdateManager` + `AppUpdateAvailableSheet` checking `azagramac/music-app-android` releases, showing release notes, and downloading + handing off the APK to Android's package installer only when the user accepts (excluded from `foss` / F-Droid builds via `BuildConfig.HAS_IN_APP_UPDATER`).

### Fixed
- **False Bluetooth LDAC / Android Auto Downsampling Warning**: Added reliable sample-rate detection in `OutputConfigurationUtils` so devices reporting empty or generic mixer rates no longer trigger false downsampling alerts.
- **Zero-Bias TPDF Rounding & Widget Layout Polish**: Fixed TPDF truncation bias around 0 LSB, prevented `2x4` widget distortion, and resolved Material 3 `1.5.0` `Slider` deprecation warning.

---

## [2.1.1] — `versionCode 21`

### Added
- **F-Droid `foss` Flavor & `full` Flavor Isolation**: Split Gradle `distribution` flavors into `full` (GitHub Releases with Nothing Glyph SDK) and `foss` (100% FOSS build with no-op `NothingGlyphController` stub, no `glyph-matrix-sdk-2.0.aar`, and `BuildConfig.HAS_NOTHING_GLYPH` UI gating).
- **Dedicated F-Droid FOSS CI Workflow (`.github/workflows/fdroid-check.yml`)**: Automatically strips the proprietary AAR, runs all 47 JVM unit tests on `foss`, builds an unsigned `:app:assembleFossRelease` APK without keystore, and audits the merged manifest via `aapt2`.
- **F-Droid Documentation & Store Assets**: Added [`docs/FDROID.md`](docs/FDROID.md) with the `fdroiddata` recipe and localized screenshots under `fastlane/metadata/android/{en-US,es-ES}/images/phoneScreenshots/`.

### Changed
- **Conditional Release Signing & Repository Scoping**: Release signing fail-fast now activates via `-PrequireReleaseSigning=true` (enabling unsigned F-Droid builds), and `jitpack.io` is scoped exclusively to `com.github.philburk` (transitive `jsyn` dependency of `media3-exoplayer-midi`).
- **Unified Fastlane Changelogs**: Consolidated `en-US/changelog/` into `en-US/changelogs/` and added Lune/Twelve attribution to store descriptions.

### Fixed
- **Spanish UI Typos**: Fixed `haptic_vibration` («Vibración háptica») and `author_fork_desc` («mantenido y desarrollado por») in `values-es/strings.xml`.

---

## [2.1.0] — `versionCode 20`

### Added
- **64-Bit DSP Fallback for 5-Band Graphic Equalizer & Extra Bass**: Automatically falls back to the internal 64-bit Float `HiResDspAudioProcessor` with 10 built-in 5-band presets whenever `AudioFlinger` rejects native `Equalizer`/`BassBoost` (`status -38` on LineageOS / custom ROMs), skipping repeated AudioFX retries once active.
- **Lightweight DI & Reactive Playback State**: Introduced `AppContainer` (`dev.azagra.music.core.AppContainer`, wired in `MusicApplication`) and `@Immutable` `PlaybackUiState` (`StateFlow<PlaybackUiState>` on `PlaybackManager`).
- **Modular `MusicService` Delegates (`dev.azagra.music.playback`)**: Extracted `AndroidAutoBrowseDelegate`, `AudioRoutingController`, and `PlaybackNotificationController` from `MusicService`.
- **Upgrade Documentation**: Added [`docs/UPGRADE-2.1.0.md`](docs/UPGRADE-2.1.0.md) covering the `v2.0.3 → v2.1.0` upgrade.

### Changed
- **Package Reorganization (Phase 4)**: Moved 16 pure classes from `tools/` into `playback/`, `library/`, and `core/` while preserving manifest entry points and full backwards compatibility.
- **Android Lint & Compose Performance Overhaul**:
  - Reduced Android Lint **Errors from 251 to 0** (`LocalResources.current`, `RemoteViews` `UseAppTint`, `StringFormatInvalid` & `StringFormatCount` across locales).
  - Reduced Compose **Hints from 58 to 0** (`mutableIntStateOf`/`mutableFloatStateOf`, `Modifier` parameter order, `LocalWindowInfo.current.containerSize`, `graphicsLayer`, `derivedStateOf`, `Set<Long>`).
  - Resolved **328 Kotlin & platform warnings**: 209 `UseKtx` migrations, 90 `ObsoleteSdkInt` cleanups for `minSdk = 33` (preserving API 34/35+ checks), `mipmap-anydpi-v26` → `mipmap-anydpi`, `values-v31/colors.xml` merged into `values/colors.xml`, plus `ApplySharedPref`, `SwitchIntDef`, `AutoboxingStateValueProperty`, and `EmptySuperCall`.
- **Equalizer Tuning & UX**: Added an inline toggle switch to the Graphic Equalizer card, allowed independent Extra Bass toggling, fixed the Equalizer off label, and rebalanced the *Nothing Ear* 10-band parametric EQ preset curve.

### Security
- **Uniform Cleartext HTTP Guard**: Enforced `CleartextGuardInterceptor` consistently across ExoPlayer (`MusicService`), Coil (`MusicApplication`), and `ArtworkContentProvider`.
- **Local `MusicBinder` IPC Hardening**: Restricted local `MusicBinder` binding in `MusicService.onBind` strictly to same-UID callers while preserving Media3 `MediaLibraryService` external binding.
- **Secure Password Fields**: Migrated Compose password inputs to Material 3 `OutlinedSecureTextField`.

### Fixed
- **Graphic Equalizer & Direct Output Interoperability**: Pre-allocated `ExoPlayer` `audioSessionId` and automatically switched the audio sink from 32-bit Float / Direct Output to standard PCM when legacy Android `AudioEffect`s are active (keeping 32-bit Float & Bit-Perfect USB DAC intact when legacy FX are off or using 10-band 64-bit DSP).
- **Bluetooth A2DP & AudioFX Log Hygiene**: Guarded `BluetoothA2dp.getCodecStatus()` against null when no Bluetooth device is connected in `BluetoothAudioInspector` and cleaned up noisy unavailable `Virtualizer`/`ReverbEffect` logs.
- **Localization Format Strings**: Fixed `%1$d` placeholders in `contributions_count` (8 locales), `formatted="false"` on `ai_local_learning_desc`, and `%d` format consistency in Arabic `card_play_count_single`.

---

## [2.0.3] — `versionCode 19`

### Added
- **Centralized Safe Execution (`dev.azagra.music.core.SafeExecution`)**: Added `runSafeCatching`, `runSafeOrNull`, `runSafeOrDefault`, and `runSafeUnit` (with `SafeExecutionTest`) guaranteeing that `CancellationException` and JVM `Error`s are never swallowed and every caught failure is logged via `Log.w`.
- **Modular Domain Settings (`dev.azagra.music.settings`)**: Split monolithic `SettingsManager` (963 lines) into 5 domain stores (`AudioSettingsStore`, `AppearanceSettingsStore`, `LibrarySettingsStore`, `WidgetSettingsStore`, `ScrobbleSettingsStore`) behind a 100% backwards-compatible delegation facade + `SettingsStoresTest`.
- **Android Lint CI & Commit-Based Releases**: Added `:app:lintRelease` with HTML/XML report artifacts and automatic commit-based GitHub Release notes to `.github/workflows/release.yml`.
- **Modular Technical Documentation**: Reorganized project documentation into `docs/` (`ARCHITECTURE.md`, `AUDIO-ENGINE.md`, `SECURITY.md`, `INTEGRATIONS.md`, `QUALITY-ASSURANCE.md`, `BUILDING.md`) alongside `CHANGELOG.md` and `CONTRIBUTING.md`.

### Changed
- **Modernized Dependencies & SDKs**: Upgraded Jetpack Compose BOM to `2026.11.01`, Material 3 to stable `1.5.0`, OkHttp to `5.5.1`, raised `minSdk` to `33` (Android 13+), and updated `compileSdk` to `37.1` (`minorApiLevel = 1`).
- **Zero `!!` & Zero Silent Catches**: Removed all 35 `!!` non-null assertions across 12 files, replaced all 44 empty `catch` blocks across 13 files, and ensured native `MediaMetadataRetriever` / `MediaExtractor` cleanup in `finally` blocks.

### Fixed
- **Encrypted Remote Providers Cold-Start `401`**: Added hardware-backed Android Keystore runtime key (`music_vault_auto_key`) in `CredentialVault` so Jellyfin, Subsonic, Ampache, Scrobbling, and Android Auto authenticate transparently on cold start while preserving biometric/password gates for sensitive actions (server edits, scrobbling secrets, security settings, and backups).
- **Widget Customization Lint**: Replaced `context.resources.configuration.uiMode` with `isSystemInDarkTheme()` in `WidgetCustomizationActivity`.

---

## [2.0.2] — `versionCode 18`

### Changed
- **Service Resilience & Battery**: Hardened `MusicService` with `SupervisorJob()` + `CoroutineExceptionHandler` and replaced manual `PowerManager.WakeLock` with ExoPlayer `C.WAKE_MODE_NETWORK`.
- **Fast Subsonic / Navidrome Sync**: Replaced N+1 album fetching with paginated `search3.view`, bounded concurrent fallback (`Semaphore(6)`), `getScanStatus.view` incremental checks, and `SharedHttpClient`.
- **UI Lifecycle & Startup**: Migrated all 16 Compose `StateFlow` collectors to `collectAsStateWithLifecycle()` and re-enabled ART Baseline Profiles.
- **Direct Output Diagnostics**: Added fallback logging and unit test coverage for `DirectOutputAudioSink` Media3 reflection fields, and polished `AboutActivity`.

---

## [2.0.1] — `versionCode 17`

### Added
- **Optional Credential Encryption Vault (`dev.azagra.music.security`)**: AES-256-GCM + PBKDF2-HMAC-SHA256 vault with Master Password and `BiometricPrompt` (`CryptoObject`) unlock in Privacy Settings + `CredentialSecurityTest`.
- **Network Cleartext Guard**: `CleartextGuardInterceptor` blocking public cleartext HTTP while allowing HTTPS and local LAN/VPN NAS servers with UI warnings and explicit confirmation for Subsonic legacy auth.

### Security
- Excluded sensitive provider, vault, and scrobbling `SharedPreferences` from `backup_rules.xml` and `data_extraction_rules.xml`.
- Hardened exported `MusicService.onConnect` controller validation and `ArtworkContentProvider` caller checks.
- Enforced fail-fast release signing in `app/build.gradle.kts` and separated `develop` (Pre-release) vs `master` (Latest) CI channels.
- Replaced Monero (XMR) donation option with Tron (TRX) across all 10 languages.

---

## [2.0.0] — `versionCode 16`

### Added
- **Audiophile Media3 + FFmpeg Core**: Dual Media3 ExoPlayer `1.11.1` with true gapless playback, NextLib FFmpeg (`arm64-v8a`) + MIDI decoders, `DirectOutputAudioSink` (32-bit Float & Android 14+ `MIXER_BEHAVIOR_BIT_PERFECT`), and 64-bit Float `HiResDspAudioProcessor` (10-band ISO EQ, 9 AutoEQ presets, Auto-Preamp + `tanh` limiter, BS2B Crossfeed, TPDF Dither).
- **Signal Path & Bluetooth Telemetry**: Live Signal Path diagnostics (`AudioDetailsBottomSheet`) and real-time `BluetoothAudioInspector` (LDAC, LHDC, aptX HD/Adaptive, LC3, Opus, AAC, SBC).
- **Self-Hosted Streaming, Android Auto & Nothing Glyph**: Native Subsonic/Navidrome, Jellyfin, and Ampache clients (`format=raw` + `SimpleCache`), multi-target `ScrobbleManager`, full Android Auto `ArtworkContentProvider` + car-only Hi-Res badges + ES/EN voice search, `.cue` sheet splitting, and `NothingGlyphController`.
- **Upstream Foundation**: Incorporates the full **Lune `v1.5.7`** UI/UX feature set and audiophile concepts from **Twelve (LineageOS 24.0)**.
