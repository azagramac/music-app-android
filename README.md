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
    <a href="https://ko-fi.com/Q5Q4MFTH6">
      <img src="https://img.shields.io/badge/Buy%20me%20a%20coffee-72a4f2?style=for-the-badge&logo=kofi&logoColor=white" alt="☕️ Buy me a coffee on Ko-fi">
    </a>
  </p>

  <p align="center">
    <b>Music</b> (<i>Música</i> in Spanish) is an open-source, offline-first audiophile music player for Android (<code>GPL-3.0</code>) built with <b>Jetpack Compose</b>, <b>Material 3 Expressive</b>, <b>Media3 ExoPlayer 1.11.1</b>, bundled <b>FFmpeg</b>, and a <b>64-bit Float DSP</b> pipeline.<br>
    Maintained by <a href="https://github.com/azagramac"><b>@azagramac</b></a> on the UI foundation of <b>Lune (v1.5.7)</b> and audiophile routing concepts from <b>Twelve (LineageOS 24.0)</b>.
  </p>
</div>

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

## 🎯 Problem It Solves & What Sets It Apart

On Android, listening to your own music usually forces an awkward compromise:

- **Modern UI players cut corners on audio** — most Material You apps wrap Android's basic `MediaPlayer`, resampling Hi-Res tracks through the system mixer without true gapless playback, FFmpeg codecs, or USB DAC bit-perfect output.
- **Audiophile players feel dated or fragmented** — capable audio engines often trade away fluid Material 3 design, synchronized cover lyrics, resizable blurred widgets, or proper Android Auto artwork.
- **Local libraries and home servers live in separate apps** — if you keep local FLACs on your phone and stream from Navidrome, Subsonic, Jellyfin, or Ampache at home, you end up juggling two players—often with telemetry or unencrypted credentials.

**Music** combines a Material 3 Expressive interface with a Media3 + FFmpeg + 64-bit Float DSP playback engine, native local and self-hosted lossless streaming, full Android Auto support, and offline-first privacy—all in one open-source APK.

### Improvements Over Lune

| Area | Lune `v1.5.7` | Music `v2.2.2` |
|---|---|---|
| **Playback & Codecs** | `MediaPlayer` + device codecs only | Dual **Media3 ExoPlayer `1.11.1`** (true gapless) + bundled **FFmpeg & MIDI** (ALAC, DSD, AIFF, APE, WavPack, TrueHD, DTS) |
| **Audio Output & DSP** | 5-band system EQ | **Bit-Perfect USB DAC** & **32-bit Float** output + **64-bit Float DSP** (10-band ISO EQ, 9 AutoEQ presets, 5-band EQ/Extra Bass DSP fallback, `tanh` limiter, BS2B Crossfeed, TPDF dither) |
| **Signal & Hardware** | Static `HI-FI`/`HI-RES` tag | Live **Signal Path** inspector, real-time **Bluetooth A2DP codec** telemetry (`LDAC`, `LHDC`, `aptX HD`), and **Nothing Phone Glyph** |
| **Streaming & Car** | Local files only; basic Auto tree | **Subsonic / Navidrome**, **Jellyfin** & **Ampache** (`format=raw` + offline cache), **Scrobbling**, full **Android Auto** covers/badges/voice, and `.cue` sheets |
| **Security & Quality** | Plain-text prefs; minimal tests | Optional **AES-256-GCM + Android Keystore** vault with biometric gate, uniform **CleartextGuard** (ExoPlayer/Coil/OkHttp), **117 JVM unit tests (23 suites)**, Baseline Profile (`profileinstaller`), and **0 Android Lint errors / 0 Compose hints** |

---

## ✨ Features

