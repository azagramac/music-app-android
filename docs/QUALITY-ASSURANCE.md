# Quality Assurance, Testing & CI/CD

This document describes the static analysis, automated testing, error-handling policies, dependency hygiene, and CI/CD release verification pipeline of **Music** (`dev.azagra.music`).

---

## 1. Static Analysis — Android Lint (`:app:lintRelease`)

- **CI Execution**: Every run of [`.github/workflows/release.yml`](../.github/workflows/release.yml) executes `./gradlew :app:lintRelease --no-daemon` prior to assembling the release APK.
- **Artifact Retention**: Both `app/build/reports/lint-results-release.html` and `app/build/reports/lint-results-release.xml` are uploaded as `android-lint-reports` (30-day retention) on every workflow run (`if: always()`).
- **Configuration (`app/build.gradle.kts`)**:
  - `minSdk = 33`, `compileSdk = 37.1`, `targetSdk = 37` (eliminates obsolete `< API 33` compatibility noise and aligns with Compose `1.13.0` AAR metadata).
  - `disable += "MissingTranslation"` (localized strings across 10 languages fall back cleanly to English defaults).
- **Current Baseline (`v2.4.3`)**: **0 Errors**, **0 Compose Hints**, **0 Kotlin deprecation warnings**, and **328+ Kotlin/platform warnings resolved** (`UseKtx`, `ObsoleteSdkInt`, `AutoboxingStateValueProperty`, `AutoboxingStateCreation`, `StringFormatInvalid`, `ApplySharedPref`, `SwitchIntDef`, `EmptySuperCall`).

---

## 2. Automated Unit Test Suites (`app/src/test/`)

Run all **150 pure-JVM unit tests** across **29 test suites** locally or in CI:

```bash
./gradlew testFullDebugUnitTest
```

