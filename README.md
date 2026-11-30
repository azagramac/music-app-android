<div align="center">
  <img src="fastlane/metadata/android/en-US/images/featureGraphic.png" alt="Music banner" />
  <br><br>
  <h1>Music / Música</h1>
  <p align="center">
    <img src="https://img.shields.io/badge/Version-v2.0.0-6750A4?style=for-the-badge" />
    <img src="https://img.shields.io/badge/Android-API%2024%2B%20(Android%2016%20Ready)-green?style=for-the-badge&logo=android&logoColor=white" />
    <img src="https://img.shields.io/badge/ABI-arm64--v8a-blue?style=for-the-badge&logo=arm&logoColor=white" />
    <img src="https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" />
    <img src="https://img.shields.io/badge/Audio-32%2F64--bit%20Float%20%2B%20FFmpeg-orange?style=for-the-badge" />
    <img src="https://img.shields.io/badge/License-GPL--3.0-red?style=for-the-badge" />
  </p>
  <p align="center">
    <b>Music</b> (<i>Música</i> in Spanish, package <code>dev.azagra.music</code>) is an audiophile music player for Android built with Jetpack Compose, Material 3 Expressive, and Media3 ExoPlayer.
    Maintained by <a href="https://github.com/azagramac"><b>Joselazagra (@azagramac)</b></a> as a fork of <b>Lune (v1.5.7)</b> enhanced with features from <b>Twelve (LineageOS 24.0)</b>, high-precision 32/64-bit audio processing, bundled FFmpeg decoders, Hi-Res Bluetooth telemetry, Android Auto integration, self-hosted lossless streaming, and optional Nothing Phone Glyph Interface support.
  </p>
</div>

---

## Table of Contents