### 🎧 Audiophile Playback & 64-Bit DSP
- **True Gapless, Crossfade & Automix:** Dual Media3 ExoPlayer engine delivering sample-accurate gapless album transitions alongside smooth customizable crossfade and automix ramps.
- **Hi-Res & Lossless Ready (Bundled FFmpeg):** Plays `FLAC`, `ALAC`, `WAV`, `AIFF`, `DSD` (`.dsf`/`.dff`), `APE`, `WavPack`, `WMA`, `TrueHD`, `AC-3`/`E-AC-3`, `DTS`, `MP3`, `AAC`, `Opus`, `Vorbis`, and `MIDI` out of the box—no external codec packs needed.
- **Bit-Perfect USB DAC & 32-Bit Float Output:** Direct exclusive mixer routing (`MIXER_BEHAVIOR_BIT_PERFECT`) for USB DACs and wired headphones on Android 14–16, with pure stereo output untouched by system spatializers.
- **64-Bit Float Equalizer & DSP:** Expressive 10-band ISO Parametric EQ, **9 built-in AutoEQ presets** (*Harman Over-Ear/IEM*, *Nothing Ear*, *Warm Audiophile*, *Car/Android Auto*, etc.), 5-band Graphic Equalizer & independent Extra Bass with automatic **64-bit Float DSP fallback** when system AudioFX is unavailable, automatic headroom anti-clipping limiter, 3 **BS2B headphone crossfeed** profiles, 16-bit TPDF dithering, stereo balance, and Volume Boost with safety warnings.
- **Live Signal Path & Bluetooth Telemetry:** Inspect your exact `Source → DSP → Output` chain in real time and see active Bluetooth codecs (`LDAC`, `LHDC`, `aptX HD/Adaptive`, `LC3`, `AAC`, `SBC`) with live lossy-link warnings directly on the player.

### 🎨 Design, Lyrics & Personalization
- **Material 3 Expressive UI:** Fluid Jetpack Compose interface with dynamic Material You themes, **AMOLED Pitch Black** mode, custom color palettes, adaptive album-art gradients, and hardware `RenderEffect` blur.
- **Live & Cover Lyrics:** Synchronized line- and word-level `.lrc` lyrics with click-to-seek, **Cover Lyrics** overlaid directly on the player artwork, a built-in `.lrc` editor, and JSON lyrics backup/restore.
- **Resizable Blurred Widgets:** Three Home Screen widgets (`2×2`, `2×3`, and standard) featuring live blur, customizable light/dark solid backgrounds, circular/vinyl cover modes, and wavy progress bars.
- **Deep Visual Control:** Switch between **4 adaptive app icons**, customize cover shapes, vinyl spin, progress bar styles, swipe gestures, custom `.ttf`/`.otf` fonts, real-time audio visualizer, and **10 languages** with per-app locale switching.
- **Quick Player & Smart Sleep Timer:** Open audio files or `.m3u8` streams from any file manager in a floating preview player, and fall asleep to a timer with **"End of current track"** mode and a smooth **10-second fade-out**.

### 📚 Smart Library, Streaming & Car Mode
- **Local Library, CUE Sheets & Folders:** Browse by songs, albums (multi-disc aware), artists, genres, playlists, or a full folder browser; split single-file CD rips via `.cue` sheets, hide unwanted tracks/folders, and filter out short audio clips automatically.
- **On-Device AI Mixes:** Personalized time-of-day, acoustic, discovery, and artist-radio mixes generated 100% locally on your phone—with one-tap habit reset in Privacy settings.
- **Self-Hosted Lossless Streaming:** Connect to **Subsonic / Navidrome**, **Jellyfin**, and **Ampache** with raw uncompressed streaming (`format=raw`) by default, fast paginated library sync, smart offline cache (`512 MB – 5 GB`), and gapless next-track prefetching.
- **Full Android Auto & Scrobbling:** Complete car browse tree with high-res cover artwork, car-exclusive Hi-Res quality badges, bilingual ES/EN voice search, configurable Auto-Resume (`0–5 s`), and multi-target scrobbling (**Subsonic**, **ListenBrainz**, **Last.fm**, and broadcast scrobblers).
- **Nothing Phone Glyph Interface:** Optional rear C1 LED track progress and subtle ambient pulse on Nothing phones, automatically silenced whenever you connect to Android Auto.

