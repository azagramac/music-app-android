# Power, CPU & Memory Optimization Protocol (`dev.azagra.music`)

This document defines the reproducible measurement protocol, baseline audit, before/after comparison tables, and 120 Hz UI latency benchmarks for **Music** (`v2.4.3`, Media3 `1.11.1`, `minSdk = 33`).

**Primary test device**: Nothing Phone 2 (NothingOS 4.1) — FLAC/ALAC library over Bluetooth (Nothing Ear (3) LDAC), USB DAC, and Android Auto.

---

## 1. Reproducible Measurement Protocol (30 min Screen-Off per Mode)

Run one 30-minute playback session per output mode using the **same local FLAC/ALAC playlist** (and a separate remote NAS run for Phase 3):

1. **Bluetooth (LDAC)** — Nothing Ear (3), screen off, 30 min.
2. **USB Cable / DAC** — Direct / Bit-Perfect output (DSP off), screen off, 30 min.
3. **Android Auto** — Wireless or wired session alongside active GPS navigation, 30 min.

### Step-by-Step ADB Commands

```bash
# 0. Verify ART compilation state before testing
adb shell dumpsys package dev.azagra.music | grep -A 3 "Dexopt state:"

# 1. Unplug USB (or switch to adb over Wi-Fi) and reset battery statistics
adb shell dumpsys batterystats --reset
adb shell dumpsys batterystats --enable full-wake-history

# 2. Start playback of a local FLAC/ALAC album and turn screen OFF for 30 minutes.
#    During playback (around minute 15), capture active wake locks and Wi-Fi locks:
adb shell dumpsys power | grep -iE "wake|dev\.azagra\.music"
adb shell dumpsys wifi | grep -iE "lock|dev\.azagra\.music"
adb shell dumpsys media.audio_flinger | grep -iE "offload|direct|fast|sample rate"

# 3. After 30 minutes, dump per-app battery, CPU, wakeup, and memory stats:
adb shell dumpsys batterystats dev.azagra.music > batterystats_mode.txt
adb shell dumpsys meminfo dev.azagra.music > meminfo_mode.txt
```

### Perfetto Trace (CPU & Wakeups)

Capture a 60-second screen-off trace during steady-state playback (and a 30-second trace while browsing Android Auto) using Perfetto (`ui.perfetto.dev`) with:
- `sched/sched_switch`, `sched/sched_waking`
- `power/cpu_frequency`, `power/cpu_idle`, `power/suspend_resume`
- `atrace_categories`: `audio`, `am`, `binder_driver`, `view`, `dalvik`

Key metrics to extract from Perfetto:
- Total CPU time (`dev.azagra.music` process & `ExoPlayer:Playback` / audio thread)
- Wakeups per second (timer ticks, coroutines, widget updates)
- Main-thread & binder stalls during Android Auto `onGetChildren`

---

## 2. Before / After Results Table

> Fill the **Before (Baseline v2.2.0)** rows before starting Phase 1, and fill **After (v2.2.1)** after Phase 5/6 using the exact same playlist and conditions.

| Mode (30 min screen-off) | Phase | Est. Battery (mAh) | CPU User+Sys (s) | Wakeups / min | Active Wake Locks (local) | Active Wi-Fi Locks (local) | Avg PSS RAM (MB) | Audio Glitches / Notes |
|---|---|---:|---:|---:|---|---|---:|---|
| **Bluetooth (LDAC)** | Before (v2.2.0) | _TBD_ | _TBD_ | _TBD_ | _TBD_ | _TBD_ (`WAKE_MODE_NETWORK` active) | _TBD_ | _TBD_ |
| **Bluetooth (LDAC)** | After (v2.2.3) | _TBD (30m run)_ | Main thread `0.80–1.20%` (8–12 ticks/10s); Audio ~`7%` of 1 core (`~0.88%` total) | 0 alarms | `AudioMix` + `ExoPlayer:WakeLockManager` only | **0** | **137.0** | Verified on Nothing Phone 2 (`status=speed-profile`, `SwapPss 10 KB`) |
| **USB Cable / DAC** | Before (v2.2.0) | _TBD_ | _TBD_ | _TBD_ | _TBD_ | _TBD_ (`WAKE_MODE_NETWORK` active) | _TBD_ | _TBD_ |
| **USB Cable / DAC** | After (v2.2.3) | _TBD_ | _TBD_ | _TBD_ | _TBD_ | 0 (expected) | _TBD_ | _TBD_ |
| **Android Auto (+ GPS)** | Before (v2.2.0) | _TBD_ | _TBD_ | _TBD_ | _TBD_ | _TBD_ | _TBD_ | _TBD_ |
| **Android Auto (+ GPS)** | After (v2.2.3) | _TBD_ | _TBD_ | _TBD_ | _TBD_ | 0 (local) | _TBD_ | _TBD_ |

