# Changelog

All notable changes to **Music** (`dev.azagra.music`) are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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
