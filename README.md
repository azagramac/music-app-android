<div align="center">
  <img src="https://github.com/user-attachments/assets/a3cf6c95-e642-4f97-a543-17239efa0dae" alt="Music banner" width="100%" />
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
    <a href="https://www.paypal.com/paypalme/AzagraMac">
      <img src="https://img.shields.io/badge/Donate-PayPal-00457C?style=for-the-badge&logo=paypal&logoColor=white" alt="Donate with PayPal">
    </a>
  </p>

  <p align="center">
    <b>Music</b> (<i>Música</i> in Spanish) is an open-source, offline-first audiophile music player for Android (<code>GPL-3.0</code>) built with <b>Jetpack Compose</b>, <b>Material 3 Expressive</b>, <b>Media3 ExoPlayer 1.11.1</b>, bundled <b>FFmpeg</b>, and a <b>64-bit Float DSP</b> pipeline.<br>
    Maintained by <a href="https://github.com/azagramac"><b>@azagramac</b></a>.
  </p>
</div>

---

## 📱 Screenshots

### Mobile
<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/01_home.png" width="22%" alt="Home Screen" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02_player.png" width="22%" alt="Full Player (Hi-Res FLAC)" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/03_media_info.png" width="22%" alt="Real-Time Audio Pipeline" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/04_equalizer.png" width="22%" alt="Material 3 Expressive Equalizer" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/05_equalizer_effects.png" width="22%" alt="Rotary Audio Effects & Cards" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/06_audio_settings.png" width="22%" alt="Audio Settings" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/07_settings.png" width="22%" alt="Settings" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/08_widgets.png" width="22%" alt="Expressive & Classic Widgets" />
</p>

### Android Auto
<p align="center">
  <img src="https://github.com/user-attachments/assets/eb777e07-37c3-4889-a8f7-61c7447e97d0" width="45%" alt="Android Auto.01" />
  <img src="https://github.com/user-attachments/assets/5d762c8b-3690-489f-bcb4-7a59b2325d54" width="45%" alt="Android Auto.02" />
  <img src="https://github.com/user-attachments/assets/d07be823-6ee7-42a7-9810-b2736fbc4d36" width="45%" alt="Android Auto.03" />
  <img src="https://github.com/user-attachments/assets/241a6cf8-2534-4927-871e-236d9ca40ba4" width="45%" alt="Android Auto.04" />
</p>

---

## ✨ Features

### 🎧 Audiophile Playback & 64-Bit DSP
- **True Gapless, Crossfade & Automix:** Dual Media3 ExoPlayer engine delivering sample-accurate gapless album transitions alongside smooth customizable crossfade and automix ramps.
- **Hi-Res & Lossless Ready (Bundled FFmpeg):** Plays `FLAC`, `ALAC`, `WAV`, `AIFF`, `DSD` (`.dsf`/`.dff`), `APE`, `WavPack`, `WMA`, `TrueHD`, `AC-3`/`E-AC-3`, `DTS`, `MP3`, `AAC`, `Opus`, `Vorbis`, and `MIDI` out of the box—no external codec packs needed.
- **Bit-Perfect USB DAC & 32-Bit Float Output:** Direct exclusive mixer routing (`MIXER_BEHAVIOR_BIT_PERFECT`) for USB DACs and wired headphones on Android 14–16, with pure stereo output untouched by system spatializers.
- **Material 3 Expressive Equalizer & 64-Bit DSP:** Interactive 10-band cubic spline curve with exact `0.1 dB` precision and `0.0 dB` snap detent, **4 curated profiles** (*Flat*, *Ear BT*, *Hi-Res* gold, and hands-free *Android Auto*), **2×2 rotary arc dials** (Extra Bass, Spatial Audio, Extra Volume Boost, bipolar Balance), collapsible cards for Reverb, Dynamics, and Pitch / 432 Hz tuning, Auto-Preamp & soft limiter, 3 **BS2B headphone crossfeed** profiles, and adaptive **16-bit TPDF dithering**.
- **BS.1770-4 ReplayGain & Real Quality Inspector:** On-device loudness normalization (`Track` / `Album` / `Auto`) with True Peak ceiling protection, unified Hi-Res/Hi-Fi/HQ classification (*Strict* or *Catalog*), and spectral analysis to detect upscaled/transcoded lossless files.
- **Live Signal Path & Bluetooth Telemetry:** Inspect your exact `Source → DSP → Output` chain in real time and see active Bluetooth codecs (`LDAC`, `LHDC`, `aptX HD/Adaptive`, `LC3`, `AAC`, `SBC`) with live lossy-link warnings directly on the player.