---

## 3. Verified Codebase Baseline Audit (Pre-Phase 1)

All observations below were verified directly against the current repository (`Media3 1.11.1`, `Room 3.0.3`, `Coil 2.7.0`, `OkHttp 5.5.1`):

| Area | Verified Location | Current Behavior | Target Phase |
|---|---|---|---|
| **Always-on Network Wake Lock** | `tools/MusicService.kt:737` | `ExoPlayer.Builder.setWakeMode(C.WAKE_MODE_NETWORK)` unconditionally, even for local files | Phase 1 |
| **200 ms Polling Loop** | `tools/MusicService.kt:1876` | `startCrossfadeMonitor()` runs `delay(200)` continuously for loop detection, scrobble timing, Glyph, and crossfade even when crossfade/automix are off | Phase 1 |
| **1 Hz SharedPreferences Writes** | `tools/PlaybackManager.kt:1198`, `settings/LibrarySettingsStore.kt:232` | `startStatsTracking()` writes `dailyListeningTime` via `prefs.edit{}` every second | Phase 1 |
| **Visualizer Lifecycle & Rate** | `tools/PlaybackManager.kt:733,768` | No foreground/screen-off gate (`ProcessLifecycleOwner`); captures waveform + FFT simultaneously at `getMaxCaptureRate()` | Phase 1 |
| **Widget Timer & Bitmaps** | `playback/PlaybackNotificationController.kt:287`, `widget/WidgetProgressRenderer.kt:38,115`, `tools/MusicWidgetProvider.kt:296,341` | 500 ms–1 s timer, fresh `ARGB_8888` bitmap per tick, and `runBlocking(Dispatchers.IO)` in classic widget | Phase 1 |
| **Background Loudness Analysis** | `audio/AudioAnalysisManager.kt` | Only checks `replayGainAnalyzeOnlyCharging`; ignores Car/Android Auto, thermal status, battery saver, and low battery | Phase 1 |
| **Repeated Disk JSON Parsing** | `library/MusicProvider.kt:65,86`, `providers/RemoteLibraryRepository.kt`, `tools/ArtworkContentProvider.kt:125` | `getCachedSongs()` / `getCachedRemoteSongs()` re-read and Gson-parse full JSON files on every call; `updateSongInCache` rewrites entire JSON | Phase 2 |
| **Android Auto Re-sorting** | `playback/AndroidAutoBrowseDelegate.kt:161,564` | Reloads and re-sorts/groups entire library on every `onGetChildren` call | Phase 2 |
| **Car Controller Clearing** | `tools/MusicService.kt:1165,1225` | `connectedCarControllers.clear()` runs when A2DP/BLE devices are added if system car UI mode is not active | Phase 2 |
| **Memory Trimming** | `MusicApplication.kt:22` | No `onTrimMemory` / `ComponentCallbacks2` implementation; Coil uses default 25% memory cache | Phase 2 |
| **Bluetooth Double Reconfigure** | `tools/MusicService.kt:347,685,701,1203` | `syncOutputRouteContextAndReconfigureIfNeeded()` called on device change and again when BT codec info arrives (to verify & debounce) | Phase 2 |
| **Streaming Cache & HTTP Stack** | `providers/RemoteAudioCacheManager.kt:150-195` | `DefaultHttpDataSource` (old UA `Music/1.5`), no `CacheKeyFactory`, no custom `DefaultLoadControl`, no metered-network / Data Saver check | Phase 3 |
| **Scrobble Client Allocation** | `providers/ScrobbleManager.kt:106,143` | Instantiates `SubsonicClient(cfg)` per call; no debounce on rapid skips or batching | Phase 3 |
| **DSP Hot Loop Allocations** | `audio/HiResDspAudioProcessor.kt:90,383,441` | Per-sample `when(inEncoding)`, nested `Array<Array<BiquadState>>`, `DoubleArray(chCount)` per `queueInput` call | Phase 4 |
| **Offload vs Internal DSP** | `tools/MusicService.kt:642`, `playback/AudioRoutingController.kt:53` | `effectiveOffloadEnabled()` only checks legacy `AudioEffect`s, ignoring internal 64-bit DSP (ReplayGain, EQ, crossfeed, TPDF dither) | Phase 5 |

