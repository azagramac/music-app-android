# F-Droid Distribution & Build Recipe (`foss` Flavor)

**Music** (`dev.azagra.music`) provides a dedicated **`foss`** Gradle product flavor engineered to meet F-Droid's Inclusion Policy while keeping the **`full`** flavor (with Nothing Phone Glyph hardware support) available on GitHub Releases.

---

## 1. What Differs Between `full` and `foss`

| Aspect | `full` (GitHub Releases) | `foss` (F-Droid) |
|---|---|---|
| **Application ID** | `dev.azagra.music` | `dev.azagra.music` |
| **Nothing Glyph SDK (`glyph-matrix-sdk-2.0.aar`)** | Linked via `fullImplementation` | Excluded completely |
| **`NothingGlyphController`** | Hardware controller in `app/src/full/` | Zero-dependency no-op stub in `app/src/foss/` |
| **Manifest entries** | Adds `com.nothing.ketchum.permission.ENABLE`, `NothingKey`, and `REQUEST_INSTALL_PACKAGES` in `app/src/full/AndroidManifest.xml` | Not present in merged manifest |
| **In-app GitHub Releases updater** | Enabled (`BuildConfig.HAS_IN_APP_UPDATER = true`) | Disabled (`BuildConfig.HAS_IN_APP_UPDATER = false`, updates managed by F-Droid) |
| **Settings & About UI** | Shows Nothing Glyph toggle/mode & SDK license (`BuildConfig.HAS_NOTHING_GLYPH = true`) | Hidden cleanly (`BuildConfig.HAS_NOTHING_GLYPH = false`) |
| **Signing** | Fail-fast signed via `-PrequireReleaseSigning=true` | Builds unsigned cleanly without `keystore.properties` |
| **Everything else** | 100% identical (Media3 + FFmpeg, 64-bit DSP, USB Bit-Perfect, Subsonic/Jellyfin/Ampache, Android Auto, AES-256-GCM Vault) | 100% identical |

---

## 2. Compliance Checklist

- [x] **100% FOSS dependencies in `foss` flavor**: `google()`, `mavenCentral()`, and `jitpack.io` strictly scoped to `com.github.philburk` (transitive `jsyn` dependency of `androidx.media3:media3-exoplayer-midi`).
- [x] **No Google Play signing block**: `dependenciesInfo { includeInApk = false; includeInBundle = false }` enabled in `app/build.gradle.kts`.
- [x] **Zero proprietary binaries in `foss` build**: `app/libs/glyph-matrix-sdk-2.0.aar` is stripped via `rm:` in the `fdroiddata` recipe and not referenced by `foss`.
- [x] **Unified Fastlane metadata**: `fastlane/metadata/android/{en-US,es-ES}/` with `changelogs/<versionCode>.txt` ≤ 500 characters, `short_description.txt` ≤ 80 chars, `full_description.txt` ≤ 4000 chars (including Lune fork attribution).
- [x] **Local screenshots**: `.png` screenshots added to `fastlane/metadata/android/en-US/images/phoneScreenshots/` and `es-ES/images/phoneScreenshots/`.

> [!NOTE]
> **`nextlib-media3ext` native FFmpeg binaries**: `io.github.anilbeesetti:nextlib-media3ext` is open-source (GPL-3.0 / LGPL-2.1) and fetched from Maven Central, bundling prebuilt FFmpeg `.so` libraries (`libavcodec.so`, `libavutil.so`, `libswresample.so`, `libswscale.so`, `libmedia3ext.so`). During `fdroiddata` review, maintainers may either allow it from Maven Central or request building the native FFmpeg libraries from source in `srclibs` (similar to *Next Player*).

---

## 3. Ready-to-Use `fdroiddata` Recipe (`metadata/dev.azagra.music.yml`)

```yaml
Categories:
  - Multimedia
License: GPL-3.0-only
AuthorName: Jose L. Azagra
AuthorWebSite: https://github.com/azagramac
SourceCode: https://github.com/azagramac/music-app-android
IssueTracker: https://github.com/azagramac/music-app-android/issues
Changelog: https://github.com/azagramac/music-app-android/blob/master/CHANGELOG.md
Donate: https://www.paypal.com/paypalme/AzagraMac

AutoName: Music

RepoType: git
Repo: https://github.com/azagramac/music-app-android.git
Binaries: https://github.com/azagramac/music-app-android/releases/download/v%v/music-v%v-arm64-v8a-fdroid.apk

Builds:
  - versionName: 2.3.0
    versionCode: 26
    commit: <v2.3.0-commit-sha>
    subdir: app
    gradle:
      - foss
    rm:
      - app/libs/glyph-matrix-sdk-2.0.aar

AutoUpdateMode: Version
UpdateCheckMode: Tags
UpdateCheckData: app/build.gradle.kts|versionCode\s*=\s*(\d+)|app/build.gradle.kts|versionName\s*=.*"([0-9]+\.[0-9]+\.[0-9]+)"
CurrentVersion: 2.3.0
CurrentVersionCode: 25
```

---

## 4. Local Verification Command (Simulating F-Droid)

To verify locally that the `foss` flavor builds cleanly without the proprietary AAR and without `keystore.properties`:

```bash
./gradlew assembleFossRelease --no-daemon
```