### 🎨 Design, Lyrics & Dual Widgets
- **Material 3 Expressive UI:** Fluid Jetpack Compose (`BOM 2026.12.00` / Material 3 `1.5.0`) interface across all **4 theme modes** (*System*, *Light*, *Dark*, and **AMOLED Pitch Black**): redesigned **Home** dashboard (*Top Artist* summary card with `LruCache` artwork palette tint & organic morphing cutout, active track card with circular wavy `ScallopPlayPauseButtonWithProgress`, `Recommendations`, and `Popular artists`), floating **Expressive Bottom Navigation** capsule (`Home`, `Search`, `Library`), live **Audio Output Route Selector** (dynamic Car / Bluetooth / USB DAC-Headphones / Speaker switcher without cutting playback), cohesive **Now Playing** controls with untouched quality badges, and reorganized 4-section Audio Settings.
- **Live & Cover Lyrics:** Synchronized line- and word-level `.lrc` lyrics with click-to-seek, **Cover Lyrics** overlaid directly on the player artwork, a built-in `.lrc` editor, and JSON lyrics backup/restore.
- **Dual Adaptive Home Screen Widgets (`Music · Expressive` & `Music · Classic`):** Independent launcher widget providers with `4×1`, `2×2` (circle/rounded), `4×2`, and `4×3` adaptive layouts, live blur or solid themes, smooth wavy progress updates while unlocked (0 wakeups when screen is off/locked), and one-tap **Add to Home Screen**.
- **Deep Visual Control:** Switch between **5 adaptive app icons**, customize cover shapes, vinyl spin, progress bar styles, swipe gestures, custom `.ttf`/`.otf` fonts, lifecycle-aware audio visualizer, and **10 languages** with per-app locale switching.
- **Quick Player & Smart Sleep Timer:** Open audio files or `.m3u8` streams from any file manager in a floating preview player, and fall asleep to a timer with **"End of current track"** mode and a smooth **10-second fade-out**.

