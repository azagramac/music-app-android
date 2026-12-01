<div align="center">
  <img src="fastlane/metadata/android/en-US/images/featureGraphic.png" alt="Music banner" width="100%" />
  <br><br>

  <p align="center">
    <a href="https://github.com/azagramac/music-app-android/releases/latest">
      <img src="https://img.shields.io/github/v/release/azagramac/music-app-android?sort=semver&style=for-the-badge&logo=github&label=Release&color=A92D63" alt="Latest GitHub Release" />
    </a>
    <a href="https://github.com/azagramac/music-app-android/actions/workflows/release.yml">
      <img src="https://img.shields.io/github/actions/workflow/status/azagramac/music-app-android/release.yml?style=for-the-badge&logo=githubactions&logoColor=white&label=Release%20CI" alt="Release CI Status" />
    </a>
    <a href="https://github.com/azagramac/music-app-android/releases">
      <img src="https://img.shields.io/github/downloads/azagramac/music-app-android/total?style=for-the-badge&logo=android&logoColor=white&label=Downloads&color=2E7D32" alt="GitHub Downloads" />
    </a>
    <img src="https://img.shields.io/badge/Android-13%2B%20(API%2033--37)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 13+ (API 33-37)" />
    <img src="https://img.shields.io/badge/ABI-arm64--v8a-0091BD?style=for-the-badge&logo=arm&logoColor=white" alt="ABI arm64-v8a" />
    <img src="https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 100%" />
    <img src="https://img.shields.io/badge/Audio-32%2F64--bit%20Float%20%2B%20FFmpeg-F73487?style=for-the-badge" alt="32/64-bit Float + FFmpeg" />
    <a href="LICENSE">
      <img src="https://img.shields.io/github/license/azagramac/music-app-android?style=for-the-badge&color=D32F2F" alt="License GPL-3.0" />
    </a>
  </p>

  <p align="center">
    <b>Music</b> (<i>Música</i> in Spanish) is an open-source audiophile music player for Android built with Jetpack Compose, Material 3 Expressive, and Media3 ExoPlayer.<br>
    Maintained by <a href="https://github.com/azagramac"><b>@azagramac</b></a> upon the foundation of <b>Lune</b> and enhanced with audiophile architecture from <b>Twelve (LineageOS 24.0)</b>, internal 64-bit Float DSP, bundled FFmpeg Hi-Res decoding, Bluetooth A2DP codec telemetry, full Android Auto artwork &amp; badges, self-hosted lossless streaming, and Nothing Phone Glyph Interface support.
  </p>
</div>

<div align="center">
  <a href="https://ko-fi.com/Q5Q4MFTH6"><img src="https://ko-fi.com/img/githubbutton_sm.svg" alt="ko-fi"></a>
</div>

---

## Table of Contents