- [About This Fork](#-about-this-fork-origin--lineage)
- [Privacy & Architecture](#-privacy--architecture)
- [Key Features & Audio Processing](#-key-features--audio-processing-improvements)
- [Nothing Phone Glyph Interface](#-nothing-phone-glyph-interface-support)
- [Supported Formats](#-supported-formats)
- [Technical Specifications](#-technical-specifications)
- [Libraries & SDKs Used](#-libraries--sdks-used)
- [Screenshots](#-screenshots)
- [Local Build & Testing](#-build-requirements--local-build)
- [CI/CD — Automated Release & Telegram Delivery](#-cicd--automated-release--telegram-delivery)
- [Documentation & Governance](#-documentation--governance)
- [Author & Credits](#-author--credits)

---

## 🧬 About This Fork (Origin & Lineage)

- **Built upon [Lune v1.5.7](https://github.com/MrDemonc/Lune) by MrDemonc**: Special thanks to the original creator of Lune, whose codebase, Material 3 Expressive visual language, Equalizer cards, Volume Boost, App Icon switcher, Home/Resume dashboard, Cover Lyrics, offline AI mixes, blur engine, and widget architecture form the foundation of this project.
- **Ported from [Twelve (LineageOS 24.0)](https://github.com/LineageOS/android_packages_apps_Twelve)**: Incorporates audiophile architecture concepts from Twelve — including `OutputConfiguration` signal-path diagnostics, exclusive Direct Output / Bit-Perfect USB routing (`AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT`), Subsonic/Navidrome/Jellyfin/Ampache remote provider support, double-note adaptive emblem geometry, and playback refinements.
- **Original Audio & Hardware Additions**: Adds a 64-bit floating-point internal DSP pipeline (`HiResDspAudioProcessor`), bundled `arm64-v8a` FFmpeg software decoding (`nextlib-media3ext`), live Bluetooth A2DP Hi-Res codec telemetry (`BluetoothAudioInspector`), Android Auto browse artwork provider + Hi-Res metadata badges, `.cue` sheet splitting, scrobbling, Smart Sleep Timer, and Nothing Phone Glyph integration (`NothingGlyphController`).
- **Versioning Policy**: Uses Semantic Versioning (`MAJOR.MINOR.PATCH`, currently `2.0.0` / `versionCode 16`) — `MAJOR` for major architectural releases, `MINOR` for new features, and `PATCH` for bugfixes/hotfixes.

---

## 🔒 Privacy & Architecture

- **Zero Trackers & Zero Ads**: No analytics SDKs, no cloud telemetry, no crash reporters, and no advertisements.
- **100% Offline Local Playback & On-Device AI**: Local library playback and habit-based AI mixes (`MusicAiEngine`) run strictly on-device with zero accounts or cloud dependencies, and include a one-tap habit reset under Privacy settings.
- **User-Controlled Network Access**: `INTERNET` is used strictly when you explicitly configure self-hosted media servers (Subsonic / Navidrome / Jellyfin / Ampache), remote audio streams, or scrobbling (ListenBrainz / Last.fm).
- **Open Source (GPL-3.0)**: Full Kotlin & Jetpack Compose source code open for inspection.

---

## ✨ Key Features & Audio Processing Improvements

### 🎧 Audiophile Audio Engine (Media3 + FFmpeg)
- **32-bit Float Output & Direct Bit-Perfect Routing**: Enabled by default via `DirectOutputAudioSink` using `AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT` on Android 14–16 for USB DACs and wired headphones, while automatically skipping exclusive mixer locks on Bluetooth A2DP, Android Auto wireless (`TYPE_REMOTE_SUBMIX` / `TYPE_IP`), and automotive/USB accessory routes (`TYPE_USB_ACCESSORY` / `TYPE_BUS`).
- **Pure Stereo Signal Attributes**: Sets `C.SPATIALIZATION_BEHAVIOR_NEVER` when in-app spatial audio is disabled, preventing Android 15/16 system spatializers from altering stereo playback in Android Auto or Hi-Res headphones.
- **Real Gapless Playback & Automix/Crossfade**: Dual-player architecture (`exoPlayer` + `secondaryPlayer`) supporting seamless gapless transitions as well as configurable crossfade/automix ramps.
- **Bundled FFmpeg Decoders (`nextlib-media3ext`)**: Native FFmpeg fallback (`EXTENSION_RENDERER_MODE_ON`) compiled for `arm64-v8a` extending playback to **FLAC, ALAC, WAV, AIFF, DSD (`.dsf`/`.dff`), APE, WavPack (`.wv`), TrueHD, AC-3, E-AC-3, DTS, Opus, Vorbis, AAC, MP3, WMA, and MIDI**.
- **Hardware Offload & Skip Silence**: Configurable audio offload (automatically avoided when Direct Output is active) and optional silence skipping.
- **Signal Path Diagnostics**: Live Signal Path sheet (`AudioDetailsBottomSheet`: `Source` → `Transcoding / DSP` → `Hardware Output Device`) showing sample rate, bit depth, bitrate, channels, DSP bypass/active status, Bluetooth codec, and Android Auto state.

### 🎛 64-bit Float Internal DSP, Expressive Equalizer & Volume Boost
- **Material 3 Expressive Equalizer (`EqualizerActivity` & `EqBottomSheet`)**: Modern card-based equalizer UI with blur backdrop support, custom preset saving, and independent control over internal 64-bit Float DSP and Android AudioFX stages.
- **Precision 10-Band ISO Parametric EQ (`HiResDspAudioProcessor`)**: Double-precision (`64-bit` float) biquad peaking and shelf filters (31 Hz – 16 kHz) running over PCM Float / 32-bit / 24-bit / 16-bit streams.
- **Auto-Preamp & Soft Anti-Clipping Limiter**: Automatically attenuates headroom for positive EQ boosts and applies a smooth `tanh` soft limiter above `0.98` full scale to avoid digital or intersample clipping.
- **TPDF 16-bit Dithering**: Triangular probability density function dithering applied whenever DSP processing outputs to 16-bit PCM.
- **Built-in AutoEQ & Headphone Presets (`ParametricEqPresets`)**: *Flat*, *Harman Over-Ear*, *Harman IEM*, *Nothing Ear*, *Hi-Res Clarity*, *Warm Audiophile*, *Deep Bass*, *Vocal Focus*, and *Car / Android Auto*.
- **BS2B Headphone Crossfeed**: *Gentle (Hi-Fi)*, *Standard (Meier)*, and *Warm (Chu Moy)* crossfeed filters, automatically bypassed while connected to Android Auto.
- **True Bit-Perfect Bypass**: When Float EQ is off/flat and Crossfeed is off, `HiResDspAudioProcessor` returns `AudioFormat.NOT_SET` so ExoPlayer bypasses the DSP stage completely.
- **Hardware Volume Boost (`LoudnessEffect` + `VolumeBoostDialog`)**: Hardware-backed `LoudnessEnhancer` extra volume boost with smooth gain transitions and dynamic hearing/speaker safety warnings.
- **24/32-bit Stereo Balance (`BalanceAudioProcessor`) & System AudioFX**: Zero-bypass centered stereo balance alongside optional Android System EQ, Bass Boost, Spatial Audio / Virtualizer, Reverb (`ReverbEffect`), Multi-band Dynamics Processor (`DynamicsEffect`), Speed/Pitch control, and external AudioFX session support.

### 📡 Bluetooth Hi-Res & Android Auto
- **Live Bluetooth A2DP Codec Inspector (`BluetoothAudioInspector`)**: Reads Android 15/16 `extendedCodecType` (with clean legacy fallback on Android 10–14) to inspect **LDAC, LHDC, aptX, aptX HD, aptX Adaptive, LC3, Opus, AAC, and SBC**, sample rate, and bit depth without requiring invasive prompts.
- **Now Playing Live Badges (`AudioQualityBadges`)**: Displays real-time pills (`LDAC 96k/24b`, `LHDC`, `ANDROID AUTO`, `BIT-PERFECT`) plus an amber warning (`SBC ↓` / `AAC ↓`) when a Hi-Res/Hi-Fi track is transmitted over a lossy Bluetooth codec.
- **Stabilized Smart Output Profile Routing & Auto-Resume**: Avoids redundant `AudioTrack`/`TrackSelector` resets when output state hasn't changed, recovers cleanly when exiting Car Mode or connecting Bluetooth headsets, supports pinning a **Preferred Output Device**, and includes configurable **Auto-Resume** (0–5 s delay) for Bluetooth and Android Auto.
- **Full Android Auto Browse Art & Quality Metadata**:
  - Exported read-only `ArtworkContentProvider` (`content://dev.azagra.music.artwork/song/<id>`) extracting embedded tags, MediaStore thumbnails, folder covers, and remote art into a bounded `384×384` JPEG disk cache for **Recents, Songs, Albums, Artists, Genres, Folders, Favorites, Playlists, Remote Servers, and Search**.
  - **Android Auto-only Metadata Badges**: Displays detailed quality in Now Playing (`Animals • HI-RES FLAC 24/96`, `HI-FI FLAC 16/44.1`, `HI-RES DSD64`) and compact tags in browse lists (`Pink Floyd • HI-RES FLAC`) solely while connected to Android Auto, leaving in-app/phone metadata and scrobbling untouched.
  - Spanish & English voice search normalization (`"pon "`, `"reproduce "`, `"play "`, etc.).

### ☁️ Remote Servers, Offline Cache & Scrobbling
- **Self-Hosted Providers (`ProvidersActivity`)**: Connect to **Subsonic / Navidrome** (`SubsonicClient`), **Jellyfin** (`JellyfinClient`), and **Ampache** (`AmpacheClient`) with **Raw Lossless Streaming (`format=raw`)** enabled by default.
- **Smart Offline Cache (`RemoteAudioCacheManager`)**: Media3 `SimpleCache` with configurable limits (Off, 512 MB, 1 GB, 2 GB, 5 GB) and gapless next-track prefetching.
- **Scrobbling & Sync (`ScrobbleManager`)**: Supports **Subsonic / Navidrome** (`scrobble.view` & two-way `star.view` favorites), **ListenBrainz**, **Last.fm**, and Android scrobbler broadcasts (Pano Scrobbler / Simple Last.fm Scrobbler).

### 📚 Library, Home, On-Device AI, Lyrics & Customization
- **Home (`ResumeScreen`) & Offline AI Mixes (`AiMixesScreen`)**: Redesigned **Home / Inicio** dashboard with animated `HeroSection`, personalized recommendations, Top Artists, Top Genres, Playlists, and Recently Added sections, paired with a 100% offline local `MusicAiEngine` for contextual mixes.
- **`.cue` Sheet Splitting & Multi-Disc Indexing (`CueSheetParser`)**: Splits single-file CD rips (`.flac`, `.wav`, `.ape`, `.wv` + `.cue`) using ExoPlayer `ClippingConfiguration`, alongside `ALBUM_ARTIST`, `DISCNUMBER`, and legacy charset auto-detection (`CharsetUtils`).
- **Folder Browser, Hidden Songs & Short Audio Filter**: Dedicated `FolderBrowserActivity` to include/exclude storage folders, `HiddenSongsActivity` to hide tracks without deleting files, and a configurable **Short Audio Track Filter** (`FilterDurationDialog`, e.g., skipping clips shorter than 10–60 s).
- **Synchronized & Cover Lyrics (`CoverLyricsView`, `LyricsActivity`, `LyricsEditorSheet`)**: Line- and word-synchronized `.lrc` parser (`LyricsParser`), **Cover Lyrics overlay directly on the Full Player cover**, click-to-seek, in-app `.lrc` editor, and JSON lyrics backup/restore (`LyricsStorageManager`).
- **App Icon Switcher (`AppIconManager`)**: Switch between **Default**, **Dynamic Material You**, **Monochrome White**, and **Monochrome Black** launcher icons directly from Customization settings.
- **Offline Update Changelog Sheet (`ChangelogManager` + `UpdateChangelogSheet`)**: Displays what's new automatically after an app update using bundled offline release notes (`fastlane/metadata/android/en-US/changelog/<versionCode>.txt`).
- **Smart Sleep Timer & Custom Repeat**: Preset and custom sleep timers (`CustomSleepTimerDialog`), **"End of current track"** mode, **10-second smooth fade-out**, and custom repeat count (`CustomRepeatDialog`).
- **Material 3 Expressive UI, Widgets & 10 Languages**: Searchable Settings (`SettingsActivity`), `QuickPlayerActivity` for playing audio directly from file managers, dynamic Material You / AMOLED Pitch Black / custom color palettes, RenderEffect blur (`AppBlurBackdrop`), cover gradient mode (`PlayerGradientBackground`), custom fonts, waveform visualizer, playlist JSON backup/restore (`PlaylistBackupManager`), 3 resizable home screen widget layouts (`music_widget_layout`, `2x2`, `2x3`), and **10 localized languages** (`en`, `es`, `pt-BR`, `fr`, `zh`, `de`, `ru`, `fa`, `ar`, `pl`).

---

## 💡 Nothing Phone Glyph Interface Support

Music optionally integrates Nothing's official `glyph-matrix-sdk-2.0.aar` (`NothingGlyphController`, disabled by default in **Audio Settings**):

- **Supported Hardware**: Tailored for **Nothing Phone (2) (`22111`)** and compatible Nothing models (`20111`, `23111`, `23113`, `24111`) running Android 13–16 (`NothingOS 4.1` / Android 16 verified). Safely degrades to a no-op on non-Nothing devices.
- **Display Modes**:
  - **Track Progress**: Shows real-time playback progress along the Phone (2) C1 Glyph LED strip.
  - **Subtle Ambient Pulse**: Gently pulses during active playback and powers down cleanly when paused/stopped.
- **Smart Android Auto Suppression**: Automatically suppresses and powers off the Glyph (`gm.turnOff()` + `gm.closeSession()`) while connected to Android Auto so rear phone LEDs never distract while driving, and immediately resumes Glyph operation when switching back to Bluetooth headphones (e.g., *Nothing Ear 3*) or wired audio.

---

## 🎵 Supported Formats

### Lossless & Hi-Res Audio
| Format | Extensions / Container | Decoder Path | Notes |
|---|---|---|---|
| **FLAC** | `.flac` | MediaCodec / FFmpeg (`nextlib-media3ext`) | Up to 24-bit/32-bit, 192 kHz+; Hi-Res / Hi-Fi badge classification |
| **ALAC** | `.alac`, `.m4a` | FFmpeg (`nextlib-media3ext`) / MediaCodec | Container inspection distinguishes ALAC from AAC inside `.m4a` |
| **WAV** | `.wav` | Raw PCM / Media3 / FFmpeg | Uncompressed PCM 16/24/32-bit & float + WAV INFO/ID3 metadata & art |
| **AIFF** | `.aif`, `.aiff` | FFmpeg / MediaExtractor | Uncompressed Apple PCM lossless audio |
| **DSD** | `.dsf`, `.dff` | Media3 / FFmpeg | Classified as Hi-Res audio (`DSD64` / `DSD128` / `DSD256`) |
| **Monkey's Audio** | `.ape` | FFmpeg (`nextlib-media3ext`) | Compressed lossless |
| **WavPack** | `.wv` | FFmpeg (`nextlib-media3ext`) | Hybrid / lossless compression |
| **Dolby TrueHD** | `audio/truehd` | FFmpeg (`nextlib-media3ext`) | Lossless high-bitrate surround/stereo stream |

### Lossy, Surround & Synthesizer Audio
| Format | Extensions / Codec | Decoder Path | Notes |
|---|---|---|---|
| **MP3** | `.mp3` | MediaCodec / FFmpeg | CBR & VBR |
| **AAC** | `.aac`, `.m4a` | MediaCodec / FFmpeg | LC-AAC / HE-AAC |
| **Opus** | `.opus` | MediaCodec / FFmpeg | High-efficiency low-latency audio |
| **Ogg Vorbis** | `.ogg` | MediaCodec / FFmpeg | Software & hardware decoding |
| **WMA** | `.wma` | FFmpeg (`nextlib-media3ext`) | Windows Media Audio |
| **AC-3 / E-AC-3 / DTS** | `ac3`, `eac3`, `dts` | FFmpeg (`nextlib-media3ext`) | Fallback surround/stereo stream decoding |
| **MIDI** | `.mid`, `.midi` | `media3-exoplayer-midi` | Bundled MIDI synthesizer playback |

### Cue Sheets, Lyrics, Output Precision & Codecs
- **Cue Sheets (`.cue`)**: Multi-track single-file CD image splitting (`FLAC`/`WAV`/`APE`/`WV` + `.cue`), `INDEX 01 MM:SS:FF`, `REM DISCNUMBER`, `REM GENRE`, `PERFORMER`.
- **Lyrics**: Synchronized line and word-level `.lrc` / `.LRC` files (track folder, `Lyrics/` subfolder, `/Music/Lyrics`), Cover Lyrics in Full Player, and custom saved lyrics with JSON backup.
- **Streaming Protocols**: `HTTP` / `HTTPS`, `HLS`, `SmoothStreaming`, `RTSP`, **Subsonic / Navidrome (`format=raw`)**, **Jellyfin**, and **Ampache**.
- **PCM Processing & Output**: Internal **64-bit float (`Double`) DSP**, **32-bit float**, **PCM 32-bit**, **PCM 24-bit** (`ENCODING_PCM_24BIT_PACKED`), **PCM 16-bit** (TPDF dithered when downsampled from DSP), plus Android 14–16 `MIXER_BEHAVIOR_BIT_PERFECT`.
- **Bluetooth A2DP Codecs Inspected**: **LDAC**, **LHDC**, **aptX HD**, **aptX Adaptive**, **aptX**, **LC3**, **Opus**, **AAC**, **SBC**.

---

## ⚙️ Technical Specifications

| Specification | Detail |
|---|---|
| **Application ID** | `dev.azagra.music` |
| **Version** | `v2.0.0` (`versionCode = 16`, Semantic Versioning `MAJOR.MINOR.PATCH`) |
| **License** | GNU General Public License v3.0 (`GPL-3.0`) |
| **Language & UI** | 100% Kotlin (`2.4.21`, 101 main source files), Jetpack Compose (`BOM 2026.09.00`), Material 3 (`1.5.0-beta02`), Edge-to-Edge |
| **Android API Levels** | `minSdk = 24` (Android 7.0) · `compileSdk = 37` · `targetSdk = 37` (Android 16 tested) |
| **Target Architecture (ABI)** | `arm64-v8a` only (~14 MB R8-minified & resource-shrunk release APK, `includeInApk = false` for reproducible metadata) |
| **Build Toolchain** | Android Gradle Plugin `9.5.0`, Gradle Wrapper `9.8.2`, JDK 21, KSP `2.3.13` |
| **Audio Engine** | Media3 ExoPlayer `1.11.1` + NextLib FFmpeg `1.11.1-0.16.0` + Custom 32/64-bit `AudioSink`/`AudioProcessor` |
| **Media Session & Car** | Media3 `MediaLibraryService` + exported `ArtworkContentProvider` (`dev.azagra.music.artwork`) |
| **Persistence & Cache** | AndroidX Room 3 (`3.0.3`, schema `v8`), SharedPreferences, Media3 `SimpleCache`, Coil 64 MB disk cache, JSON library/lyrics/playlist caches |
| **Localization** | 10 languages via per-app locale preferences (`en`, `es`, `pt-BR`, `fr`, `zh`, `de`, `ru`, `fa`, `ar`, `pl`) |
| **Testing** | 32 pure JVM unit tests across 9 test suites (`./gradlew testDebugUnitTest`) |
| **CI/CD** | GitHub Actions release workflow publishing signed APKs + SHA-256 checksums to **GitHub Releases** & **Telegram** |

---

## 📦 Libraries & SDKs Used

| Library / SDK | Version | Purpose in Music | License |
|---|---|---|---|
| **AndroidX Media3** (`exoplayer`, `hls`, `rtsp`, `smoothstreaming`, `midi`, `datasource`, `database`, `session`, `common`) | `1.11.1` | Core audio playback engine, streaming protocols, MIDI, offline cache, and Android Auto `MediaLibraryService` | Apache 2.0 |
| **NextLib Media3 Extensions** (`nextlib-media3ext`) | `1.11.1-0.16.0` | `FfmpegAudioRenderer` integrating software decoding for lossless and Hi-Res formats into ExoPlayer | GPL-3.0 |
| **FFmpeg** (`libavcodec`, `libavutil`, `libswresample`, `libswscale`) | Bundled via NextLib | Native `arm64-v8a` multimedia codecs (ALAC, FLAC, DSD, APE, WavPack, WMA, TrueHD, AC-3, DTS, etc.) | LGPL 2.1 / GPL |
| **OkHttp** | `4.12.0` | HTTP/HTTPS client for Subsonic/Navidrome, Jellyfin, Ampache, ListenBrainz, and Last.fm | Apache 2.0 |
| **Nothing Glyph SDK** (`glyph-matrix-sdk-2.0.aar`) | `2.0` | Optional hardware SDK for Nothing Phone Glyph Interface track progress and ambient pulse | Nothing SDK |
| **Jaudiotagger** | `3.0.1` | Audio tag and embedded artwork reading/parsing across FLAC, ID3, Vorbis, WAV, DSF, and MP4/M4A | LGPL 2.1 |
| **Coil Compose** (`coil-compose`) | `2.7.0` | Coroutine-backed image loading + custom `AudioThumbnailFetcher` (25% RAM / 64 MB disk cache) | Apache 2.0 |
| **AndroidX Room** (`room3-runtime`, `room3-compiler`) | `3.0.3` | Local SQLite database (`music_database`, v8) for playlists, playback stats, metadata overrides, and favorites | Apache 2.0 |
| **Gson** | `2.15.0` | JSON serialization for scanned song caches, remote library caches, lyrics backups, and playlist exports | Apache 2.0 |
| **Jetpack Compose & Material 3** | `BOM 2026.09.00` / `1.5.0-beta02` | Declarative UI, Material 3 Expressive components, animations, graphics paths, and icons | Apache 2.0 |
| **AndroidX Activity, Core, AppCompat, Media, Lifecycle & DocumentFile** | `activity-compose 1.13.0`, `core-ktx 1.19.1`, `appcompat 1.8.0`, `media 1.8.0`, `lifecycle 2.11.0`, `documentfile 1.1.0` | Edge-to-edge activities, system integration, SAF folder picking, per-app locales, legacy media helpers, and ViewModel/Lifecycle state | Apache 2.0 |
| **Desugar JDK Libs NIO** | `2.1.5` | Java `java.time` / `java.nio` API backporting down to Android API 24 | GPL-2.0 w/ CPE |
| **Quicksand Font** | — | Brand display typography designed by Andrew Paglinawan | OFL 1.1 |

---

## 📱 Screenshots

> Place your screenshots inside [`docs/screenshots/`](docs/screenshots/) (for example `home.png`, `player.png`, `signal_path.png`, `dsp_eq.png`, `android_auto.png`, `about.png`) and uncomment/update the gallery below:

<!--
<p align="center">
  <img src="docs/screenshots/home.png" width="180" alt="Home" />
  <img src="docs/screenshots/player.png" width="180" alt="Now Playing" />
  <img src="docs/screenshots/signal_path.png" width="180" alt="Signal Path Diagnostics" />
  <img src="docs/screenshots/dsp_eq.png" width="180" alt="64-bit Float DSP" />
  <img src="docs/screenshots/android_auto.png" width="180" alt="Android Auto" />
  <img src="docs/screenshots/about.png" width="180" alt="About" />
</p>
-->

---

## 🛠 Build Requirements & Local Build

- **JDK 21**: Required by AGP `9.5.0` and Kotlin `2.4.21`.
- **Android SDK 37**: `compileSdk = 37`, `minSdk = 24`, `targetSdk = 37` (with `build-tools 37.0.0`).
- **Gradle Wrapper**: `gradle-9.8.2` (included via `./gradlew`).
- **Target ABI**: Configured for `arm64-v8a` in [`app/build.gradle.kts`](app/build.gradle.kts).
- **Pre-Build Assets**: The Gradle `copyChangelogs` task automatically copies the latest `fastlane/metadata/android/en-US/changelog/<versionCode>.txt` into `app/src/main/assets/changelogs/` before every build.

Create `keystore.properties` in the project root (ignored by [`.gitignore`](.gitignore)) for local release signing:

```properties
storeFile=/path/to/release.jks
storePassword=your-password
keyAlias=your-alias
keyPassword=your-password
```

Ensure `ANDROID_HOME` (or `local.properties`) points to your Android SDK, then run:

```bash
./gradlew testDebugUnitTest assembleRelease
```

The signed APK is generated at `app/build/outputs/apk/release/Music-release.apk` (falls back to `debug` signing config locally if `keystore.properties` is absent).

---

## 🚀 CI/CD — Automated Release & Telegram Delivery

[`.github/workflows/release.yml`](.github/workflows/release.yml) compiles **only the signed `release` APK** from scratch (installing Android SDK 37, Gradle dependencies, NextLib FFmpeg, and the bundled Glyph SDK), renames it to `dist/Music-<version>-arm64-v8a-release.apk`, verifies its certificate with `apksigner`, generates a `.sha256` checksum file, publishes both artifacts to **GitHub Releases**, and uploads the signed `.apk` with HTML release metadata to **Telegram**.

### Required GitHub Repository Secrets

Configure these in **GitHub Repository → Settings → Secrets and variables → Actions**:

| Secret | Description |
|---|---|
| `KEYSTORE_BASE64` | Release `.jks` keystore encoded as single-line Base64 (`base64 -w 0 release.jks`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias (auto-detected from `PrivateKeyEntry` if omitted) |
| `KEY_PASSWORD` | Signing key password |
| `TELEGRAM_BOT_TOKEN` | Telegram Bot token (from `@BotFather`) used to send the `.apk` |
| `TELEGRAM_CHAT_ID` | Target Telegram chat, user, or channel ID |

### How to Trigger a Release

- **Automatic (recommended)**: Push a version tag matching `v*` (e.g., `git tag v2.0.0 && git push origin v2.0.0`).
- **Manual**: Open **Actions → Release Build & Publish → Run workflow** and optionally specify a `release_tag`.

---

## 📖 Documentation & Governance

- [Technical & Architecture Reference](TECHNICAL_REFERENCE.md)
- [Code of Conduct](CODE_OF_CONDUCT.md)
- [License (GPL-3.0)](LICENSE)
- [Security Policy](SECURITY.md)

---

## 🤝 Author & Credits

- **Fork Author & Maintainer**: **Joselazagra** ([`@azagramac`](https://github.com/azagramac)) · Repository: [music-app-android](https://github.com/azagramac/music-app-android)
- **Special Thanks & Credits**:
  - **[MrDemonc](https://github.com/MrDemonc)**: Original creator of **[Lune](https://github.com/MrDemonc/Lune)** (`v1.5.7`), the application and codebase this fork is built upon.
  - **[LineageOS / Twelve (LineageOS 24.0)](https://github.com/LineageOS/android_packages_apps_Twelve)**: Audio engine concepts, output signal-path classification, adaptive double-note icon geometry, and remote media provider integrations.