### 📚 Smart Library, Streaming, Car Mode & Power
- **Local Library, Strict Folder Scope, In-File TagLib Editor & CUE Sheets:** Fast in-memory `LibraryCache` strictly scoped to your configured folder (or Android's `Music` directory by default), direct in-file metadata & cover art editing via native **TagLib `1.0.6`** (MP3, FLAC, M4A, AAC, OGG, Opus, AIFF, WMA, APE, WV, DSF; WAV excluded) with atomic safety backup and instant in-place cover refresh, `.cue` sheet splitting, hidden tracks/folders, and short-clip filtering.
- **On-Device AI Mixes:** Personalized time-of-day, acoustic, discovery, and artist-radio mixes generated 100% locally on your phone—with one-tap habit reset in Privacy settings.
- **Self-Hosted Lossless Streaming:** Connect to **Subsonic / Navidrome**, **Jellyfin**, and **Ampache** over HTTP/2 (`OkHttpDataSource`) with raw uncompressed streaming (`format=raw`), stable cache keys (`SimpleCache` `512 MB – 5 GB`), RAM-bounded `AdaptiveLoadControl`, metered/Data Saver prefetch gating, and full remote queue restoration on cold start.
- **Full Android Auto & Scrobbling:** Memoized car browse tree for stutter-free FLAC playback alongside GPS navigation, high-res artwork, car-exclusive Hi-Res badges, automatic hands-free **Android Auto** EQ profile, bilingual ES/EN voice search, configurable Auto-Resume (`0–5 s`), and multi-target scrobbling (**Subsonic**, **ListenBrainz**, **Last.fm**, and broadcast scrobblers).
- **Nothing Phone Flip-to-Glyph:** Optional brief C1 LED pulse on track change when resting face-down (one-shot sensor check, zero background drain), automatically disabled in Battery Saver, below 20% battery, or in Android Auto, and hidden on non-Nothing devices.
- **Battery & Performance Engineered:** Native **120 Hz** display mode negotiation (`< 8 ms` UI, RenderThread & GPU frame stages with zero per-frame tree recompositions), centralized `PowerPolicy`, screen-off UI ticker suspension (`<1%` main-thread CPU), optional screen-off local Hardware Audio Offload, and a compiled ART **Baseline Profile** (`androidx.profileinstaller`).

### 🔒 Privacy & Security First
- **100% Offline by Default, Zero Trackers:** No ads, no analytics, no crash telemetry, and no cloud accounts. Network access is used strictly when you configure a self-hosted server, scrobbling, or check for GitHub updates.
- **Encrypted Credential Vault:** Optional **AES-256-GCM** encryption for server passwords and scrobbling tokens with transparent **Android Keystore** runtime unlock plus **AndroidX Biometric `1.4.0`** (`BiometricPrompt` + `CryptoObject`) protecting server edits, security settings, and backups.
- **Network & IPC Protection:** Blocks unencrypted public HTTP connections uniformly across OkHttp, ExoPlayer, Coil, and `ArtworkContentProvider` (while keeping local LAN/VPN NAS servers supported with clear warnings), restricts local `MusicBinder` IPC to same-UID callers, and uses `OutlinedSecureTextField` for password inputs.

> Want the engineering deep dive? See [`docs/AUDIO-ENGINE.md`](docs/AUDIO-ENGINE.md), [`docs/POWER.md`](docs/POWER.md), [`docs/INTEGRATIONS.md`](docs/INTEGRATIONS.md), and [`docs/SECURITY.md`](docs/SECURITY.md).

---

## 📋 Compatibility & Requirements

| Requirement | Supported Specification |
|---|---|
| **Android Version** | **Android 13+** (`minSdk = 33`, `targetSdk = 37`, `compileSdk = 37.1`) |
| **CPU Architecture (ABI)** | **`arm64-v8a`** / **`arm64-v9`** (64-bit ARM devices) |
| **USB DAC Bit-Perfect** | Android 14+ (`API 34+`) with compatible USB DAC / wired audio sink |
| **Bluetooth A2DP Telemetry** | Android 13–16 (`BLUETOOTH_CONNECT` permission; `extendedCodecType` on Android 15/16) |
| **Android Auto** | Wired & wireless Android Auto via Media3 `MediaLibraryService` |
| **Nothing Phone Glyph** | Optional (off by default); Nothing Phone (2) & compatible models (`20111`, `22111`, `23111`, `23113`, `24111`); hidden & zero-overhead no-op on other devices |

---

## 📥 Download & Installation

- **GitHub Releases (Signed `arm64-v8a` APK + SHA-256)**: Download the latest verified release from [**GitHub Releases**](https://github.com/azagramac/music-app-android/releases/latest) — the `full` flavor also includes an optional **in-app GitHub Release updater** that notifies you of new versions and downloads/installs only if you confirm.
- **Automatic Updates via [Obtainium](https://github.com/ImranR98/Obtainium)**: Add `https://github.com/azagramac/music-app-android` in Obtainium to receive automatic updates directly from signed GitHub Releases.

> [!NOTE]
> **Distribution Flavors (`full` vs `foss` for F-Droid):**  
> Music is 100% open source under `GPL-3.0` with **zero trackers, zero analytics, and zero ads**.
> - **`full` flavor** *(GitHub Releases / Obtainium)*: includes Nothing's optional hardware library (`glyph-matrix-sdk-2.0.aar`) for Flip-to-Glyph track-change pulses on Nothing phones and the optional in-app GitHub Release updater.
> - **`foss` flavor** *(F-Droid ready)*: strips the proprietary Nothing AAR cleanly using a no-op stub, disables self-update APK installation, and builds 100% from open-source dependencies (`./gradlew assembleFossRelease`). See [`docs/FDROID.md`](docs/FDROID.md) for the F-Droid build recipe and checklist.

---

## 🔌 Supported Services & Integrations

- **Self-Hosted Lossless Servers**: **Subsonic / Navidrome** (fast paginated `search3` + incremental `scanStatus` + `format=raw`), **Jellyfin**, and **Ampache**, paired with Media3 **`SimpleCache` (`512 MB – 5 GB`)** and HTTP/2 `OkHttpDataSource`.
- **Scrobbling & Cloud Favorites**: **Subsonic/Navidrome** (`scrobble.view` + two-way `star`/`unstar`), **ListenBrainz**, **Last.fm**, and Android broadcast scrobblers (e.g., Pano Scrobbler).
- **In-Car & Hardware**: **Android Auto** (dedicated `ArtworkContentProvider`, car-only Hi-Res badges, automatic Android Auto EQ profile, ES/EN voice search, Auto-Resume `0–5 s`) and **Nothing Phone Flip-to-Glyph** (auto-suppressed in Android Auto, Battery Saver, and below 20% battery).

See [`docs/INTEGRATIONS.md`](docs/INTEGRATIONS.md) for protocol and configuration details.

---

## 📚 Technical Documentation

| Document | Contents |
|---|---|
| **[Architecture](docs/ARCHITECTURE.md)** | Package layout, `ui/` Expressive Home & EQ, dynamic audio route selector, `AppContainer` DI, `PlaybackUiState` (`StateFlow`), Room 3 (`v9`), domain settings stores, dual widgets, dependencies |
| **[Audio Engine](docs/AUDIO-ENGINE.md)** | Media3 ExoPlayer `1.11.1`, NextLib FFmpeg codecs, 64-bit Float DSP, 4 curated EQ profiles, BS.1770-4 ReplayGain, Real Quality Inspector, Direct Bit-Perfect USB, smart offload, Bluetooth A2DP inspector |
| **[Security & Privacy](docs/SECURITY.md)** | AES-256-GCM Credential Vault, Android Keystore runtime unlock, AndroidX Biometric `1.4.0` gate, uniform `CleartextGuardInterceptor`, IPC & hardening |
| **[Integrations](docs/INTEGRATIONS.md)** | Subsonic/Navidrome, Jellyfin, Ampache, `SimpleCache`, Scrobbling, Android Auto, and Nothing Phone Flip-to-Glyph |
| **[Quality Assurance](docs/QUALITY-ASSURANCE.md)** | Android Lint CI (0 errors / 0 Compose hints), 150 JVM unit tests across 29 suites, `SafeExecution` error policy, and GitHub Actions release pipeline |
| **[Power & Performance](docs/POWER.md)** | 30-min screen-off battery/CPU/RAM protocol, 120 Hz (`< 8 ms`) UI latency benchmark, `PowerPolicy`, `LibraryCache`, `OffloadPolicy`, and ART Baseline Profile verification |
| **[Building Locally](docs/BUILDING.md)** | JDK 21 & Android SDK `37.1` setup, `full` vs `foss` flavors, `keystore.properties`, Gradle commands, offline changelogs, and CI secrets |
| **[F-Droid & FOSS Flavor](docs/FDROID.md)** | `full` vs `foss` isolation, compliance checklist, and ready-to-use `fdroiddata` YAML recipe (`dev.azagra.music.yml`) |
| **[Changelog](CHANGELOG.md)** | Release history (`v2.0.0` → `v2.4.3`) |
| **[Contributing](CONTRIBUTING.md)** | Branch workflow, Conventional Commits, coding standards, and PR checklist |

---

## 🎯 Problem It Solves & What Sets It Apart

On Android, listening to your own music usually forces an awkward compromise:

- **Modern UI players cut corners on audio** — most Material You apps wrap Android's basic `MediaPlayer`, resampling Hi-Res tracks through the system mixer without true gapless playback, FFmpeg codecs, or USB DAC bit-perfect output.
- **Audiophile players feel dated or fragmented** — capable audio engines often trade away fluid Material 3 design, synchronized cover lyrics, resizable blurred widgets, or proper Android Auto artwork.
- **Local libraries and home servers live in separate apps** — if you keep local FLACs on your phone and stream from Navidrome, Subsonic, Jellyfin, or Ampache at home, you end up juggling two players—often with telemetry or unencrypted credentials.

**Music** combines a Material 3 Expressive interface with a Media3 + FFmpeg + 64-bit Float DSP playback engine, native local and self-hosted lossless streaming, full Android Auto support, low-power background architecture, and offline-first privacy—all in one open-source APK.

---

## 🧭 Project Status, Contributing & License

- **Current Release**: **`v2.4.3`** (`versionCode = 30`) — actively maintained (`master` for stable releases, `develop` for testing pre-releases).
- **Contributing**: Pull requests targeting `develop` are welcome — please review [CONTRIBUTING.md](CONTRIBUTING.md), [Code of Conduct](.github/CODE_OF_CONDUCT.md), and [Security Policy](.github/SECURITY.md).
- **License**: Distributed under the **GNU General Public License v3.0 ([`LICENSE`](LICENSE))**.

### Acknowledgments & Credits
- **Maintainer**: [Jose L. Azagra (`@azagramac`)](https://github.com/azagramac)
- **Open-Source Acknowledgments**: Inspired by audiophile routing concepts from [LineageOS Twelve](https://github.com/LineageOS/android_packages_apps_Twelve) and early UI roots in [Lune](https://github.com/MrDemonc/Lune).
