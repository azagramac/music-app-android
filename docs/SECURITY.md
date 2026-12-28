# Security & Privacy Architecture

This document covers the security design, cryptographic primitives, Android Keystore integration, network transport policy, permission model, and attack-surface hardening of **Music** (`dev.azagra.music`).

For vulnerability reporting and disclosure timelines, see [`.github/SECURITY.md`](../.github/SECURITY.md).

---

## 1. Privacy Principles

- **Zero Trackers, Zero Analytics, Zero Ads**: No third-party analytics SDKs, crash telemetry reporters, or advertising libraries are included.
- **100% Offline Local Playback & On-Device AI**: Local library scanning, playback, and habit-based mixes (`MusicAiEngine`) execute exclusively on-device with zero cloud accounts.
- **User-Controlled Network Access**: `INTERNET` is used only when the user explicitly configures self-hosted servers (Subsonic / Navidrome, Jellyfin, Ampache), remote streams, or scrobbling (ListenBrainz, Last.fm).
- **Backup Exclusion of Secrets**: Both `backup_rules.xml` and `data_extraction_rules.xml` explicitly exclude `music_providers.xml`, `music_vault.xml`, and sensitive scrobbling preferences from Android Auto Backup and device-to-device transfers.

---

## 2. Credential Vault (`dev.azagra.music.security`)

Music provides an optional **Credential Encryption Vault** in **Settings → Privacy** that protects all remote server passwords/tokens (`ProvidersManager`) and scrobbling secrets (`ScrobbleSettingsStore`: ListenBrainz token, Last.fm API secret & session key).

### 2.1 Cryptographic Primitives (`CredentialCrypto.kt`)
- **Data Encryption Key (DEK)**: Random 256-bit AES key generated per vault via `SecureRandom`.
- **Cipher**: **AES-256-GCM** (`AES/GCM/NoPadding`) with random 96-bit IVs, 128-bit authentication tags, and per-field Associated Authenticated Data (**AAD**, e.g. `provider_<id>_password`, `listenbrainz_token`) to prevent ciphertext swapping across fields.
- **Master Password KDF**: **PBKDF2-HMAC-SHA256** (`210,000` iterations, random 128-bit salt) derives the Key Encryption Key (KEK) that wraps the DEK (`wrapped_dek_password`).
- **Base64 Encoding**: Pure-Kotlin RFC 4648 Base64 codec (no platform dependency issues in JVM unit tests).

### 2.2 Transparent Keystore Runtime Unlock + Sensitive-Action Gate (`CredentialVault.kt`)

To prevent cold-start HTTP `401` errors on remote providers (Jellyfin / Subsonic / Ampache) and preserve unattended **Android Auto** playback while keeping credentials encrypted at rest:

```mermaid
flowchart LR
    Disk["Encrypted SharedPreferences (AES-256-GCM ciphertext)"]
    KSAuto["Android Keystore: music_vault_auto_key (Hardware-backed, runtime unwrap)"]
    KSBio["Android Keystore: music_vault_biometric_key (BIOMETRIC_STRONG + CryptoObject)"]
    KDF["Master Password (PBKDF2-HMAC-SHA256)"]
    RAM["Active 256-bit DEK in RAM"]
    Gate["isSensitiveVerifiedFlow (false on cold start)"]

    KSAuto -->|Cold start / Android Auto| RAM
    RAM -->|Decrypts playback & sync| Disk
    KSBio -->|BiometricPrompt| Gate
    KDF -->|Password verify| Gate
    Gate -->|Unlocks server edits, scrobble secrets, security & backups| Disk
```

1. **At Rest**: Secrets on disk are always AES-256-GCM encrypted.
2. **Runtime Playback & Android Auto (`music_vault_auto_key`)**: When encryption is enabled, the 256-bit DEK is also wrapped with a hardware-backed Android Keystore AES-256-GCM key (`setUserAuthenticationRequired(false)`). On cold start, `CredentialVault` transparently unwraps the DEK in memory so Jellyfin/Subsonic/Ampache streaming, library sync, scrobbling, and Android Auto work immediately without `401` errors.
3. **Sensitive UI Actions (`isSensitiveVerifiedFlow` / `needsSensitiveAuth`)**: Starts `false` on every cold start when encryption is enabled. Explicit **BiometricPrompt (`BIOMETRIC_STRONG` + `CryptoObject`)** or **Master Password** authentication is required before:
   - Adding, editing, or deleting remote servers (`ProvidersActivity`)
   - Viewing or modifying ListenBrainz / Last.fm credentials (`AudioSettingsActivity`)
   - Managing or disabling vault encryption (`SettingsActivity`)
   - Exporting or importing playlist backups (`SettingsActivity`)
