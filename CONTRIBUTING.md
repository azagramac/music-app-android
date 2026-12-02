# Contributing to Music (`dev.azagra.music`)

Thank you for your interest in contributing to **Music**! This project is open source under **GPL-3.0** and focuses on audiophile playback quality, zero-telemetry privacy, and clean Android engineering.

---

## 1. Branching & Workflow

- **`master`**: Stable release branch. Merging into `master` and tagging `vX.Y.Z` triggers a **Latest** signed GitHub Release.
- **`develop`**: Active integration branch. Running the release workflow on `develop` produces signed **Pre-release** testing APKs.
- **Feature / Fix branches**: Branch off `develop` (e.g. `feat/coil3-migration`, `fix/jellyfin-sync`) and open a Pull Request targeting **`develop`**.

---

## 2. Commit Conventions

This repository uses **[Conventional Commits](https://www.conventionalcommits.org/)** (used directly to generate GitHub Release notes):

```text
<type>(<scope>): <short imperative summary>
```

Common types:
- `feat`: New user-facing feature
- `fix`: Bug fix
- `perf`: Performance or battery improvement
- `refactor`: Code restructuring without behavior change
- `security`: Security hardening or vault/network policy improvement
- `build` / `ci`: Gradle, SDK, dependencies, or GitHub Actions changes
- `docs`: Documentation and Fastlane changelog updates
- `test`: Unit or instrumented tests

---

## 3. Code & Architecture Guidelines

Please follow these project standards in all PRs:

1. **No `!!` non-null assertions**: Use safe calls (`?.`), local `val` captures, `requireNotNull(...)`, or `Result.getOrElse`.
2. **No silent empty `catch` blocks**: Use `runSafeCatching`, `runSafeOrNull`, `runSafeOrDefault`, or `runSafeUnit` from [`dev.azagra.music.core.SafeExecution`](app/src/main/java/dev/azagra/music/core/SafeExecution.kt) so `CancellationException` is never swallowed and failures are logged via `Log.w`.
3. **Lifecycle-aware Compose state**: Always use `collectAsStateWithLifecycle()` instead of `collectAsState()`.
4. **Domain-scoped settings**: Add new preferences to the appropriate store under `dev.azagra.music.settings/` (`AudioSettingsStore`, `AppearanceSettingsStore`, `LibrarySettingsStore`, `WidgetSettingsStore`, or `ScrobbleSettingsStore`) rather than bloating `SettingsManager`.
5. **Privacy & audio integrity**: Never add analytics, crash trackers, or ads, and never degrade bit-perfect/32-bit float audio paths or break Nothing Glyph support.

---

## 4. Verification Before Opening a PR

See [`docs/BUILDING.md`](docs/BUILDING.md) for SDK/JDK setup. Before submitting a PR:

```bash
# 1. Run JVM unit tests (all suites must pass)
./gradlew testDebugUnitTest

# 2. Run Android Lint static analysis
./gradlew :app:lintRelease --no-daemon

# 3. Verify release build (with R8 minification)
./gradlew assembleRelease --no-daemon
```

- Add or update unit tests under `app/src/test/` for any new logic (DSP, providers, security, settings, parsers).
- Update relevant documentation under `docs/` if your change alters architecture, audio routing, security, or integrations.

---

## 5. Community & Governance

All contributors are expected to abide by the [Code of Conduct](.github/CODE_OF_CONDUCT.md). For security vulnerabilities, **do not open a public issue** — follow [Security Policy](.github/SECURITY.md).