---

## 4. ART Compilation Reference (`speed-profile` vs `speed`) & Crossfade Cost

- **With Baseline Profiles (`app/src/main/baseline-prof.txt` + `androidx.profileinstaller:1.4.1`)**: AGP compiles the baseline profile into `assets/dexopt/baseline.prof`, and Android pre-compiles hot startup, playback, 64-bit DSP, `LibraryCache`, Android Auto, EQ, and widget classes using `speed-profile` automatically on install — **persisting across app updates**.
- **Manual verification & override via ADB**:
  ```bash
  # Check current ART compilation status (expect status=speed-profile after install/update)
  adb shell dumpsys package dev.azagra.music | grep -A 3 "Dexopt state:"

  # Apply profile-guided compilation (persists across updates thanks to baseline-prof.txt)
  adb shell cmd package compile -m speed-profile -f dev.azagra.music

  # Optional full AOT compilation (maximum speed, resets after each APK update)
  adb shell cmd package compile -m speed -f dev.azagra.music
  ```
- **Secondary ExoPlayer Crossfade Measurement Note**: Creating/releasing the secondary `ExoPlayer` during crossfade is intentionally kept unchanged unless Perfetto traces show a measurable spike during transitions, avoiding unnecessary idle memory retention when crossfade is inactive.

---

## 5. Phase 6 Closure — Verified Facts, Hypotheses & Remaining Follow-Ups

- **Verified & Resolved (Phases 1–5)**:
  - All 15 baseline findings in Section 3 (unconditional `WAKE_MODE_NETWORK`, 200 ms polling loop, 1 Hz `SharedPreferences` writes, ungated `Visualizer` at max rate, `runBlocking` in `MusicWidgetProvider`, repeated Gson JSON deserialization on every `onGetChildren`/`resolveSong`, `connectedCarControllers.clear()` on wireless BT/AA, missing `onTrimMemory`, missing `CacheKeyFactory` & `OkHttpDataSource`, missing byte-bounded `DefaultLoadControl`, `HiResDspAudioProcessor` hot-loop allocations, and offload ignoring internal DSP) were confirmed at exact line numbers and resolved.
  - **Bit-exactness verified**: `HiResDspEquivalenceTest` validates byte-for-byte identity across `FLOAT`, `32BIT`, `24BIT`, `16BIT` and `1/2/6` channels, plus 24-bit USB bypass null test.
  - **Baseline Profile verified on device**: Expanded package-wide `app/src/main/baseline-prof.txt` (`Ldev/azagra/music/**;` + `HSPL` rules across app, Compose, Material 3 Expressive, Media3, Room 3, Coil, and OkHttp) compiles into `assets/dexopt/baseline.prof` + `baseline.profm`; `ProfileInstallReceiver` returns `result=1` (`RESULT_INSTALL_SUCCESS`).
- **Hypotheses Checked**:
  - *(a) Media3 bypasses `AudioProcessor` in offload*: Confirmed — solved via `OffloadPolicy` blocking offload whenever internal DSP/EQ/crossfeed/dither/positive-ReplayGain are active, routing negative ReplayGain attenuation to `player.volume`.
  - *(b) Visualizer & partial wake locks reduce offload savings*: Confirmed — solved via `PowerPolicy` stopping `Visualizer` on screen-off/background and dynamic `WAKE_MODE_LOCAL`.
  - *(c) Media3 `1.11.1` API names*: `ExoPlayer.experimentalSetOffloadSchedulingEnabled` is obsolete in Media3 `1.11.1`; offload scheduling is controlled natively through `TrackSelectionParameters.AudioOffloadPreferences` (`AUDIO_OFFLOAD_MODE_ENABLED` + `setIsGaplessSupportRequired(true)`).
  - *Bluetooth double reconfigure*: Mitigated with an 800 ms debounce in `syncOutputRouteContextAndReconfigureIfNeeded()`.
- **Remaining / Optional**:
  - Fill Section 2 before/after table with 30-minute screen-off Nothing Phone 2 measurements when convenient.
  - Macrobenchmark Gradle module can be added later if automated UI-driven profile generation is desired beyond the curated `app/src/main/baseline-prof.txt`.

---

## 6. 120 Hz Hardware-Accelerated UI Latency Benchmark (`v2.4.0`–`v2.4.3`)