| Test Suite | Tests | Coverage Focus |
|---|---:|---|
| `tools/AndroidAutoSessionTest.kt` | 13 | Android Auto browse tree IDs, ES/EN voice search normalization, car-only Hi-Res/Hi-Fi subtitle badges, Flip-to-Glyph guards, and `ArtworkContentProvider` URI generation |
| `audio/HiResDspAudioProcessorTest.kt` | 11 | 64-bit Float biquad EQ filtering, zero-copy bypass (`NOT_SET`), Auto-Preamp + `tanh` soft limiter, BS2B crossfeed, xorshift64 16-bit TPDF silence distribution (`{-1,0,+1}` LSB, mean ≈ 0), lossy headroom, and 16/24/32-bit PCM handling |
| `audio/AudioQualityTierTest.kt` | 9 | Unified Hi-Res / Hi-Fi / HQ classification under Strict vs Catalog criteria across FLAC 24/44.1, FLAC 16/44.1, MP3 320, DSD, and edge cases |
| `audio/OutputDepthPolicyTest.kt` | 9 | Pure decision table for direct USB bit-perfect bypass, 16-bit Android Auto / Bluetooth TPDF dither, 24-bit LDAC preservation, and configurable lossy headroom |
| `audio/OutputConfigurationUtilsTest.kt` | 8 | Signal Path classification (Bit-Perfect USB verdict, float transcoding, reliable sample-rate detection, downsampling detection) and `DirectOutputAudioSink` reflection fallback |
| `widget/WidgetLayoutSelectorTest.kt` | 8 | Adaptive Material 3 Expressive widget layout selection across `strip`, `circle`, `square`, `wide`, and `large` cell grids |
| `audio/AudioQualityAnalyzerTest.kt` | 6 | 24-bit zero-padding detection (`PADDED_BIT_DEPTH`), 8192-point Hann FFT spectral cutoff detection (`SUSPECT_TRANSCODE`, `UPSAMPLED_SUSPECT`, `GENUINE`), and `LOSSY_SOURCE` |
| `audio/ReplayGainAndLoudnessTest.kt` | 6 | ITU-R BS.1770-4 1 kHz stereo -23 dBFS → -23.0 LUFS ±0.1 (48 & 44.1 kHz), 4x inter-sample true peak, peak-capped gain math, RG/R128 tag parsing, and 10 ms DSP gain ramp |
| `ui/HomePresentationLogicTest.kt` | 6 | 4-mode theme state cycling (`System → Light → Dark → AMOLED`) and `classifyAudioRouteKind` priority (`ANDROID_AUTO > BLUETOOTH > HEADPHONES_DAC > SPEAKER`) |
| `core/PowerPolicyAndScrobbleTest.kt` | 5 | `PowerPolicyState` visualizer/widget/analysis gating and monotonic `ScrobbleTimeTracker` across pause, resume, seek, short tracks, and 4-minute cap |
| `core/SafeExecutionTest.kt` | 5 | `runSafeCatching` / `runSafeOrNull` / `runSafeOrDefault` warning logging and strict rethrow of `CancellationException` and JVM `Error`s |
| `providers/StreamingAndCachePolicyTest.kt` | 5 | `StableAudioCacheKey` token invariance & quality differentiation, `AdaptiveLoadControlFactory` RAM bounds, metered/Data Saver prefetch guard, and batch scrobble builders |
| `ui/audio/EqMathUtilsTest.kt` | 5 | 10-band / 5-band EQ spline curve math, dB clamping, `0.0 dB` snap detent, and 240° rotary dial angle mapping |
| `audio/HiResDspEquivalenceTest.kt` | 4 | Bit-for-bit equivalence (`assertArrayEquals`) of flat-array/bulk-buffer `HiResDspAudioProcessor` vs reference across FLOAT/32/24/16-bit and 1/2/6 channels, plus 24-bit USB bypass null test |
| `core/AppUpdateManagerTest.kt` | 8 | SemVer + pre-release ordering, Stable vs Pre-release OTA channel selection & anti-downgrade guard, 48 h snooze & NAND write-avoidance, `full`/`foss` `.apk` + `.sha256` selection, and SHA-256 verification |
| `security/CredentialSecurityTest.kt` | 4 | AES-256-GCM + PBKDF2-HMAC-SHA256 round-trip, wrong-password & AAD rejection, and `NetworkSecurityHelper` cleartext policy |
| `audio/OffloadPolicyTest.kt` | 3 | Complete truth table of `OffloadPolicy.decide` (13 blocking conditions + ReplayGain attenuation via `player.volume`) |
| `library/LibraryCacheTest.kt` | 3 | Single-load `InMemorySongStore`, O(1) lookup, monotonic versioning, debounced write coalescing, and 8-thread concurrency |
| `library/MusicFolderScopeTest.kt` | 4 | Default `Music` root resolution, direct/SAF (`primary:` & SD) root parsing, strict subdirectory containment, and external folder rejection |
| `library/EditableAudioFormatsTest.kt` | 3 | Editable format allowlist (MP3/FLAC/M4A/AAC/OGG/Opus/AIFF/WMA/DSF/APE/WV) and strict `.wav` extension/MIME rejection |
| `library/TagMetadataMergerTest.kt` | 4 | Non-core tag preservation (`REPLAYGAIN_*`, `TRACKNUMBER`, `LYRICS`), `Front Cover` replacement, image magic-byte MIME detection, and post-write `AudioProperties` integrity |
| `providers/AudioCodecAndProvidersTest.kt` | 3 | Container/codec inspection (ALAC vs AAC in `.m4a`, DSD/FLAC Hi-Res classification) and raw lossless stream URLs |
| `providers/ScrobbleManagerTest.kt` | 3 | Scrobble thresholds (50% duration / 4-minute cap), metadata sanitization, and multi-target dispatch |
| `settings/SettingsStoresTest.kt` | 3 | Domain store defaults, numeric clamping (`crossfeedMode`, `autoResumeDelaySeconds`, `nothingGlyphMode`, `remoteAudioCacheSizeMb`), sort fallbacks, and duration filtering |
| `widget/WidgetProgressMathTest.kt` | 3 | Expressive widget wavy progress phase quantization and progress fraction clamping |
| `tools/CueSheetParserTest.kt` | 2 | Single-file `.cue` parsing, `INDEX 01` frame-to-millisecond math, `PERFORMER`, and `REM DISCNUMBER` |
| `CharsetUtilsTest.kt` | 2 | BOM & legacy encoding detection (`UTF-8`, `Windows-1252`, `ISO-8859-1`) for `.lrc` and `.cue` files |
| `WavMetadataTest.kt` | 2 | RIFF/WAV `LIST INFO` and embedded ID3v2 tag extraction |
| `ExampleUnitTest.kt` | 1 | Base JUnit sanity check |