- [Download, Distribution & F-Droid Note](#-download-distribution--f-droid-note)
- [Privacy & Core Principles](#-privacy--core-principles)
- [Improvements Over Lune](#-improvements-over-lune-v157)
- [Detailed Feature Breakdown](#-detailed-feature-breakdown)
- [Nothing Phone Glyph Interface](#-nothing-phone-glyph-interface)
- [Screenshots](#-screenshots)
- [Technical Architecture & Specifications](#-technical-architecture--specifications)
- [Supported Audio Formats & Protocols](#-supported-audio-formats--protocols)
- [Libraries & SDKs](#-libraries--sdks)
- [Local Build & Testing](#-local-build--testing)
- [CI/CD — Automated Release & Telegram Delivery](#-cicd--automated-release--telegram-delivery)
- [Documentation & Governance](#-documentation--governance)
- [Acknowledgments & Credits](#-acknowledgments--credits)

---

## 📱 Screenshots

### Mobile
<p align="center">
  <img src="https://github.com/user-attachments/assets/34e955d0-43cd-465c-939e-590b1a622ab1" width="22%" alt="Mobile.01" />
  <img src="https://github.com/user-attachments/assets/e3ef5a87-3aec-4c1b-9ee9-91b904b07eb3" width="22%" alt="Mobile.02" />
  <img src="https://github.com/user-attachments/assets/97f62a79-d79f-4cc0-a82d-e52fbfe0887f" width="22%" alt="Mobile.03" />
  <img src="https://github.com/user-attachments/assets/1cd7a9b3-5575-412d-978d-2c87d00287f5" width="22%" alt="Settings.01" />
  <img src="https://github.com/user-attachments/assets/10e601cd-3ec9-4dbf-99bb-53539b8a6b90" width="22%" alt="Settings.02" />
  <img src="https://github.com/user-attachments/assets/5264758d-1f49-4a6e-b4e2-d763e009da1b" width="22%" alt="Settings.03" />
  <img src="https://github.com/user-attachments/assets/1e119b81-ac03-4f6c-9ce3-4fdefbd9094e" width="22%" alt="Settings.04" />
</p>

### Android Auto
<p align="center">
  <img src="https://github.com/user-attachments/assets/eb777e07-37c3-4889-a8f7-61c7447e97d0" width="45%" alt="Android Auto.01" />
  <img src="https://github.com/user-attachments/assets/f683ec0e-5cfb-4d06-8eb4-97f2c286b298" width="45%" alt="Android Auto.02" />
   <img src="https://github.com/user-attachments/assets/d07be823-6ee7-42a7-9810-b2736fbc4d36" width="45%" alt="Android Auto.03" />
</p>

---

## 📥 Download, Distribution & F-Droid Note

- **GitHub Releases (Signed `arm64-v8a` APK + SHA-256)**: Download the latest signed release directly from [**GitHub Releases**](https://github.com/azagramac/music-app-android/releases/latest).
- **Automatic App Updates via [Obtainium](https://github.com/ImranR98/Obtainium)**: Add `https://github.com/azagramac/music-app-android` in Obtainium to receive automatic updates directly from official signed GitHub Releases.

> [!NOTE]
> **Why Music is not published on F-Droid:**  
> The entire application codebase is open source under `GPL-3.0` with **zero trackers, zero analytics, and zero ads**. The **only** reason Music is not distributed on F-Droid is that it bundles Nothing's official hardware library (`glyph-matrix-sdk-2.0.aar`) to enable native rear LED **Glyph Interface** playback progress and ambient pulse on Nothing phones. Rather than stripping out this hardware feature to satisfy F-Droid's binary SDK policy, the full uncompromised APK is published directly on GitHub Releases.

---

## 🔒 Privacy & Core Principles

- **Zero Trackers & Zero Ads**: No analytics SDKs, no cloud telemetry, no crash reporters, and no advertisements.
- **100% Offline Local Playback & On-Device AI**: Local music playback and habit-based AI mixes (`MusicAiEngine`) run strictly on-device with zero accounts or cloud dependencies, including a one-tap habit reset in Privacy settings.
- **User-Controlled Network Access**: `INTERNET` is used strictly when you explicitly configure self-hosted media servers (Subsonic / Navidrome / Jellyfin / Ampache), remote audio streams, or scrobbling (ListenBrainz / Last.fm).
- **Semantic Versioning**: Releases follow `MAJOR.MINOR.PATCH` (`v*` Git tags) automatically reflected in the release badge above.

---

## 🚀 Improvements Over Lune

**Music** preserves the full **Lune `v1.5.7`** UI/UX foundation (Material 3 Expressive Equalizer cards, Volume Boost, App Icon switcher, Home/Inicio dashboard, Cover Lyrics, short-track filter, offline changelog sheet, Settings search, Folder browser, RenderEffect blur, and resizable widgets) while overhauling the audio engine, streaming/car ecosystem, security, reliability, and architecture:

### 🎧 Audio Engine, DSP & Hardware
| Area | Upstream (Lune `v1.5.7` | Music `v2.0.3` |
|---|---|---|
| **Playback Core** | Legacy `android.media.MediaPlayer` | Dual **[Media3 ExoPlayer](https://developer.android.com/jetpack/androidx/releases/media3#version_1110_3) `1.11.1`** with **true gapless**, `AudioOffload`, *Skip Silence*, `C.WAKE_MODE_NETWORK`, and `HLS` / `RTSP` / `SmoothStreaming` |
| **FFmpeg & Hi-Res Codecs** | Device `MediaPlayer` codecs only (`MP3`, `FLAC`, `WAV`, `AAC`, `OGG`, `Opus`, `M4A`) | Bundled `arm64-v8a` **FFmpeg (`nextlib-media3ext`)** + MIDI adding **ALAC, DSD (`.dsf`/`.dff`), AIFF, APE, WavPack, WMA, TrueHD, AC-3/E-AC-3, DTS, MIDI**, plus `.m4a` ALAC vs AAC container inspection |
| **Direct Output & 32-bit Float** | Basic flags over `MediaPlayer` | Custom **`DirectOutputAudioSink`** *(LineageOS Twelve concepts)* negotiating real **`MIXER_BEHAVIOR_BIT_PERFECT`** on USB DACs/wired headphones (Android 14–16), **32-bit Float PCM**, pinned output device, and pure stereo (`SPATIALIZATION_BEHAVIOR_NEVER`) |
| **64-bit Float DSP & EQ** | 5-band Android System EQ + volume-attenuation balance | **`HiResDspAudioProcessor`** (`64-bit` Double): **10-band ISO Parametric EQ**, **Auto-Preamp + `tanh` soft limiter**, **16-bit TPDF dither**, **9 AutoEQ presets**, **BS2B Crossfeed** (3 profiles), true zero-copy bypass, and 24/32-bit `BalanceAudioProcessor` |
| **Signal Path & Bluetooth** | Static file-level `HI-FI`/`HI-RES` chip only | Live **Signal Path** sheet (`Source → DSP → Hardware`) + real-time **`BluetoothAudioInspector`** (`LDAC`, `LHDC`, `aptX HD/Adaptive`, `LC3`, `Opus`, `AAC`, `SBC`) with amber lossy-link warnings |
| **Nothing Phone Glyph** | Not available | **`NothingGlyphController`** (`glyph-matrix-sdk-2.0.aar`) for C1 LED track progress, ambient pulse, and automatic suppression in Android Auto |

### ☁️ Self-Hosted Streaming, Android Auto & Library
| Area | Upstream (`Lune v1.5.7`) | `Music` (`dev.azagra.music`) |
|---|---|---|
| **Self-Hosted Servers & Cache** | Local device storage only | Native **Subsonic / Navidrome** (fast paginated `search3` + incremental `scanStatus` sync), **Jellyfin**, and **Ampache** clients with **raw lossless (`format=raw`)**, shared `OkHttp 5.5.1` pool, Media3 **`SimpleCache` (512 MB–5 GB)**, and next-track prefetch |
| **Scrobbling & Cloud Favorites** | Not available | Multi-target **`ScrobbleManager`**: **Subsonic/Navidrome** (`scrobble.view` + two-way `star`/`unstar`), **ListenBrainz**, **Last.fm**, and Android broadcast scrobblers |
| **Android Auto & Car Mode** | Basic `MediaLibraryService` tree | Exported **`ArtworkContentProvider`** (`384×384` JPEG cache across local/remote/CUE), **car-only Hi-Res badges**, ES/EN voice search normalization, and configurable **Auto-Resume (0–5 s)** |
| **CUE Sheets, Multi-Disc & Timer** | Single-file rips treated as one track; abrupt sleep timer | **`CueSheetParser`** (`ClippingConfiguration`), `ALBUM_ARTIST` / `DISCNUMBER` multi-disc indexing, plus **"End of current track"** and **10 s fade-out** sleep timer |

### 🔒 Security, Stability, Architecture & CI/CD
| Area | Upstream (`Lune v1.5.7`) | `Music` (`dev.azagra.music`) |
|---|---|---|
| **Credential Vault & Network Security** | Plain-text preferences; no network guard | Optional **AES-256-GCM + PBKDF2-HMAC-SHA256 `CredentialVault`** with transparent **Android Keystore** runtime unlock (zero 401 on cold start / Android Auto), **BiometricPrompt** gate for sensitive actions (servers, scrobbling, security, backups), and **`CleartextGuardInterceptor`** (blocks public HTTP, allows HTTPS + LAN/Tailscale) |
| **Stability & Error Handling** | Unsupervised service coroutines, manual WakeLocks, `!!` & silent catches | `MusicService` hardened with **`SupervisorJob` + `CoroutineExceptionHandler`**, centralized **`SafeExecution`** (`runSafeCatching` never swallows `CancellationException`), **0 `!!` operators**, **0 empty silent catches**, and `finally` native resource cleanup |
| **Performance & Modern Stack** | Compose beta / older OkHttp / `collectAsState()` / disabled Baseline Profiles | **Jetpack Compose `BOM 2026.11.01`**, stable **Material 3 `1.5.0`**, **OkHttp `5.5.1`**, **`minSdk = 33` (Android 13+)**, **`compileSdk = 37.1`**, 100% `collectAsStateWithLifecycle()`, and **ART Baseline Profiles** |
| **Modular Settings, Tests & CI/CD** | Monolithic `SettingsManager`, 5 unit tests (3 suites), multi-ABI APK | 5 domain settings stores (`dev.azagra.music.settings`), deterministic `arm64-v8a` R8 build (~14 MB), **47 JVM unit tests (12 suites)**, **Android Lint CI**, commit-based **GitHub Releases**, and automated **Telegram** delivery |

---

## ✨ Detailed Feature Breakdown

### 🎧 Audiophile Audio Engine (Media3 + FFmpeg + Twelve Routing)
- **32-bit Float Output & Direct Bit-Perfect Routing (`DirectOutputAudioSink`)**: Negotiates `AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT` on Android 14–16 for USB DACs and wired headphones while safely skipping exclusive mixer locks on Bluetooth A2DP, wireless Android Auto (`TYPE_REMOTE_SUBMIX` / `TYPE_IP`), and automotive/USB accessories (`TYPE_USB_ACCESSORY` / `TYPE_BUS`).
- **Pure Stereo Signal Attributes**: Enforces `C.SPATIALIZATION_BEHAVIOR_NEVER` whenever in-app spatial audio is off so Android 15/16 system spatializers never color stereo playback.
- **True Gapless & Automix/Crossfade**: Dual-ExoPlayer pipeline supporting sample-accurate gapless transitions as well as customizable crossfade/automix ramps.
- **Signal Path Diagnostics (`AudioDetailsBottomSheet`)**: Displays end-to-end stream telemetry (`Source` codec/rate/depth → `DSP & Transcoding` → `Output Hardware`, Bluetooth codec, and Bit-Perfect status).

### 🎛 64-bit Float Internal DSP, Expressive Equalizer & Volume Boost
- **Material 3 Expressive Equalizer (`EqualizerActivity` & `EqBottomSheet`)**: Card-based UI with RenderEffect blur support, custom user presets, and unified DSP + Android AudioFX controls.
- **10-Band ISO Parametric EQ (`HiResDspAudioProcessor`)**: Double-precision (`64-bit` float) biquad peaking/shelf filters (31 Hz – 16 kHz) over PCM Float / 32-bit / 24-bit / 16-bit streams.
- **Auto-Preamp, Soft Limiter & TPDF Dither**: Automatic negative preamp compensation for positive EQ boosts, smooth `tanh` soft clipping protection above `0.98` FS, and triangular probability density function dithering when outputting 16-bit PCM.
- **Built-in AutoEQ Presets & BS2B Crossfeed**: Includes *Flat*, *Harman Over-Ear*, *Harman IEM*, *Nothing Ear*, *Hi-Res Clarity*, *Warm Audiophile*, *Deep Bass*, *Vocal Focus*, and *Car / Android Auto*, plus 3 BS2B headphone crossfeed profiles (auto-bypassed on Android Auto).
- **Hardware Volume Boost (`LoudnessEffect` + `VolumeBoostDialog`)**: Hardware `LoudnessEnhancer` amplification with smooth gain ramps and dynamic hearing/speaker safety warnings, alongside 24/32-bit Stereo Balance, Bass Boost, Spatial Audio / Virtualizer, Reverb, Multi-band Dynamics Processor, and Speed/Pitch controls.

### 📡 Bluetooth Hi-Res & Android Auto
- **Live A2DP Codec Telemetry (`BluetoothAudioInspector`)**: Reads Android 15/16 `extendedCodecType` (with Android 10–14 fallback) to display live pills (`LDAC 96k/24b`, `LHDC`, `aptX HD`, `ANDROID AUTO`, `BIT-PERFECT`) and lossy-link warnings.
- **Full Android Auto Integration**:
  - Exported read-only `ArtworkContentProvider` (`content://dev.azagra.music.artwork/song/<id>`) delivering embedded tags, MediaStore art, folder covers, and remote server art across **Recents, Songs, Albums, Artists, Genres, Folders, Favorites, Playlists, Remote Servers, and Search**.
  - **Car-Exclusive Quality Badges**: Injects detailed quality tags (`HI-RES FLAC 24/96`, `HI-FI FLAC 16/44.1`, `HI-RES DSD64`) only on the car head unit, keeping phone UI and scrobbling metadata clean.
  - Bilingual Spanish/English voice search normalization and configurable **Auto-Resume** on Bluetooth / Car connection.

### ☁️ Self-Hosted Lossless Streaming, Offline Cache & Scrobbling
- **Remote Providers (`ProvidersActivity`)**: Connect to **Subsonic / Navidrome**, **Jellyfin**, and **Ampache** with raw uncompressed/lossless pass-through (`format=raw`) enabled by default.
- **Smart Offline Cache (`RemoteAudioCacheManager`)**: Configurable Media3 `SimpleCache` (Off, 512 MB, 1 GB, 2 GB, 5 GB) with automatic next-track prefetching.
- **Scrobbling (`ScrobbleManager`)**: Real-time Now Playing and completed-track scrobbles to **Subsonic/Navidrome** (plus two-way `star.view` favorite sync), **ListenBrainz**, **Last.fm**, and external Android scrobbler apps.

### 📚 Library, Home, On-Device AI, Lyrics & Customization
- **Home / Inicio (`ResumeScreen`) & Offline AI Mixes (`AiMixesScreen`)**: Animated `HeroSection`, personalized recommendations, Top Artists, Top Genres, Playlists, and Recently Added shelves paired with a 100% local `MusicAiEngine`.
- **CUE Sheets, Folder Browser & Track Filters**: Multi-track `.cue` splitting, `FolderBrowserActivity` for granular directory inclusion/exclusion, `HiddenSongsActivity`, and `FilterDurationDialog` to skip short audio clips.
- **Cover & Synchronized Lyrics**: Line- and word-synced `.lrc` parser (`LyricsParser`), **Cover Lyrics** directly overlaid on the Full Player artwork (`CoverLyricsView`), full-screen `LyricsActivity` with click-to-seek, built-in `.lrc` editor (`LyricsEditorSheet`), and JSON lyrics backup/restore.
- **Expressive Customization & 10 Languages**: **App Icon Switcher** (*Default*, *Dynamic Material You*, *Monochrome White*, *Monochrome Black*), **Offline Update Changelog Sheet** (`UpdateChangelogSheet`), instant **Settings Search**, external `QuickPlayerActivity`, Material You / AMOLED Pitch Black / custom palettes, cover gradient backgrounds, custom fonts, 3 resizable Home Screen widgets (`music_widget_layout`, `2x2`, `2x3`), and **10 localized languages** (`en`, `es`, `pt-BR`, `fr`, `zh`, `de`, `ru`, `fa`, `ar`, `pl`).

---

## 💡 Nothing Phone Glyph Interface

Music integrates Nothing's official `glyph-matrix-sdk-2.0.aar` via [`NothingGlyphController`](app/src/main/java/dev/azagra/music/hardware/NothingGlyphController.kt) (disabled by default in **Audio Settings**):

- **Supported Hardware**: Tailored for **Nothing Phone (2) (`22111`)** and compatible Nothing models (`20111`, `23111`, `23113`, `24111`) on Android 13–16 (`NothingOS 4.1` / Android 16 verified). Safely acts as a zero-overhead no-op on all other Android devices.
- **Lighting Modes**:
  - **Track Progress**: Illuminates real-time song progress along the rear C1 LED strip.
  - **Subtle Ambient Pulse**: Gently pulses during active playback and powers off cleanly on pause/stop.
- **Smart Android Auto Suppression**: Automatically turns off and closes the Glyph session (`gm.turnOff()` + `gm.closeSession()`) whenever connected to Android Auto so rear phone LEDs never distract while driving, resuming automatically when switching back to headphones or speaker playback.

---

## ⚙️ Technical Architecture & Specifications

For the complete package tree, Mermaid signal-pipeline diagram, Room database schema, manifest components, and class-by-class breakdown of all 112 Kotlin source files, see [**TECHNICAL_REFERENCE.md**](TECHNICAL_REFERENCE.md).

| Specification | Detail |
|---|---|
| **Application ID** | `dev.azagra.music` |
| **Release Versioning** | Semantic Versioning (`MAJOR.MINOR.PATCH`) — tracked dynamically via [GitHub Releases](https://github.com/azagramac/music-app-android/releases/latest) & [`app/build.gradle.kts`](app/build.gradle.kts) |
| **License** | GNU General Public License v3.0 (`GPL-3.0`) |
| **Language & UI** | 100% Kotlin (`2.4.21`, 112 main source files), Jetpack Compose (`BOM 2026.11.01`), Material 3 Expressive (`1.5.0`), Edge-to-Edge |
| **Android SDK Levels** | `minSdk = 33` (Android 13+) · `compileSdk = 37.1` · `targetSdk = 37` (Android 16 verified) |
| **Target ABI & Size** | `arm64-v8a` only (~14 MB R8-minified & resource-shrunk APK with bundled FFmpeg, `includeInApk = false`, ART Baseline Profiles enabled) |
| **Build Toolchain** | Android Gradle Plugin `9.5.0`, Gradle Wrapper `9.8.2`, JDK 21, KSP `2.3.13` |
| **Audio Pipeline** | Media3 ExoPlayer `1.11.1` + NextLib FFmpeg `1.11.1-0.16.0` + `HiResDspAudioProcessor` (64-bit) + `DirectOutputAudioSink` |
| **Security & Vault** | Optional AES-256-GCM + PBKDF2-HMAC-SHA256 `CredentialVault` with transparent Android Keystore runtime unlock, BiometricPrompt verification for sensitive actions, and `CleartextGuardInterceptor` |
| **Car & Media Session** | Media3 `MediaLibraryService` + exported `ArtworkContentProvider` (`dev.azagra.music.artwork`) |
| **Storage & Settings** | Room 3 (`3.0.3`, schema `v8`), 5 domain settings stores (`dev.azagra.music.settings`), Media3 `SimpleCache`, Coil 64 MB disk cache, JSON backups |
| **Localization** | 10 languages with per-app locale switching (`en`, `es`, `pt-BR`, `fr`, `zh`, `de`, `ru`, `fa`, `ar`, `pl`) |
| **Automated Tests & Lint** | 47 pure JVM unit tests across 12 test suites (`./gradlew testDebugUnitTest`) + Android Lint CI (`:app:lintRelease`) |

---

## 🎵 Supported Audio Formats & Protocols

### Lossless & Hi-Res Audio
| Format | Extensions / Container | Decoder Path | Notes |
|---|---|---|---|
| **FLAC** | `.flac` | MediaCodec / FFmpeg (`nextlib-media3ext`) | Up to 24/32-bit, 192 kHz+; Hi-Res / Hi-Fi classification |
| **ALAC** | `.alac`, `.m4a` | FFmpeg (`nextlib-media3ext`) / MediaCodec | Header inspection separates ALAC from AAC in `.m4a` |
| **WAV** | `.wav` | Raw PCM / Media3 / FFmpeg | Uncompressed PCM 16/24/32-bit & float + RIFF INFO / ID3v2 tags |
| **AIFF** | `.aif`, `.aiff` | FFmpeg / MediaExtractor | Uncompressed Apple PCM lossless audio |
| **DSD** | `.dsf`, `.dff` | Media3 / FFmpeg | Classified as Hi-Res (`DSD64` / `DSD128` / `DSD256`) |
| **Monkey's Audio** | `.ape` | FFmpeg (`nextlib-media3ext`) | Lossless compression |
| **WavPack** | `.wv` | FFmpeg (`nextlib-media3ext`) | Lossless / hybrid compression |
| **Dolby TrueHD** | `audio/truehd` | FFmpeg (`nextlib-media3ext`) | Lossless high-bitrate stream decoding |

### Lossy, Surround & Synthesizer Audio
| Format | Extensions / Codec | Decoder Path | Notes |
|---|---|---|---|
| **MP3** | `.mp3` | MediaCodec / FFmpeg | CBR & VBR |
| **AAC** | `.aac`, `.m4a` | MediaCodec / FFmpeg | LC-AAC / HE-AAC |
| **Opus** | `.opus` | MediaCodec / FFmpeg | High-efficiency low-latency audio |
| **Ogg Vorbis** | `.ogg` | MediaCodec / FFmpeg | Hardware & software decoding |
| **WMA** | `.wma` | FFmpeg (`nextlib-media3ext`) | Windows Media Audio |
| **AC-3 / E-AC-3 / DTS** | `ac3`, `eac3`, `dts` | FFmpeg (`nextlib-media3ext`) | Multi-channel / stereo stream decoding |
| **MIDI** | `.mid`, `.midi` | `media3-exoplayer-midi` | Built-in MIDI synthesizer |

### Cue Sheets, Lyrics, Output Precision & Codecs
- **Cue Sheets (`.cue`)**: Single-file CD image splitting (`FLAC`/`WAV`/`APE`/`WV` + `.cue`), `INDEX 01 MM:SS:FF`, `REM DISCNUMBER`, `REM GENRE`, `PERFORMER`, and charset auto-detection.
- **Lyrics**: Line- and word-synced `.lrc` / `.LRC` files (track folder, `Lyrics/` subfolder, `/Music/Lyrics`), Cover Lyrics overlay, and JSON backups.
- **Streaming Protocols**: `HTTP` / `HTTPS`, `HLS` (`.m3u8`), `SmoothStreaming`, `RTSP`, **Subsonic / Navidrome (`format=raw`)**, **Jellyfin**, and **Ampache**.
- **PCM Processing & Output**: Internal **64-bit float (`Double`) DSP**, **32-bit float**, **PCM 32-bit**, **PCM 24-bit** (`ENCODING_PCM_24BIT_PACKED`), **PCM 16-bit** (TPDF dithered), and Android 14–16 `MIXER_BEHAVIOR_BIT_PERFECT`.
- **Bluetooth A2DP Codecs Inspected**: **LDAC**, **LHDC**, **aptX HD**, **aptX Adaptive**, **aptX**, **LC3**, **Opus**, **AAC**, **SBC**.

---

## 📦 Libraries & SDKs

| Library / SDK | Version | Role in Music | License |
|---|---|---|---|
| **AndroidX Media3** (`exoplayer`, `hls`, `rtsp`, `smoothstreaming`, `midi`, `datasource`, `database`, `session`, `common`) | `1.11.1` | Core playback engine, streaming protocols, MIDI, `SimpleCache`, and Android Auto `MediaLibraryService` | Apache 2.0 |
| **NextLib Media3 Extensions** (`nextlib-media3ext`) | `1.11.1-0.16.0` | `FfmpegAudioRenderer` software decoding for lossless, surround, and Hi-Res formats | GPL-3.0 |
| **FFmpeg** (`libavcodec`, `libavutil`, `libswresample`, `libswscale`) | Bundled via NextLib | Native `arm64-v8a` audio decoders | LGPL 2.1 / GPL |
| **OkHttp** | `5.5.1` | Shared HTTP/HTTPS client (`SharedHttpClient`) for Subsonic/Navidrome, Jellyfin, Ampache, ListenBrainz, and Last.fm | Apache 2.0 |
| **Nothing Glyph SDK** (`glyph-matrix-sdk-2.0.aar`) | `2.0` | Hardware SDK for Nothing Phone rear LED Glyph progress and ambient pulse | Proprietary (Nothing) |
| **Jaudiotagger** | `3.0.1` | Tag and embedded cover reading/writing across FLAC, ID3, Vorbis, WAV, DSF, and MP4/M4A | LGPL 2.1 |
| **Coil Compose** (`coil-compose`) | `2.7.0` | Async image loading + custom `AudioThumbnailFetcher` (25% RAM / 64 MB disk cache) | Apache 2.0 |
| **AndroidX Room** (`room3-runtime`, `room3-compiler`) | `3.0.3` | Local SQLite database (`music_database`, v8) for playlists, stats, overrides, and favorites | Apache 2.0 |
| **Gson** | `2.15.0` | JSON serialization for library index caches, remote catalogs, lyrics, and playlist backups | Apache 2.0 |
| **Jetpack Compose & Material 3** | `BOM 2026.11.01` / `1.5.0` | Declarative UI, Material 3 Expressive components, motion, and adaptive icons | Apache 2.0 |
| **AndroidX Activity, Core, AppCompat, Media, Lifecycle & DocumentFile** | `activity-compose 1.13.0`, `core-ktx 1.19.1`, `appcompat 1.8.0`, `media 1.8.0`, `lifecycle 2.11.0`, `documentfile 1.1.0` | Edge-to-edge UI, SAF folder access, per-app locales, media button receivers, and lifecycle state | Apache 2.0 |
| **Desugar JDK Libs NIO** | `2.1.5` | Java `java.time` / `java.nio` core library desugaring support (`minSdk 33+`) | GPL-2.0 w/ CPE |
| **Quicksand Font** | — | Display typography designed by Andrew Paglinawan | OFL 1.1 |

---

## 🛠 Local Build & Testing

- **Requirements**: **JDK 21**, **Android SDK 37.1** (`platforms;android-37.1`, `build-tools 37.0.0`), and included **Gradle Wrapper `9.8.2`**.
- **Pre-Build Changelog Task**: `copyChangelogs` in [`app/build.gradle.kts`](app/build.gradle.kts) automatically copies the latest `fastlane/metadata/android/en-US/changelog/<versionCode>.txt` into `app/src/main/assets/changelogs/` before compilation.

For local release signing, create `keystore.properties` in the repository root (ignored by [`.gitignore`](.gitignore)):

```properties
storeFile=/path/to/release.jks
storePassword=your-password
keyAlias=your-alias
keyPassword=your-password
```

Run the unit test suite and assemble the release APK:

```bash
./gradlew testDebugUnitTest assembleRelease
```

The APK is generated at `app/build/outputs/apk/release/Music-release.apk` (falls back to `debug` signing locally if `keystore.properties` is not present).

---

## 🚀 CI/CD — Automated Release & Telegram Delivery

[`.github/workflows/release.yml`](.github/workflows/release.yml) runs **Android Lint (`:app:lintRelease`)** with HTML/XML report artifacts, builds the signed `arm64-v8a` release APK, verifies its signature via `apksigner`, generates a `.sha256` checksum, builds commit-based release notes, publishes to **GitHub Releases** (`Pre-release` on `develop`, `Latest` on `master`), and delivers the signed `.apk` to **Telegram**.

### Required GitHub Secrets

| Secret | Description |
|---|---|
| `KEYSTORE_BASE64` | Release `.jks` encoded as single-line Base64 (`base64 -w 0 release.jks`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias (auto-detected from `PrivateKeyEntry` if omitted) |
| `KEY_PASSWORD` | Signing key password |
| `TELEGRAM_BOT_TOKEN` | Telegram Bot token (`@BotFather`) for APK delivery |
| `TELEGRAM_CHAT_ID` | Destination Telegram user, group, or channel ID |

Push any `v*` tag (e.g., `git tag v2.1.0 && git push origin v2.1.0`) or trigger **Actions → Release Build & Publish → Run workflow** manually.

---

## 📖 Documentation & Governance

- [Technical & Architecture Reference](TECHNICAL_REFERENCE.md)
- [Code of Conduct](CODE_OF_CONDUCT.md)
- [License (GPL-3.0)](LICENSE)
- [Security Policy](SECURITY.md)

---

## 🙏 Acknowledgments & Credits

- **Fork Author & Maintainer: [azagramac](https://github.com/azagramac)**
- **Original Base Project — [Lune](https://github.com/MrDemonc/Lune) by [MrDemonc](https://github.com/MrDemonc)**: Sincere thanks and credit to **MrDemonc**, creator of **Lune** (`v1.5.7`), whose application, Material 3 Expressive design system, Equalizer/Volume Boost UI, Cover Lyrics, Home dashboard, offline AI mixes, blur backdrop, and widget architecture were taken as the foundation for this project.
- **Audiophile & Provider Architecture — [Twelve (LineageOS 24.0)](https://github.com/LineageOS/android_packages_apps_Twelve) by [The LineageOS Project](https://github.com/LineageOS)**: Special credit to the LineageOS team for **Twelve**, from which key architectural improvements were adapted and expanded — including `OutputConfiguration` signal-path diagnostics, exclusive Direct Output / Bit-Perfect USB routing, double-note adaptive icon geometry, and self-hosted media provider concepts.