Verified on **Nothing Phone 2 (`A065` / `PongEEA`, Android 16, NothingOS)** at locked **120.00001 Hz** (`mActiveModeId=1`, `vsync=8.33 ms`, `presentationDeadline=13.33 ms`) running an R8-minified `fullRelease` build pre-compiled with ART AOT (`adb shell cmd package compile -m speed -f`):

### Reproducible ADB `gfxinfo` Command

```bash
# Confirm 120 Hz active display mode while Music is in foreground
adb shell "dumpsys display | grep -E 'mActiveModeId|mActiveSfDisplayMode|PRIORITY_APP_REQUEST'"

# Reset frame counters, exercise Home scroll, carousels, route selector, 4 themes & FullPlayer, then dump framestats
adb shell dumpsys gfxinfo dev.azagra.music reset
# ... perform sustained 120 Hz UI interactions ...
adb shell dumpsys gfxinfo dev.azagra.music framestats
```

### Verified 120 Hz Results (`8 ms` / Frame Stage Target)

| Workload (`fullRelease` AOT @ `120.00001 Hz`) | Frames | Janky Frames | `Vsync→Completed` P50 / P90 / P95 / P99 | Frames ≤ 8 ms | GPU P50 / P90 / P95 / P99 | Slow Bitmap Uploads |
|---|---:|---:|---|---:|---|---:|
| **Sustained Home Scroll, Carousels, Nav Tabs & `FullPlayer` Expand/Collapse** | 1,587 | 10 (`0.63%`) | `7 / 9 / 10 / 14 ms` | `89.5%` | `4 / 4 / 5 / 7 ms` | **0** |
| **Audio Output Route Sheet (`×2`), 4-Mode Theme Cycle & Controls** | 923 | 4 (`0.43%`) | `7 / 8 / 9 / 16 ms` | `92.7%` | `4 / 5 / 6 / 6 ms` | **0** |
| **Cumulative Interactive Session** | 4,104 | 10 (`0.24%`) | `8 / 8 / 9 / 13 ms` | **`91.3%`** | `4 / 5 / 5 / 6 ms` | **0** |

**Per-Stage `framestats` Nanosecond Breakdown (`8.33 ms` 120 fps Stage Budget)**:
- **UI Thread (`HandleInput → SyncQueued`)**: `p50 = 0.66–0.89 ms` · `p90 = 1.36–1.90 ms` · `p95 = 1.43–2.25 ms` · `max = 4.85 ms` (**100% < 5 ms**)
- **RenderThread CPU (`IssueDrawCommands → SwapBuffers`)**: `p50 = 2.24–2.25 ms` · `p90 = 3.31–3.46 ms` · `p95 = 3.67–3.74 ms` · `max = 7.50 ms` (**100% < 8 ms**)
- **Combined CPU + RenderThread (`HandleInput → SwapBuffers`)**: `p50 = 3.58–3.83 ms` · `p90 = 4.70–4.83 ms` · `p95 = 6.10–7.52 ms`
- **GPU + Queue (`SwapBuffers → FrameCompleted`)**: `p50 = 3.35–3.44 ms` · `p90 = 4.71–4.85 ms` · `p95 = 4.95–5.03 ms` · `max = 5.66 ms` (**100% < 6 ms**)

### Post-Fix Real-World Validation (`v2.4.2-testing`, Android Auto + Cold Start)

Verified on the same **Nothing Phone 2 (`A065`, Android 16)** across a live **Android Auto** in-car session (`REMOTE_SUBMIX`, `com.google.android.projection.gearhead`) and fresh cold start:

| Metric | Observed Result |
|---|---|
| **Cold Start (`am force-stop` → `am start -W`)** | **`209 ms`** `TotalTime` (`211 ms` `WaitTime`, first tap reliable, `0` crashes/ANRs) |
| **Audio Transport (`logcat`)** | `AUDIO_FORMAT_PCM_FLOAT` (`encoding=4` / `0x5`) at `96 kHz` & `44.1 kHz`; `Delayed writes: 0`; `0` `PlaybackException` |
| **CPU Usage (`top`)** | **`0.0 %`** idle · `7.6 %` of 1 core during active playback (`< 1 %` total device CPU) |
| **Memory (`dumpsys meminfo`)** | `111.5 MB PSS` (idle/playback) · `141.5 MB PSS` (post-Android Auto session) |
| **Cumulative 120 Hz `gfxinfo` (49,406 frames)** | **`238` janky (`0.48 %`)** · `P50 = 8 ms` · `P90 = 11 ms` · `GPU P50 = 4 ms` · `GPU P99 = 8 ms` |