4. **Biometric Invalidation Handling**: `music_vault_biometric_key` sets `setInvalidatedByBiometricEnrollment(true)`. If new fingerprints are enrolled on the device, `KeyPermanentlyInvalidatedException` is caught gracefully, biometric unlock is disabled, and the user falls back to their Master Password without losing encrypted data.

---

## 3. Network Transport Security (`NetworkSecurityHelper.kt`)

- **`CleartextGuardInterceptor`** is attached to the shared `OkHttpClient` (`SharedHttpClient`) and enforced uniformly across remote clients, scrobblers, **Media3 ExoPlayer** (`MusicService`), **Coil** (`MusicApplication`), and **`ArtworkContentProvider`**.
- **Policy**:
  - **HTTPS**: Always allowed.
  - **Local / Private Cleartext HTTP**: Allowed for RFC 1918 LAN (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`), Tailscale CGNAT (`100.64.0.0/10`), loopback (`localhost` / `127.0.0.1`), and `.local` / `.lan` / `.home` / `.internal` hostnames (typical self-hosted NAS deployments), with an in-UI warning banner.
  - **Public Cleartext HTTP**: **Hard-blocked** both in UI validation (`ProvidersActivity`) and at the OkHttp interceptor layer.
- **Subsonic Legacy Auth**: Token+salt auth (`t` + `s`) is used by default; enabling legacy plaintext password mode requires explicit user confirmation.

---

## 4. Permissions Model (`minSdk = 33`, Android 13+)

| Permission | Purpose | Scope / Optionality |
|---|---|---|
| `READ_MEDIA_AUDIO` | Scan local audio library | Required for local playback |
| `POST_NOTIFICATIONS` | Foreground media playback notification | Runtime optional (Android 13+) |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Background audio service lifecycle | System |
| `INTERNET` / `ACCESS_NETWORK_STATE` | Self-hosted servers & scrobbling | Used only when configured |
| `BLUETOOTH_CONNECT` | Live A2DP codec telemetry (`BluetoothAudioInspector`) & auto-resume | Runtime optional |
| `RECORD_AUDIO` | Audio session `Visualizer` waveform/FFT | Runtime optional (only if visualizer enabled) |
| `WAKE_LOCK` | Used internally by ExoPlayer (`WAKE_MODE_LOCAL` for local files; `WAKE_MODE_NETWORK` only for remote streams) | Managed automatically by Media3 |
| `VIBRATE` | Optional haptic feedback | User-toggleable |
| `USE_BIOMETRIC` | `BiometricPrompt` for `CredentialVault` | Used only when vault + biometrics enabled |
| `REQUEST_INSTALL_PACKAGES` | Opt-in in-app APK installation from GitHub Releases (`AppUpdateManager`) | `full` flavor only (excluded from `foss` / F-Droid manifest) |

Legacy pre-Android 13 storage permissions (`READ_EXTERNAL_STORAGE`) were removed when `minSdk` was raised to `33`.

---

## 5. Attack Surface & Exported Components Hardening

- **`MusicService.onConnect()` & `onBind()`**: Validates incoming `MediaSession.ControllerInfo` callers, restricting library browse/control access to trusted system UI, Android Auto / Bluetooth media controllers, and the app itself; restricts local `MusicBinder` IPC strictly to same-UID callers.
- **Secure Compose Inputs**: Password fields in provider and security dialogs use Material 3 `OutlinedSecureTextField`.
- **`ArtworkContentProvider` (`dev.azagra.music.artwork`)**: Exported read-only (`grantUriPermissions` not writable) strictly for Android Auto artwork loading; validates URI path structure (`/song/<numericId>`) and caller access before serving bounded `384×384` JPEG cache files.
- **Release Signing Fail-Fast**: `app/build.gradle.kts` fails the release build if signing configuration is missing in CI, and `.github/workflows/release.yml` verifies every release APK with `apksigner verify --print-certs` and publishes SHA-256 checksums.
- **Automated Verification**: `CredentialSecurityTest.kt` verifies AES-256-GCM + PBKDF2 round-trips, wrong-password/AAD tag rejection, and `NetworkSecurityHelper` cleartext rules on every build.
