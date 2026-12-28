# Building & Releasing Locally

This guide covers environment requirements, local APK compilation, release signing, testing, and CI/CD configuration for **Music** (`dev.azagra.music`).

---

## 1. Requirements

- **JDK**: **Java 21** (Temurin / OpenJDK 21)
- **Android SDK**:
  - `platforms;android-37.1` (`compileSdk = 37.1`, required by Jetpack Compose `1.13.1` / BOM `2026.12.00`)
  - `build-tools;37.0.0`
- **Gradle**: Included **Gradle Wrapper `9.8.2`** (`./gradlew`) — no separate Gradle installation required.
- **Android Gradle Plugin**: `9.5.0` · **Kotlin**: `2.4.21` · **KSP**: `2.3.13`.

Install the required SDK components via `sdkmanager`:

```bash
sdkmanager "platforms;android-37.1" "build-tools;37.0.0"
```

---

## 2. Local Release Signing (`keystore.properties`)

Create `keystore.properties` in the repository root (already listed in [`.gitignore`](../.gitignore)):

```properties
storeFile=/path/to/release.jks
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

- **Fail-Fast Policy**: Release builds verify that the keystore file exists and all signing properties are populated when `-PrequireReleaseSigning=true` is passed (enabled in CI). Without that flag, unsigned release APKs (such as `:app:assembleFossRelease` on F-Droid buildservers) can be built cleanly and signed externally.
- **Optional Debug Keystore**: You may also configure `debugStoreFile`, `debugStorePassword`, `debugKeyAlias`, and `debugKeyPassword` in `keystore.properties` for consistent debug signatures across machines.

---

## 3. Distribution Flavors (`full` vs `foss`) & Gradle Commands

| Flavor | Target | Nothing Glyph SDK (`glyph-matrix-sdk-2.0.aar`) | `BuildConfig.HAS_NOTHING_GLYPH` |
|---|---|---|---|
| **`full`** *(default)* | GitHub Releases / Obtainium | Included (`app/src/full/`) | `true` |
| **`foss`** | F-Droid / 100% FOSS builds | Excluded (no-op stub in `app/src/foss/`) | `false` |

```bash
# Run all 133 JVM unit tests (26 suites)
./gradlew testFullDebugUnitTest

# Run Android Lint static analysis on full release build
./gradlew :app:lintFullRelease --no-daemon

# Build signed full release APK (arm64-v8a, R8 minified, resource-shrunk, ART Baseline Profiles)
./gradlew assembleFullRelease --no-daemon -PrequireReleaseSigning=true

# Build 100% FOSS release APK (no proprietary Nothing SDK; no keystore required)
./gradlew assembleFossRelease --no-daemon

# Override versionName for testing/CI builds
./gradlew assembleFullRelease --no-daemon -PappVersionName="2.1.0-testing.1" -PrequireReleaseSigning=true
```

### Build Outputs
- **Full Release APK**: `app/build/outputs/apk/full/release/Music-full-release.apk` (~19 MB `arm64-v8a` with bundled FFmpeg)
- **FOSS Release APK**: `app/build/outputs/apk/foss/release/Music-foss-release-unsigned.apk` (or `Music-foss-release.apk` if `keystore.properties` is present)
- **Lint Reports**: `app/build/reports/lint-results-fullRelease.html` and `lint-results-fullRelease.xml`

---

## 4. Offline Changelogs (`copyChangelogs` Task)

Before compilation (`preBuild`), the `copyChangelogs` task in [`app/build.gradle.kts`](../app/build.gradle.kts) scans `fastlane/metadata/android/en-US/changelogs/*.txt`, picks the highest numeric `<versionCode>.txt`, and copies it into `app/src/main/assets/changelogs/` (gitignored). This allows `UpdateChangelogSheet` to display release notes 100% offline with zero network requests during build or runtime.

When bumping a release version:
1. Update `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` and `fastlane/metadata/android/es-ES/changelogs/<versionCode>.txt` (≤ 500 chars each).
3. Update `CHANGELOG.md`.

---

## 5. CI/CD Secrets (`.github/workflows/release.yml`)

| Secret | Description |
|---|---|
| `KEYSTORE_BASE64` | Release `.jks` encoded as single-line Base64 (`base64 -w 0 release.jks`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias (auto-detected from `PrivateKeyEntry` if omitted) |
| `KEY_PASSWORD` | Signing key password |
| `TELEGRAM_BOT_TOKEN` | Optional Telegram Bot token (`@BotFather`) for APK delivery |
| `TELEGRAM_CHAT_ID` | Optional destination Telegram user, group, or channel ID |

Trigger a release by pushing a `v*` tag (e.g. `git tag v2.4.0 && git push origin v2.4.0`) or running **Actions → Build package APK → Run workflow** manually.
