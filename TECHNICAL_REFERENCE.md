# Technical Documentation Index

The monolithic technical reference has been split into dedicated, topic-focused guides under [`docs/`](docs/):

- **[Architecture (`docs/ARCHITECTURE.md`)](docs/ARCHITECTURE.md)** — Package layout (112 Kotlin files), playback & state flow, Room 3 schema, domain settings stores, manifest components, and dependencies.
- **[Audio Engine (`docs/AUDIO-ENGINE.md`)](docs/AUDIO-ENGINE.md)** — Media3 ExoPlayer `1.11.1`, NextLib FFmpeg decoders, 64-bit Float DSP, Direct Bit-Perfect USB output, Signal Path, and Bluetooth A2DP telemetry.
- **[Security & Privacy (`docs/SECURITY.md`)](docs/SECURITY.md)** — AES-256-GCM Credential Vault, Android Keystore auto-unlock, BiometricPrompt sensitive-action gate, `CleartextGuardInterceptor`, permissions, and attack-surface hardening.
- **[Integrations (`docs/INTEGRATIONS.md`)](docs/INTEGRATIONS.md)** — Subsonic/Navidrome, Jellyfin, Ampache, `SimpleCache`, Scrobbling, Android Auto, and Nothing Phone Glyph Interface.
- **[Quality Assurance (`docs/QUALITY-ASSURANCE.md`)](docs/QUALITY-ASSURANCE.md)** — Android Lint CI, 47 JVM unit tests (12 suites), `SafeExecution` error policy, and CI/CD release pipeline.
- **[Building (`docs/BUILDING.md`)](docs/BUILDING.md)** — JDK 21 & Android SDK `37.1` setup, `keystore.properties`, Gradle commands, offline changelogs, and CI secrets.
