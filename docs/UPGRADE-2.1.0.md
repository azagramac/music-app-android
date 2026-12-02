# Upgrade Guide: v2.0.3 → v2.1.0

This document summarizes everything that changed between **Music `v2.0.3` (`versionCode = 19`)** and **Music `v2.1.0` (`versionCode = 20`)**, including user-facing upgrades, compatibility guarantees, audio engine enhancements, architectural refactoring, security hardening, and static-analysis improvements.

---

## 1. Compatibility & Upgrade Safety

Upgrading directly from **`v2.0.3`** (or any `v2.0.x` release) to **`v2.1.0`** is **100% in-place and backwards-compatible**:

| Area | Status | Details |
|---|---|---|
| **Android OS & ABI** | Unchanged | `minSdk = 33` (Android 13+), `targetSdk = 37`, `compileSdk = 37.1`, `arm64-v8a`. |
| **Room Database** | Unchanged | `music_database` remains on **schema version `8`** — playlists, play stats, and song metadata overrides are preserved without migration. |
| **Settings & Preferences** | 100% Compatible | All `music_settings`, `music_providers`, and `music_vault` `SharedPreferences` keys remain unchanged. |
| **Credential Vault** | 100% Compatible | Existing AES-256-GCM encrypted server passwords and scrobbling tokens continue to unlock transparently via Android Keystore (`music_vault_auto_key`) with biometric/password verification for sensitive actions. |
| **Android Manifest Components** | Unchanged | `MainActivity`, `MusicService`, `MusicWidgetProvider`, `ArtworkContentProvider`, and all 4 adaptive launcher icon aliases keep their exact class names — Home Screen widgets and shortcuts stay intact. |

---

## 2. Highlights & User-Facing Improvements

### 2.1 Audio Engine, Graphic Equalizer & Bluetooth Telemetry
- **Reliable 5-Band Graphic Equalizer & Extra Bass on All ROMs**:
  - Pre-allocates the `ExoPlayer` `audioSessionId` and refreshes EQ state immediately on session attach.
  - Automatically switches the audio sink from 32-bit Float / Direct Output to standard PCM whenever legacy Android `AudioEffect`s are active (preserving **32-bit Float** and **Bit-Perfect USB DAC** output untouched when legacy FX are off or when using the 10-band 64-bit Float Parametric EQ).
  - Adds an automatic **64-bit Float DSP fallback** (`HiResDspAudioProcessor`) with **10 built-in 5-band presets** whenever `AudioFlinger` rejects native `Equalizer`/`BassBoost` (such as `status -38` on LineageOS 23.2 and custom ROMs), skipping repeated failing AudioFX retries once fallback is active.
- **Equalizer UX & AutoEQ Tuning**:
  - Added an inline enable/disable switch directly on the Graphic Equalizer card, fixed the disabled state label, and enabled toggling **Extra Bass** independently.
  - Rebalanced the built-in **Nothing Ear** 10-band parametric EQ preset curve.
- **Cleaner Bluetooth & AudioFX Telemetry**:
  - Guarded `BluetoothA2dp.getCodecStatus()` against `null` when no Bluetooth audio device is connected (`BluetoothAudioInspector`) and silenced non-fatal `Virtualizer`/`ReverbEffect` unavailable stack-trace spam.

### 2.2 Architecture & Maintainability (Phases 4 & 5)
- **Focused `MusicService` Delegates (`dev.azagra.music.playback`)**:
  - Extracted `AndroidAutoBrowseDelegate`, `AudioRoutingController`, and `PlaybackNotificationController` out of `MusicService` to isolate Android Auto browsing, smart audio routing/car mode, and media notifications.
- **Clean Package Organization**:
  - Reorganized 16 pure domain/utility classes out of `tools/` into dedicated `playback/`, `library/`, and `core/` packages while keeping manifest entry points (`MusicService`, `MusicWidgetProvider`, `ArtworkContentProvider`) and core facades in `tools/`.
- **Lightweight DI & Reactive State**:
  - Added `dev.azagra.music.core.AppContainer` (exposed via `MusicApplication` and `Context.appContainer`) to centralize singleton wiring.
  - Added `@Immutable` `dev.azagra.music.playback.PlaybackUiState` exposed via `PlaybackManager.uiState: StateFlow<PlaybackUiState>`.

### 2.3 Security Hardening
- **Uniform Cleartext HTTP Protection**: Extended `CleartextGuardInterceptor` across **Media3 ExoPlayer** (`MusicService`), **Coil** (`MusicApplication`), and **`ArtworkContentProvider`** so public unencrypted HTTP URLs are blocked consistently across audio streams and artwork requests while keeping local LAN/VPN NAS servers working.
- **Local `MusicBinder` IPC Restriction**: `MusicService.onBind()` now restricts local `MusicBinder` access strictly to same-UID callers while preserving standard Media3 `MediaLibraryService` external binding for Android Auto and system media controls.
- **Secure Compose Password Inputs**: Migrated password fields in settings and provider dialogs to Material 3 `OutlinedSecureTextField`.

### 2.4 Code Quality, Compose Performance & Android Lint
- **0 Android Lint Errors** (down from `251`):
  - Migrated all 241 `LocalContext.current.resources` calls to `LocalResources.current`.
  - Resolved 9 `RemoteViews` `UseAppTint` widget layout findings and fixed format string bugs (`contributions_count` across 8 locales, `ai_local_learning_desc`, and Arabic `card_play_count_single`).
- **0 Compose Quality & Performance Hints** (down from `58`):
  - Resolved all 39 `AutoboxingStateCreation` (`mutableIntStateOf`/`mutableFloatStateOf`), 12 `ModifierParameter`, 4 `ConfigurationScreenWidthHeight` (`LocalWindowInfo.current.containerSize`), 2 `FrequentlyChangingValue` (`graphicsLayer` + `derivedStateOf`), and 1 `MutableCollectionMutableState` (`Set<Long>`).
- **328 Kotlin & Platform Warnings Resolved (Phase L4a)**:
  - Migrated 209 `UseKtx` calls to AndroidX KTX extensions (`SharedPreferences.edit { }`, `toUri()`, `toColorInt()`, `createBitmap()`, `Bitmap.scale()`, `bitmap[x, y]`).
  - Removed 90 obsolete `Build.VERSION.SDK_INT` checks for API ≤ 33 (`minSdk = 33`), migrated `res/mipmap-anydpi-v26/` → `res/mipmap-anydpi/`, and merged `res/values-v31/colors.xml` into `res/values/colors.xml` (preserving all API 34/35+ checks).
  - Fixed 18 `AutoboxingStateValueProperty`, 5 `ApplySharedPref`, 5 `SwitchIntDef`, and 1 `EmptySuperCall`.

---

## 3. Verification Checklist Before Release

- [x] `app/build.gradle.kts` updated to `versionCode = 20`, `versionName = "2.1.0"`.
- [x] All 10 `strings.xml` locales validated (XML integrity, EN/ES 100% key parity, zero format-specifier mismatches).
- [x] `fastlane/` metadata (`en-US` & `es-ES`) and `changelogs/20.txt` updated.
- [x] `README.md`, `CHANGELOG.md`, and `docs/` synchronized with `v2.1.0`.
- [ ] Run `./gradlew testDebugUnitTest :app:lintRelease assembleRelease` in CI / local environment and verify `arm64-v8a` APK signature + on-device playback smoke test.
