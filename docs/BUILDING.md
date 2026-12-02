# Building & Releasing Locally

This guide covers environment requirements, local APK compilation, release signing, testing, and CI/CD configuration for **Music** (`dev.azagra.music`).

---

## 1. Requirements

- **JDK**: **Java 21** (Temurin / OpenJDK 21)
- **Android SDK**:
  - `platforms;android-37.1` (`compileSdk = 37.1`, required by Jetpack Compose `1.13.0` / BOM `2026.11.01`)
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

- **Fail-Fast Policy**: Release builds verify that the keystore file exists and all signing properties are populated when running in release/CI mode.
- **Optional Debug Keystore**: You may also configure `debugStoreFile`, `debugStorePassword`, `debugKeyAlias`, and `debugKeyPassword` in `keystore.properties` for consistent debug signatures across machines.

---

## 3. Common Gradle Commands

```bash
# Run all 47 JVM unit tests (12 suites)
./gradlew testDebugUnitTest

# Run Android Lint static analysis on release build
./gradlew :app:lintRelease --no-daemon

# Build release APK (arm64-v8a, R8 minified, resource-shrunk, ART Baseline Profiles)
./gradlew assembleRelease --no-daemon

# Override versionName for testing/CI builds
./gradlew assembleRelease --no-daemon -PappVersionName="2.0.3-testing.1"
```

### Build Outputs
- **Release APK**: `app/build/outputs/apk/release/Music-release.apk` (~14 MB `arm64-v8a` with bundled FFmpeg)
- **Lint Reports**: `app/build/reports/lint-results-release.html` and `lint-results-release.xml`

---

## 4. Offline Changelogs (`copyChangelogs` Task)

Before compilation (`preBuild`), the `copyChangelogs` task in [`app/build.gradle.kts`](../app/build.gradle.kts) scans `fastlane/metadata/android/en-US/changelog/*.txt`, picks the highest numeric `<versionCode>.txt`, and copies it into `app/src/main/assets/changelogs/` (gitignored). This allows `UpdateChangelogSheet` to display release notes 100% offline with zero network requests during build or runtime.

When bumping a release version:
1. Update `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add `fastlane/metadata/android/en-US/changelog/<versionCode>.txt`, `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, and `fastlane/metadata/android/es-ES/changelogs/<versionCode>.txt`.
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

Trigger a release by pushing a `v*` tag (e.g. `git tag v2.0.3 && git push origin v2.0.3`) or running **Actions → Build package APK → Run workflow** manually.
