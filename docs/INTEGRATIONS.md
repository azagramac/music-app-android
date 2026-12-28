# Integrations & External Services

Music is 100% offline by default, with optional native integrations for self-hosted lossless streaming servers, scrobbling services, Android Auto, and Nothing Phone hardware.

---

## 1. Self-Hosted Music Servers (`dev.azagra.music.providers`)

All remote clients share a single connection pool (`SharedHttpClient` backed by **OkHttp `5.5.1`** + `CleartextGuardInterceptor`), request **raw lossless audio (`format=raw` / direct stream)** by default, and store credentials via `ProvidersManager` (optionally AES-256-GCM encrypted in `CredentialVault` with transparent Android Keystore cold-start unlock).

### 1.1 Subsonic & Navidrome (`SubsonicClient.kt`)
- **Authentication**: OpenSubsonic token + random salt (`t` + `s`, MD5) by default; legacy plaintext password auth is disabled unless explicitly confirmed by the user.
- **Fast Catalog Sync**:
  - Uses `getScanStatus.view` for incremental change detection (skips full re-sync when server track count & scan state are unchanged).
  - Paginates via `search3.view` (`500` tracks per page) instead of N+1 per-album requests, falling back to bounded concurrent album fetching (`Semaphore(6)`) on servers where `search3` returns empty results.
- **Streaming & Artwork**: Raw uncompressed/lossless streams (`stream.view?format=raw`) and cover art (`getCoverArt.view`).
- **Two-Way Sync**: Supports `scrobble.view` (Now Playing + submission) and two-way favorite syncing (`star.view` / `unstar.view`).

### 1.2 Jellyfin (`JellyfinClient.kt`)
- **Authentication**: Token-based authentication (`Users/AuthenticateByName`) with cached access token (`X-Emby-Authorization` / `Authorization: MediaBrowser`) and automatic re-authentication on token expiry.
- **Catalog & Streaming**: Fetches audio library items, streams direct lossless files (`Audio/<id>/universal` / `stream?static=true`), and loads server cover art.
- **Encrypted Vault Compatibility**: Thanks to `CredentialVault`'s transparent Android Keystore runtime key (`music_vault_auto_key`), Jellyfin authenticates cleanly on cold start and in Android Auto with zero `401` errors while still requiring biometric/password auth to edit server settings.

### 1.3 Ampache (`AmpacheClient.kt`)
- Handshake token authentication, catalog synchronization, and direct audio streaming.

### 1.4 Smart Offline Cache (`RemoteAudioCacheManager.kt`)
- Backed by Media3 **`SimpleCache`** with configurable LRU size limits (**Off**, **512 MB**, **1 GB**, **2 GB** default, **5 GB**).
- Prefetches the next track in the queue for gapless remote playback even over intermittent mobile networks.

---

## 2. Scrobbling (`ScrobbleManager.kt` + `ScrobbleSettingsStore.kt`)

`ScrobbleManager` dispatches both **Now Playing** updates and **completed-track scrobbles** (triggered once playback crosses 50% of track duration or 4 minutes, per standard scrobbling rules) to any enabled target:

| Target | Capabilities | Secret Protection |
|---|---|---|
| **Subsonic / Navidrome** | `scrobble.view` + two-way `star`/`unstar` favorites | Uses server credentials in `CredentialVault` |
| **ListenBrainz** | Real-time `playing_now` and `single` listen submissions | User token encrypted via `CredentialVault` |
| **Last.fm** | `track.updateNowPlaying` & `track.scrobble` (MD5 signed API calls) | API Secret & Session Key encrypted via `CredentialVault` |
| **Android Broadcasts** | Standard `com.android.music.metachanged` / `playstatechanged` intents for external scrobblers (e.g., Pano Scrobbler) | No credentials stored |

---

## 3. Android Auto & Car Mode (`MusicService.kt` + `ArtworkContentProvider.kt`)

- **Full Browse Tree (`MediaLibraryService`)**: Exposes **Recents, Songs, Albums, Artists, Genres, Folders, Favorites, Playlists, Remote Servers, and Search** to the car head unit.
- **Dedicated Artwork Provider (`ArtworkContentProvider.kt`)**:
  - Exported read-only provider at `content://dev.azagra.music.artwork/song/<id>`.
  - Delivers embedded tags, MediaStore artwork, folder covers, and remote server covers through a bounded `384×384` JPEG disk cache.
- **Car-Only Hi-Res Metadata Badges**: Injects detailed quality tags (`HI-RES FLAC 24/96`, `HI-FI FLAC 16/44.1`, `HI-RES DSD64`) exclusively in Android Auto metadata so phone UI and scrobbling remain clean.
- **Bilingual Voice Search**: Normalizes Spanish and English voice queries (e.g. `"pon..."`, `"reproduce..."`, `"play..."`) before matching local and remote tracks.
- **Auto-Resume, Live Route Indicator & Safe Car Routing**:
  - Configurable **Auto-Resume delay (`0–5 s`)** upon Bluetooth or Android Auto connection.
  - Dynamic **`AudioOutputRouteButton`** in `TopAppBar` and `FullPlayer` automatically switches to a **car with audio waves** icon when Android Auto is active (or Bluetooth / Headphones-DAC / Speaker) and opens `AudioOutputSelectorSheet` without interrupting playback.
  - Automatically skips exclusive USB Bit-Perfect mixer locks and BS2B headphone crossfeed while connected to Android Auto, and optionally switches hands-free to the *Android Auto* EQ profile.

---

## 4. Nothing Phone Flip-to-Glyph (`NothingGlyphController.kt`)

Integrates Nothing's official hardware SDK (`glyph-matrix-sdk-2.0.aar` in the `full` flavor; zero-dependency no-op stub in `foss`), disabled by default in **Audio Settings**:

- **Supported Hardware**: Nothing Phone (2) (`22111` / `A065`) and compatible Nothing models (`20111`, `23111`, `23113`, `24111`) on Android 13–16 (`NothingOS 4.1` verified). Automatically hidden from Settings and Settings Search on non-Nothing devices.
- **Flip-to-Glyph Track-Change Pulse**: Emits a brief one-shot Channel C LED pulse on track change only when the phone is resting face-down (one-shot gravity/accelerometer check with zero continuous background sensor drain).
- **Battery & Car Mode Guards**: Automatically suppressed during **Android Auto** sessions, in **Battery Saver** mode, or when battery level is below **20%**, calling `gm.turnOff()` and `gm.closeSession()` cleanly.
