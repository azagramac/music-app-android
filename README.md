<div align="center">
  <img src="docs/logo.svg" width="140" alt="Music Logo" />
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
    Maintained by <a href="https://github.com/azagramac"><b>Joselazagra (@azagramac)</b></a> as a fork of <b>Lune</b> enhanced with features from <b>Twelve (LineageOS 24.0)</b>, high-precision 32/64-bit audio processing, bundled FFmpeg decoders, Hi-Res Bluetooth telemetry, Android Auto integration, and optional Nothing Phone Glyph Interface support.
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

- **Built upon [Lune](https://github.com/MrDemonc/Lune) by MrDemonc**: Special thanks to the original creator of Lune, whose codebase, Material 3 Expressive visual language, blur engine, and widget architecture form the foundation of this project.
- **Ported from [Twelve (LineageOS 24.0)](https://github.com/LineageOS/android_packages_apps_Twelve)**: Incorporates audiophile architecture concepts from Twelve — including `OutputConfiguration` signal-path diagnostics, exclusive Direct Output / Bit-Perfect USB routing (`AudioManager.MIXER_BEHAVIOR_BIT_PERFECT`), Subsonic/Navidrome/Jellyfin/Ampache remote provider support, and playback refinements.
- **Original Audio & Hardware Additions**: Adds a 64-bit floating-point internal DSP pipeline, bundled `arm64-v8a` FFmpeg software decoding (`nextlib-media3ext`), live Bluetooth A2DP Hi-Res codec telemetry, Android Auto browse artwork provider + Hi-Res metadata badges, `.cue` sheet splitting, scrobbling, Smart Sleep Timer, and Nothing Phone Glyph integration.
- **Versioning Policy**: Uses Semantic Versioning (`MAJOR.MINOR.PATCH`, currently `2.0.0` / `versionCode 16`) — `MAJOR` for major architectural releases, `MINOR` for new features, and `PATCH` for bugfixes/hotfixes.

---

## 🔒 Privacy & Architecture

- **Zero Trackers & Zero Ads**: No analytics SDKs, no telemetry, no crash reporters, and no advertisements.
- **100% Offline Local Playback**: Playing local music works completely offline with zero accounts or cloud dependencies.
- **User-Controlled Network Access**: `INTERNET` is used strictly when you explicitly configure self-hosted media servers (Subsonic / Navidrome / Jellyfin / Ampache) or scrobbling (ListenBrainz / Last.fm).
- **Open Source (GPL-3.0)**: Full Kotlin & Jetpack Compose source code open for inspection.

---

## ✨ Key Features & Audio Processing Improvements

### 🎧 Audiophile Audio Engine (Media3 + FFmpeg)
- **32-bit Float Output & Direct Bit-Perfect Routing**: Enabled by default via `DirectOutputAudioSink` using `AudioManager.MIXER_BEHAVIOR_BIT_PERFECT` on Android 14–16 for USB DACs and wired headphones, while automatically skipping exclusive mixer locks on Bluetooth A2DP, Android Auto wireless (`TYPE_REMOTE_SUBMIX` / `TYPE_IP`), and automotive/USB accessory routes (`TYPE_USB_ACCESSORY` / `TYPE_BUS`).
- **Pure Stereo Signal Attributes**: Sets `C.SPATIALIZATION_BEHAVIOR_NEVER` when in-app spatial audio is disabled, preventing Android 15/16 system spatializers from altering stereo playback in Android Auto or Hi-Res headphones.
- **Real Gapless Playback**: Reuses the active `ExoPlayer` instance across transitions and pre-queues upcoming tracks with zero gap between songs.
- **Bundled FFmpeg Decoders (`nextlib-media3ext`)**: Native FFmpeg fallback (`EXTENSION_RENDERER_MODE_ON`) compiled for `arm64-v8a` extending playback to **FLAC, ALAC, WAV, AIFF, DSD (`.dsf`/`.dff`), APE, WavPack (`.wv`), TrueHD, AC-3, E-AC-3, DTS, Opus, Vorbis, AAC, MP3, WMA, and MIDI**.
- **Hardware Offload & Skip Silence**: Configurable audio offload (automatically avoided when Direct Output is active) and optional silence skipping.
- **Signal Path Diagnostics**: Live Signal Path sheet (`Source` → `Transcoding / DSP` → `Hardware Output Device`) showing sample rate, bit depth, bitrate, channels, DSP bypass/active status, Bluetooth codec, and Android Auto state.

### 🎛 64-bit Float Internal DSP & Audio Effects
- **Precision 10-Band ISO Parametric EQ (`HiResDspAudioProcessor`)**: Double-precision (`64-bit` float) biquad peaking and shelf filters (31 Hz – 16 kHz) running over PCM Float / 32-bit / 24-bit / 16-bit streams.
- **Auto-Preamp & Soft Anti-Clipping Limiter**: Automatically attenuates headroom for positive EQ boosts and applies a smooth `tanh` soft limiter above `0.98` full scale to avoid digital or intersample clipping.
- **TPDF 16-bit Dithering**: Triangular probability density function dithering applied whenever DSP processing outputs to 16-bit PCM.
- **Built-in AutoEQ & Headphone Presets**: *Flat*, *Harman Over-Ear*, *Harman IEM*, *Nothing Ear*, *Hi-Res Clarity*, *Warm Audiophile*, *Deep Bass*, *Vocal Focus*, and *Car / Android Auto*.
- **BS2B Headphone Crossfeed**: *Gentle (Hi-Fi)*, *Standard (Meier)*, and *Warm (Chu Moy)* crossfeed filters, automatically bypassed while connected to Android Auto.
- **True Bit-Perfect Bypass**: When Float EQ is off/flat and Crossfeed is off, `HiResDspAudioProcessor` returns `AudioFormat.NOT_SET` so ExoPlayer bypasses the DSP stage completely.
- **24/32-bit Stereo Balance (`BalanceAudioProcessor`) & System AudioFX**: Zero-bypass centered stereo balance alongside optional Android System EQ, Bass Boost, Virtualizer, Loudness Enhancer (0–30 dB), Reverb, Multi-band Dynamics Processor, Speed/Pitch control, and external AudioFX session broadcasts.

### 📡 Bluetooth Hi-Res & Android Auto
- **Live Bluetooth A2DP Codec Inspector (`BluetoothAudioInspector`)**: Reads Android 15/16 `extendedCodecType` (with clean legacy fallback on Android 10–14) to inspect **LDAC, LHDC, aptX, aptX HD, aptX Adaptive, LC3, Opus, AAC, and SBC**, sample rate, and bit depth without requiring invasive prompts.
- **Now Playing Live Badges**: Displays real-time pills (`LDAC 96k/24b`, `LHDC`, `ANDROID AUTO`, `BIT-PERFECT`) plus an amber warning (`SBC ↓` / `AAC ↓`) when a Hi-Res/Hi-Fi track is transmitted over a lossy Bluetooth codec.
- **Stabilized Smart Output Profile Routing & Auto-Resume**: Avoids redundant `AudioTrack`/`TrackSelector` resets when output state hasn't changed, recovers cleanly when exiting Car Mode or connecting Bluetooth headsets, supports pinning a **Preferred Output Device**, and includes configurable **Auto-Resume** (0–5 s delay) for Bluetooth and Android Auto.
- **Full Android Auto Browse Art & Quality Metadata**:
  - Exported read-only `ArtworkContentProvider` (`content://dev.azagra.music.artwork/song/<id>`) extracting embedded tags, MediaStore thumbnails, folder covers, and remote art into a bounded `384×384` JPEG disk cache for **Recents, Songs, Albums, Artists, Genres, Folders, Favorites, Playlists, Remote Servers, and Search**.
  - **Android Auto-only Metadata Badges**: Displays detailed quality in Now Playing (`Animals • HI-RES FLAC 24/96`, `HI-FI FLAC 16/44.1`, `HI-RES DSD64`) and compact tags in browse lists (`Pink Floyd • HI-RES FLAC`) solely while connected to Android Auto, leaving in-app/phone metadata and scrobbling untouched.
  - Spanish & English voice search normalization (`"pon "`, `"reproduce "`, `"play "`, etc.).

### ☁️ Remote Servers, Offline Cache & Scrobbling
- **Self-Hosted Providers**: Connect to **Subsonic / Navidrome**, **Jellyfin**, and **Ampache** with **Raw Lossless Streaming (`format=raw`)** enabled by default.
- **Smart Offline Cache**: Media3 `SimpleCache` (`DynamicLruCacheEvictor`) with configurable limits (Off, 512 MB, 1 GB, 2 GB, 5 GB) and gapless next-track prefetching.
- **Scrobbling & Sync**: Supports **Subsonic / Navidrome** (`scrobble.view` & two-way `star.view` favorites), **ListenBrainz**, **Last.fm**, and Android scrobbler broadcasts (Pano Scrobbler / Simple Last.fm Scrobbler).

### 📚 Library, Sleep Timer & UI
- **`.cue` Sheet Splitting & Multi-Disc Indexing**: Splits single-file CD rips (`.flac`, `.wav`, `.ape`, `.wv` + `.cue`) using ExoPlayer `ClippingConfiguration`, alongside `ALBUM_ARTIST` and `DISCNUMBER` metadata.
- **Smart Sleep Timer**: Preset and slider timers, **"End of current track"** mode, and **10-second smooth fade-out**.
- **Material 3 Expressive UI**: Animated double-note emblem & fallback art, dynamic Material You / AMOLED Pitch Black / custom color palettes, RenderEffect blur backdrop, Fullscreen mode, custom fonts, synchronized `.lrc` lyrics, visualizer, Automix/Crossfade, and home screen widget (English & Spanish).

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
- **Lyrics**: Synchronized `.lrc` / `.LRC` files (track folder, `Lyrics/` subfolder, `/Music/Lyrics`) and custom saved lyrics.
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
| **Language & UI** | 100% Kotlin (`2.4.21`), Jetpack Compose (`BOM 2026.09.00`), Material 3 (`1.5.0-beta02`), Edge-to-Edge |
| **Android API Levels** | `minSdk = 24` (Android 7.0) · `compileSdk = 37` · `targetSdk = 37` (Android 16 tested) |
| **Target Architecture (ABI)** | `arm64-v8a` only (~14 MB R8-minified & resource-shrunk release APK) |
| **Build Toolchain** | Android Gradle Plugin `9.5.0`, Gradle Wrapper `9.8.2`, JDK 21, KSP `2.3.13` |
| **Audio Engine** | Media3 ExoPlayer `1.11.1` + NextLib FFmpeg `1.11.1-0.16.0` + Custom 32/64-bit `AudioSink`/`AudioProcessor` |
| **Media Session & Car** | Media3 `MediaLibraryService` + exported `ArtworkContentProvider` (`dev.azagra.music.artwork`) |
| **Persistence & Cache** | AndroidX Room 3 (`3.0.3`), SharedPreferences, Media3 `SimpleCache`, JSON library index cache |
| **Testing** | 32 pure JVM unit tests across 9 test suites (`./gradlew testDebugUnitTest`) |
| **CI/CD** | GitHub Actions release-only workflow publishing signed APKs to **GitHub Releases** & **Telegram** |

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
| **Coil Compose** (`coil-compose`) | `2.7.0` | Coroutine-backed image loading + custom `AudioThumbnailFetcher` for embedded cover extraction | Apache 2.0 |
| **AndroidX Room** (`room3-runtime`, `room3-compiler`) | `3.0.3` | Local SQLite database for playlists, playback stats, metadata overrides, and listening history | Apache 2.0 |
| **Gson** | `2.15.0` | JSON serialization for scanned song caches, remote library caches, and playlist backups | Apache 2.0 |
| **Jetpack Compose & Material 3** | `BOM 2026.09.00` / `1.5.0-beta02` | Declarative UI, Material 3 Expressive components, animations, graphics paths, and icons | Apache 2.0 |
| **AndroidX Core, AppCompat, Media, Lifecycle & DocumentFile** | `core-ktx 1.19.1`, `appcompat 1.8.0`, `media 1.8.0`, `lifecycle 2.11.0`, `documentfile 1.1.0` | System integration, SAF folder picking, notification/legacy media helpers, and ViewModel/Lifecycle state | Apache 2.0 |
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

The signed APK is generated at `app/build/outputs/apk/release/Music-release.apk`.

---

## 🚀 CI/CD — Automated Release & Telegram Delivery

[`.github/workflows/release.yml`](.github/workflows/release.yml) compiles **only the signed `release` APK** from scratch (installing Android SDK 37, Gradle dependencies, NextLib FFmpeg, and the bundled Glyph SDK), verifies its signature with `apksigner`, publishes it to **GitHub Releases**, and sends the exact same `.apk` to **Telegram**.

### Required GitHub Repository Secrets

Configure these in **GitHub Repository → Settings → Secrets and variables → Actions**:

| Secret | Description |
|---|---|
| `KEYSTORE_BASE64` | Release `.jks` keystore encoded as single-line Base64 (`base64 -w 0 release.jks`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias |
| `KEY_PASSWORD` | Signing key password |
| `TELEGRAM_BOT_TOKEN` | Telegram Bot token (from `@BotFather`) used to send the `.apk` |
| `TELEGRAM_CHAT_ID` | Target Telegram chat, user, or channel ID |

### How to Trigger a Release

- **Automatic (recommended)**: Push a version tag matching `v*` (e.g., `git tag v2.0.0 && git push origin v2.0.0`).
- **Manual**: Open **Actions → Release Build & Publish → Run workflow** and optionally specify a `release_tag`.

---

## 📖 Documentation & Governance

- [Code of Conduct](CODE_OF_CONDUCT.md)
- [License (GPL-3.0)](LICENSE)
- [Security Policy](SECURITY.md)
- [Technical Reference](TECHNICAL_REFERENCE.md)

---

## 🤝 Author & Credits

- **Fork Author & Maintainer**: **Joselazagra** ([`@azagramac`](https://github.com/azagramac)) · Repository: [music-app-android](https://github.com/azagramac/music-app-android)
- **Special Thanks & Credits**:
  - **[MrDemonc](https://github.com/MrDemonc)**: Original creator of **[Lune](https://github.com/MrDemonc/Lune)**, the application and codebase this fork is built upon.
  - **[LineageOS / Twelve (LineageOS 24.0)](https://github.com/LineageOS/android_packages_apps_Twelve)**: Audio engine concepts, output signal-path classification, and remote media provider integrations.