### 🔒 Privacy & Security First
- **100% Offline by Default, Zero Trackers:** No ads, no analytics, no crash telemetry, and no cloud accounts. Network access is used strictly when you configure a self-hosted server or scrobbling.
- **Encrypted Credential Vault:** Optional **AES-256-GCM** encryption for server passwords and scrobbling tokens with transparent **Android Keystore** runtime unlock (so Jellyfin and Android Auto work seamlessly on startup) plus **fingerprint / face unlock** protecting server edits, security settings, and backups.
- **Network & IPC Protection:** Blocks unencrypted public HTTP connections uniformly across OkHttp, ExoPlayer, Coil, and `ArtworkContentProvider` (while keeping local LAN/VPN NAS servers supported with clear warnings), restricts local `MusicBinder` IPC to same-UID callers, and uses `OutlinedSecureTextField` for password inputs.

> Want the engineering deep dive? See [`docs/AUDIO-ENGINE.md`](docs/AUDIO-ENGINE.md), [`docs/INTEGRATIONS.md`](docs/INTEGRATIONS.md), and [`docs/SECURITY.md`](docs/SECURITY.md).

---

## 📋 Compatibility & Requirements

| Requirement | Supported Specification |
|---|---|
| **Android Version** | **Android 13+** `minSdk = 33`, `targetSdk = 37`, `compileSdk = 37.1`|
| **CPU Architecture (ABI)** | **`arm64-v8a`** (64-bit ARM devices) |
| **USB DAC Bit-Perfect** | Android 14+ (`API 34+`) with compatible USB DAC / wired audio sink |
| **Bluetooth A2DP Telemetry** | Android 13–16 (`BLUETOOTH_CONNECT` permission; `extendedCodecType` on Android 15/16) |
| **Android Auto** | Wired & wireless Android Auto via Media3 `MediaLibraryService` |
| **Nothing Phone Glyph** | Optional (off by default); Nothing Phone (2) & compatible models (`20111`, `22111`, `23111`, `23113`, `24111`); zero-overhead no-op elsewhere |

---

## 📥 Download & Installation

