# Security Policy

## Supported Versions

We release patches and security fixes for the latest version of Music. Please ensure you are running the most up-to-date release before reporting a vulnerability.

| Version | Supported          |
| ------- | ------------------ |
| Latest  | :white_check_mark: |
| < Latest| :x:                |

---

## Reporting a Vulnerability

We take the security and privacy of Music seriously. Local music playback operates 100% offline with zero telemetry, trackers, or analytics. Network permissions are used strictly for optional user-configured remote servers (Subsonic/Navidrome, Jellyfin, Ampache) and scrobbling (ListenBrainz, Last.fm), alongside local intent handling, FFmpeg/audio decoding, and local storage safety. For full technical details on the AES-256-GCM Credential Vault, Android Keystore integration, network transport policy, and attack-surface hardening, see [`docs/SECURITY.md`](../docs/SECURITY.md).

If you discover a security vulnerability or potential exploit, please follow these guidelines:

1. **Do not disclose publicly**: Please refrain from opening a public GitHub issue, discussion, or PR detailing the security flaw until it has been reviewed and addressed.
2. **Contact method**: 
   - Use GitHub's private vulnerability reporting feature via the [Security Advisories](https://github.com/security/advisories) tab.
   - Or contact the maintainer directly via GitHub profile details.
3. **Include details**: Provide a clear description, reproducible steps, proof-of-concept (PoC) if applicable, and the affected device/Android OS version.

---

## Response Process

- **Acknowledgment**: You can expect an initial response within 48 to 72 hours.
- **Assessment**: We will verify the vulnerability and determine the severity.
- **Resolution**: Once patched, an update will be released with appropriate credits in the changelog (unless you prefer anonymity).