---

## 3. Code Quality & Error-Handling Standards

- **Zero `!!` Non-Null Assertions**: All 35 `!!` operators in `app/src/main/java/` have been removed in favor of safe calls (`?.`), local `val` captures, and `getOrElse`.
- **Zero Silent Empty Catches**: All 44 empty `catch (...Exception|Throwable) {}` blocks have been replaced with centralized [`SafeExecution.kt`](../app/src/main/java/dev/azagra/music/core/SafeExecution.kt) helpers (`runSafeCatching`, `runSafeOrNull`, `runSafeOrDefault`, `runSafeUnit`), which:
  1. **Always rethrow `CancellationException`** (preserving structured coroutine cancellation) and JVM **`Error`s**.
  2. **Log every caught failure** via `Log.w(tag, "$operation failed: ...")`.
- **Native Resource Cleanup**: `MediaMetadataRetriever` and `MediaExtractor` instances are released inside `finally` blocks to prevent native descriptor leaks on malformed files.
- **Lifecycle-Aware State Collection**: All Compose `StateFlow` collectors use `collectAsStateWithLifecycle()`.
- **Service Coroutine Isolation**: `MusicService` runs background jobs on `SupervisorJob() + CoroutineExceptionHandler`.

---

## 4. CI/CD Pipeline (`.github/workflows/release.yml`)

Triggered on `v*` Git tags or manual `workflow_dispatch`:

1. **Environment Setup**: Full git history checkout (`fetch-depth: 0`), Temurin **JDK 21**, Gradle `9.8.2`, and Android SDK `platforms;android-37.1` + `build-tools;37.0.0`.
2. **Release Keystore Decoding**: Decodes `KEYSTORE_BASE64` into `$RUNNER_TEMP/release.jks` (`chmod 600`) and validates key alias via `keytool`.
3. **Android Lint**: Runs `:app:lintRelease --no-daemon` and uploads HTML/XML Lint reports.
4. **Release Build & Signature Verification**:
   - Runs `./gradlew assembleRelease --no-daemon -PappVersionName="<version>"` with R8 minification, resource shrinking, and ART Baseline Profiles.
   - Verifies the signed `arm64-v8a` APK with `apksigner verify --print-certs`.
   - Generates a `.sha256` checksum alongside the APK.
5. **Channel Routing & Release Notes**:
   - Builds commit-based release notes (`dist/RELEASE_NOTES.md`) directly from git history since the previous tag.
   - **`develop` / non-main branches**: Publishes as **Pre-release** (`music-v<semver>-arm64-v8a-develop-<run>.apk`, `make_latest: false`).
   - **`master` / `main` or stable `v*` tags**: Publishes as **Latest Release** (`music-v<semver>-arm64-v8a-release.apk`, `make_latest: true`).
6. **Telegram Delivery & Cleanup**: Delivers the signed APK + release metadata to Telegram and wipes temporary keystore/dist artifacts (`if: always()`).

---

## 5. Dependency Hygiene

- All library versions are centralized in [`gradle/libs.versions.toml`](../gradle/libs.versions.toml).
- Stable production tracks only (`Kotlin 2.5.0`, `Compose BOM 2026.12.00`, `Material 3 1.5.0`, `Coil 3.7.0`, `Coroutines 1.11.0`, `Core KTX 1.20.0`, `Activity Compose 1.13.1`, `Lifecycle 2.11.1`, `Biometric 1.4.0`, `OkHttp 5.5.1`, `Media3 1.11.1`, `Room 3.0.3`, `AGP 9.5.3`, `KSP 2.3.16`).
- Zero network calls during Gradle build (`copyChangelogs` reads local `fastlane/` files; `dependenciesInfo { includeInApk = false }`).