- **GitHub Releases (Signed `arm64-v8a` APK + SHA-256)**: Download the latest verified release from [**GitHub Releases**](https://github.com/azagramac/music-app-android/releases/latest).
- **Automatic Updates via [Obtainium](https://github.com/ImranR98/Obtainium)**: Add `https://github.com/azagramac/music-app-android` in Obtainium to receive automatic updates directly from signed GitHub Releases.

> [!NOTE]
> **Distribution Flavors (`full` vs `foss` for F-Droid):**  
> Music is 100% open source under `GPL-3.0` with **zero trackers, zero analytics, and zero ads**.
> - **`full` flavor** *(GitHub Releases / Obtainium)*: includes Nothing's optional hardware library (`glyph-matrix-sdk-2.0.aar`) for rear LED **Glyph Interface** playback progress and ambient pulse on Nothing phones.
> - **`foss` flavor** *(F-Droid ready)*: strips the proprietary Nothing AAR cleanly using a no-op stub and builds 100% from open-source dependencies (`./gradlew assembleFossRelease`). See [`docs/FDROID.md`](docs/FDROID.md) for the F-Droid build recipe and checklist.

---

## 🔌 Supported Services & Integrations

- **Self-Hosted Lossless Servers**: **Subsonic / Navidrome** (fast paginated `search3` + incremental `scanStatus` + `format=raw`), **Jellyfin**, and **Ampache**, paired with Media3 **`SimpleCache` (`512 MB – 5 GB`)**.
- **Scrobbling & Cloud Favorites**: **Subsonic/Navidrome** (`scrobble.view` + two-way `star`/`unstar`), **ListenBrainz**, **Last.fm**, and Android broadcast scrobblers (e.g., Pano Scrobbler).
- **In-Car & Hardware**: **Android Auto** (dedicated `ArtworkContentProvider`, car-only Hi-Res badges, ES/EN voice search, Auto-Resume `0–5 s`) and **Nothing Phone Glyph Interface** (auto-suppressed during Android Auto).

See [`docs/INTEGRATIONS.md`](docs/INTEGRATIONS.md) for protocol and configuration details.

---

## 📚 Technical Documentation

| Document | Contents |
|---|---|
| **[Architecture](docs/ARCHITECTURE.md)** | Package layout (117 Kotlin files), layer diagram, `AppContainer` DI, `PlaybackUiState` (`StateFlow`), Room 3 (`v8`), domain settings stores, manifest components, dependencies |
| **[Audio Engine](docs/AUDIO-ENGINE.md)** | Media3 ExoPlayer `1.11.1`, NextLib FFmpeg codecs, 64-bit Float DSP & AudioFX fallback, Direct Bit-Perfect USB routing, Signal Path, Bluetooth A2DP inspector |
| **[Security & Privacy](docs/SECURITY.md)** | AES-256-GCM Credential Vault, Android Keystore runtime unlock, BiometricPrompt sensitive-action gate, uniform `CleartextGuardInterceptor`, IPC & hardening |
| **[Integrations](docs/INTEGRATIONS.md)** | Subsonic/Navidrome, Jellyfin, Ampache, `SimpleCache`, Scrobbling, Android Auto, and Nothing Phone Glyph |
| **[Quality Assurance](docs/QUALITY-ASSURANCE.md)** | Android Lint CI (0 errors / 0 Compose hints), 117 JVM unit tests (23 suites), `SafeExecution` error policy, and GitHub Actions release pipeline |
| **[Power & Performance](docs/POWER.md)** | 30-min screen-off battery/CPU/RAM protocol, `PowerPolicy`, `LibraryCache`, `OffloadPolicy`, and ART Baseline Profile verification |
| **[Building Locally](docs/BUILDING.md)** | JDK 21 & Android SDK `37.1` setup, `full` vs `foss` flavors, `keystore.properties`, Gradle commands, offline changelogs, and CI secrets |
| **[F-Droid & FOSS Flavor](docs/FDROID.md)** | `full` vs `foss` isolation, compliance checklist, and ready-to-use `fdroiddata` YAML recipe (`dev.azagra.music.yml`) |
| **[Upgrade Guide (v2.1.0)](docs/UPGRADE-2.1.0.md)** | Complete `v2.0.3 → v2.1.0` upgrade summary, compatibility matrix, audio/security/architecture changes, and release checklist |
| **[Changelog](CHANGELOG.md)** | Release history (`v2.0.0` → `v2.2.2`) |
| **[Contributing](CONTRIBUTING.md)** | Branch workflow, Conventional Commits, coding standards, and PR checklist |

---

## 🧭 Project Status, Contributing & License

- **Current Release**: **`v2.2.2`** (`versionCode = 24`) — actively maintained (`master` for stable releases, `develop` for testing pre-releases).
- **Next Architectural Milestones**: Consolidate secondary settings/customization Activities into Navigation Compose (Phase 6) and complete remaining Lint resource/accessibility cleanups.
- **Contributing**: Pull requests targeting `develop` are welcome — please review [CONTRIBUTING.md](CONTRIBUTING.md), [Code of Conduct](.github/CODE_OF_CONDUCT.md), and [Security Policy](.github/SECURITY.md).
- **License**: Distributed under the **GNU General Public License v3.0 ([`LICENSE`](LICENSE))**.

### Acknowledgments & Credits
- **Maintainer**: [azagramac](https://github.com/azagramac)
- **Original Base Project — [Lune](https://github.com/MrDemonc/Lune) by [MrDemonc](https://github.com/MrDemonc)**: Foundation for the Material 3 Expressive UI, Equalizer/Volume Boost screens, Cover Lyrics, Home dashboard, offline AI mixes, blur backdrop, and widgets.
- **Audiophile & Provider Concepts — [Twelve (LineageOS 24.0)](https://github.com/LineageOS/android_packages_apps_Twelve) by [The LineageOS Project](https://github.com/LineageOS)**: Inspiration for `OutputConfiguration` Signal Path diagnostics, Direct Bit-Perfect USB routing, double-note adaptive icon geometry, and self-hosted media providers.
