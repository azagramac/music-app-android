# Audio Engine & DSP Architecture

This document is the technical reference for the audiophile playback pipeline, FFmpeg decoding, 64-bit Double internal DSP, adaptive dithering, BS.1770-4 loudness normalization, real quality inspection, Direct Bit-Perfect USB output, smart hardware offload, and Bluetooth A2DP telemetry in **Music** (`dev.azagra.music`, `v2.4.2`).

---

## 1. End-to-End Audio Signal Pipeline

```mermaid
flowchart LR
    Source["Source: Local File / .cue Clip / SimpleCache (StableKey) / OkHttp HTTP/2 Stream"]
    Decoder["MusicRenderersFactory (MediaCodec + NextLib FFmpeg + MIDI)"]
    DSP["HiResDspAudioProcessor (64-bit Double: ReplayGain Ramp → Lossy Headroom → 10-Band EQ → Auto-Preamp → tanh Limiter → BS2B Crossfeed → Adaptive 16-bit TPDF Dither)"]
    Bal["BalanceAudioProcessor (PCM 16/24/32 & Float32 Stereo Balance)"]
    Sink["DirectOutputAudioSink (Float32 / MIXER_BEHAVIOR_BIT_PERFECT / Smart Offload)"]
    FX["Legacy Session AudioFX (Only when enabled: LoudnessEnhancer, Reverb, Dynamics, 5-Band EQ)"]
    Out["Hardware Output (USB DAC / Wired / Bluetooth LDAC-A2DP / Android Auto / Speaker)"]

    Source --> Decoder --> DSP --> Bal --> Sink --> FX --> Out
```

### Core Signal Guarantees
- **Bit-Perfect Preservation**: When internal DSP (EQ, Crossfeed, ReplayGain) and legacy Android `AudioEffect`s are off on a direct/USB route, `OutputDepthPolicy` selects `BYPASS_BIT_PERFECT` and both `HiResDspAudioProcessor` and `BalanceAudioProcessor` (when centered) return `AudioFormat.NOT_SET` for a zero-copy, bit-identical pass-through.
- **Pure Stereo Enforcement**: Sets `C.SPATIALIZATION_BEHAVIOR_NEVER` whenever in-app spatial audio is disabled, preventing Android 15/16 system spatializers from coloring stereo mixes.
- **Zero-Allocation Hot Path**: All 64-bit DSP math runs on pre-allocated flat `DoubleArray` buffers (`FlatBiquadBank`) with no per-buffer heap allocations and bit-for-bit verified equivalence (`HiResDspEquivalenceTest`).

---

## 2. Media3 ExoPlayer Core, Buffering & Power Management

### 2.1 Dual-Player Engine (`MusicService.kt` + `MusicRenderersFactory.kt`)
- **Engine**: Dual **AndroidX Media3 ExoPlayer `1.11.1`** instances providing sample-accurate **true gapless playback**, configurable **crossfade / automix** ramps (with independent per-player ReplayGain), and **Skip Silence**.
- **Decoding (`MusicRenderersFactory.kt`)**: Extends `DefaultRenderersFactory` (`EXTENSION_RENDERER_MODE_ON`) bundling `arm64-v8a` **NextLib FFmpeg (`nextlib-media3ext 1.11.1-0.16.0`)** and `media3-exoplayer-midi`.
- **Format Inspection & Quality Classification**:
  - `AudioCodecInspector.kt` reads file headers/containers (distinguishing **ALAC** vs **AAC** inside `.m4a` and detecting DSD rates).
  - `AudioQualityTier.kt` is the single unified classifier (`HI_RES`, `HI_FI`, `HQ`, `NONE`) shared across local scanning, URI resolution, remote providers, player badges, and Audio Details, supporting **Strict** (default: ≥ 48 kHz & ≥ 24-bit, ≥ 88.2 kHz, DSD, or ≥ 2,304 kbps) and **Catalog** (any ≥ 24-bit lossless, e.g. 24-bit / 44.1 kHz FLAC) Hi-Res criteria.

### 2.2 Supported Audio Formats

| Category | Formats / Extensions | Decoder Path |
|---|---|---|
| **Lossless & Hi-Res** | `FLAC` (up to 32-bit / 192 kHz+), `ALAC` (`.alac`, `.m4a`), `WAV` (PCM 16/24/32-bit & Float), `AIFF`, `DSD` (`.dsf`, `.dff`), `APE` (Monkey's Audio), `WavPack` (`.wv`), `Dolby TrueHD` | MediaCodec / Raw PCM / NextLib FFmpeg |
| **Lossy & Surround** | `MP3`, `AAC` (LC/HE), `Opus`, `Ogg Vorbis`, `WMA`, `AC-3`, `E-AC-3`, `DTS` | MediaCodec / NextLib FFmpeg |
| **Synthesizer & Cue** | `MIDI` (`.mid`, `.midi`), single-file `.cue` images (`FLAC`/`WAV`/`APE`/`WV` + `.cue` via `ClippingConfiguration`) | `media3-exoplayer-midi` / `CueSheetParser` |
| **Streaming** | `HTTP`/`HTTPS`, `HLS` (`.m3u8`), `SmoothStreaming`, `RTSP`, Subsonic/Navidrome (`format=raw`), Jellyfin, Ampache | `OkHttpDataSource` (HTTP/2) + `SimpleCache` |

### 2.3 Buffering, Wake Locks & Smart Hardware Offload
- **Dynamic Wake Mode**: Uses `C.WAKE_MODE_LOCAL` for local files and `C.WAKE_MODE_NETWORK` strictly for HTTP/HTTPS/RTSP streams — resulting in **0 Wi-Fi locks** during local playback.
- **RAM-Bounded Buffering (`AdaptiveLoadControlFactory.kt`)**: Byte-bounded `DefaultLoadControl` (`16 MB` local; `24 / 48 / 64 MB` remote/Android Auto scaled by `memoryClass` / `isLowRamDevice` and `PowerPolicy`, with `prioritizeTimeOverSizeThresholds = false`) paired with token-free `StableAudioCacheKey` keys in `SimpleCache`.
- **Event-Driven Scheduling**: Replaced legacy 200 ms polling with one-shot crossfade/scrobble timers, `onPositionDiscontinuity` repeat-loop handling, monotonic `ScrobbleTimeTracker`, and ≤ 1 Hz Nothing Glyph updates.
- **Smart Hardware Offload (`OffloadPolicy.kt`)**: Opt-in (*"Smart battery saver"*, disabled by default). Engages hardware audio offload only when **all** conditions hold: screen is off, local source, route is not Direct USB or Android Auto, visualizer/crossfade/automix are inactive, internal DSP is neutral (no EQ, no Crossfeed, no 16-bit dither, no positive ReplayGain), and format is supported (`setIsGaplessSupportRequired(true)`). Negative ReplayGain attenuation is routed through `player.volume`; waking the screen or enabling DSP cleanly returns to PCM.

---

## 3. 64-Bit Double Internal DSP (`HiResDspAudioProcessor.kt`)

All internal DSP arithmetic runs in **64-bit IEEE-754 floating point (`Double`)** using flattened biquad coefficient/state arrays (`FlatBiquadBank`), hoisted encoding dispatch, and bulk `ByteBuffer` fast paths (gain-only `FLOAT → FLOAT` and stereo `FLOAT → FLOAT` EQ) while preserving exact IEEE-754 operation order:

1. **Zero-Copy Bypass (`OutputDepthPolicy.kt`)**: Returns `AudioFormat.NOT_SET` across all routes (Direct USB, Bluetooth, Android Auto, Speaker, Wired) whenever DSP and lossy headroom are inactive, preserving pure untouched 32-bit Float / native PCM into `AudioFlinger` and hardware sinks with 0% CPU overhead.
2. **ReplayGain Stage (Pre-EQ)**: Applies track or album normalization gain in 64-bit `Double` with a smooth **5–20 ms linear ramp** on gapless track transitions and independent gain per `ExoPlayer` during crossfade.
3. **Configurable Lossy Headroom**: Applies configurable attenuation (`-1.5 dB` default, range `0` to `-6 dB`) to lossy sources (`MP3`, `AAC`, `Ogg`, `Opus`) when peak metadata is absent, preventing inter-sample clipping in float without downgrading output bit depth or affecting lossless/bit-perfect USB paths.
4. **10-Band ISO Parametric Equalizer**: Cascaded biquad peaking and low/high-shelf filters (`31 Hz`, `62 Hz`, `125 Hz`, `250 Hz`, `500 Hz`, `1 kHz`, `2 kHz`, `4 kHz`, `8 kHz`, `16 kHz`).
5. **4 Curated Audiophile Profiles (`ParametricEqPresets.kt`)**: **Flat** (dynamic theme), **Ear BT** (`#4285F4` blue, tuned for Nothing Ear / Bluetooth IEMs), **Hi-Res** (gold, matching track badge), and **Android Auto** (`#A4C639` green; `+3.0, +4.5, 0.0, -0.5, +1.0, +2.0, +1.5, -1.5, -2.5, -1.0` dB, auto-switches over headphone EQ on Android Auto with BS2B automatically bypassed). Legacy preset IDs remain supported via `LEGACY_PRESETS` fallback in `findById()`.
6. **Auto-Preamp + `tanh` Soft Anti-Clipping Limiter**: Automatically computes negative preamp headroom from positive EQ boosts and applies smooth `tanh` soft limiting above `0.98` full-scale when DSP is active.
7. **BS2B Headphone Crossfeed**: 3 profiles (*Default*, *CMoy*, *Jan Meier*) reducing headphone listening fatigue; bypassed automatically in Android Auto.
8. **Float Preservation & 16-Bit TPDF Dithering (`xorshift64`)**: Float and 24/32-bit high-resolution streams retain full 32-bit Float / high-depth output across Bluetooth, Android Auto, USB DAC, and Speaker/Wired routes without premature 16-bit down-quantization prior to `AudioFlinger`'s 32-bit float mixer/resampler. When the decoder/pipeline itself operates at 16-bit integer PCM (`C.ENCODING_PCM_16BIT`) and 64-bit DSP is active, `HiResDspAudioProcessor` quantizes with allocation-free `xorshift64` TPDF dithering + `roundToInt()` + safe clamping so Media3's `ToInt16PcmAudioProcessor` is cleanly bypassed.
9. **Stereo Balance (`BalanceAudioProcessor.kt`)**: Sample-accurate L/R balance across PCM 16/24/32-bit and Float32 with zero-copy bypass when centered (`0.5f`).

---

## 4. Loudness Normalization (BS.1770-4) & Real Quality Analyzer

### 4.1 ReplayGain & ITU-R BS.1770-4 / EBU R128
- **Tag Reading (`ReplayGainTagReader.kt`)**: Parses `REPLAYGAIN_TRACK_GAIN/PEAK`, `REPLAYGAIN_ALBUM_GAIN/PEAK`, and Opus RFC 7845 `R128_TRACK_GAIN` / `R128_ALBUM_GAIN` tags when present.
- **Pure-Kotlin Loudness & 4× True Peak (`LoudnessAnalyzer.kt`)**: Decodes PCM via `AudioPcmDecoder.kt` through two-stage BS.1770-4 K-weighting filters, 400 ms gating blocks (75 % overlap, `-70 LUFS` absolute / `-10 LU` relative gates), and a 48-tap 4-phase polyphase FIR true-peak detector.
- **Gain Calculation (`ReplayGainCalculator.kt`)**: Supports **Off / Track / Album** modes, configurable target (`-18 LUFS` default), and optional clipping prevention capped at `-1.0 dBTP`.

### 4.2 Real Quality Analyzer (`AudioQualityAnalyzer.kt`)
Samples 3 × 10 s windows (at 25 %, 50 %, and 75 % duration; full track if ≤ 35 s) to surface heuristic **Quality Hints** (*indicios*, never absolute verdicts) in Track Info and the filterable **Quality Report**:
- **Effective 24-Bit Depth**: Classifies `PADDED_BIT_DEPTH` when ≥ 99.9 % of 24-bit samples have zero lower 8 bits.
- **Spectral Cutoff (8192-point Hann radix-2 FFT)**: Detects sharp roll-offs (> 40 dB within ~1 kHz), flagging `SUSPECT_TRANSCODE` (< 19 kHz on 44.1 kHz lossless) and `UPSAMPLED_SUSPECT` (< 24 kHz on ≥ 88.2 kHz lossless), while tagging lossy files as `LOSSY_SOURCE`.

### 4.3 Cache & Thermal-Aware Background Scanner (`AudioAnalysisManager.kt`)
- Persists loudness, true peak, effective bit depth, spectral cutoff, and quality hint in Room v9 (`audio_analysis`), automatically invalidating entries if file size or `lastModified` changes.
- Runs on a single low-priority background dispatcher (`limitedParallelism(1)`) prioritizing active track → queue → library, automatically paused by `PowerPolicy` during car playback, thermal status ≥ `MODERATE`, Battery Saver, or battery < 20 % unplugged (while honoring explicit manual scans).

---

## 5. Direct Output, Signal Path & Bluetooth Telemetry

### 5.1 Direct Bit-Perfect Routing (`DirectOutputAudioSink.kt`)
- **Android 14+ Bit-Perfect Mixer**: Queries `AudioManager.getSupportedMixerAttributes()` and negotiates `AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT` for compatible **USB DACs** and wired headphones.
- **Safe Exclusion List & Format-Change Lock Release**: Skips exclusive mixer locks on Bluetooth A2DP, wireless Android Auto (`TYPE_REMOTE_SUBMIX` / `TYPE_IP`), and automotive/USB accessories (`TYPE_USB_ACCESSORY` / `TYPE_BUS`), clearing any stale `MIXER_BEHAVIOR_BIT_PERFECT` lock both when switching to remote/Bluetooth routes and inside `DirectOutputAudioSink.configure()` whenever sample rate or PCM encoding changes (e.g. `FLAC PCM_FLOAT` → `MP3 PCM_16BIT`).
- **Error Recovery & Skip Guard (`MusicService.onPlayerError`)**: Logs full `PlaybackException` diagnostics (`errorCodeName`, `message`, `cause`, `title`, `format`, `uri`), performs a single sink-reset retry on `ERROR_CODE_AUDIO_TRACK_INIT_FAILED` / `ERROR_CODE_AUDIO_TRACK_WRITE_FAILED`, falls back to `Uri.fromFile(...)` if needed, and stops runaway skipping after `5` consecutive errors (`MAX_CONSECUTIVE_PLAYBACK_ERRORS`).
- **Bluetooth A2DP/BLE Priority & Android Auto Isolation**: Prioritizes `TYPE_BLUETOOTH_A2DP` / `TYPE_BLE_HEADSET` / `TYPE_BLE_SPEAKER` over narrowband `TYPE_BLUETOOTH_SCO`, hides duplicate `BLE_HEADSET` entries in the route selector when A2DP is active, clears pinned local speaker IDs when external sinks connect, restricts `connectedCarControllers` strictly to projected car/automotive sessions, and ignores local `preferredAudioDeviceId` overrides during Android Auto playback.
- **32-Bit Float PCM & Pinned Output**: Requests `C.ENCODING_PCM_FLOAT` when supported and allows pinning or switching a preferred `AudioDeviceInfo` either from Audio Settings or live from the `TopAppBar` / `FullPlayer` via `AudioOutputRouteButton` and `AudioOutputSelectorSheet` (`PlaybackManager.updatePreferredAudioDeviceId(...)`, dynamically reflecting Android Auto car mode, Bluetooth A2DP/BLE, USB DAC / wired headphones, or built-in speaker without interrupting active playback).

### 5.2 Live Signal Path & Bluetooth A2DP Telemetry
- **Signal Path (`OutputConfiguration.kt`, `OutputConfigurationUtils.kt`, `AudioDetailsBottomSheet`)**: Displays end-to-end **Source** → **DSP / Transcoding** → **Hardware Output** with live verdicts (**Bit-Perfect**, **32-bit Float**, **Resampled / Downsampled**, **Lossy Bluetooth Link**). `OutputConfigurationUtils.classify()` honors persisted `pcmFloatModeEnabled` and `intentional16BitQuantization` flags so Hi-Res / FLAC / Hi-Fi tracks never show false `PCM_FLOAT_MODE_DISABLED` warnings when 32-bit float is already enabled.
- **Android Auto MediaSession Stability (`MusicAudioPlayerAdapter.kt`)**: Uses atomic `PositionSupplier.getExtrapolating()` during active playback, maintains stable `STATE_READY` session reporting without `STATE_BUFFERING` IPC storms, deduplicates `setCustomLayout` / quality badge IPC updates, and resolves live `HI-RES` / `HI-FI` badges from actual track/output specs.
- **Bluetooth Codec Inspection (`BluetoothAudioInspector.kt`)**: Reads `BluetoothCodecStatus` (Android 15/16 `extendedCodecType` + legacy fallback) to detect **LDAC**, **LHDC**, **aptX HD / Adaptive / Classic**, **LC3**, **Opus**, **AAC**, and **SBC** with active sample rate/bit depth, surfacing Now Playing pills (`LDAC 96k/24b`, `BIT-PERFECT`, `ANDROID AUTO`) and amber lossy-link warnings (`SBC ↓` / `AAC ↓`). Reconfiguration on BT route/codec events is debounced (800 ms) to prevent double player rebuilds.

---

## 6. Legacy Session AudioFX & Playback Features

- **Volume Boost (`LoudnessEffect.kt`)**: Hardware `LoudnessEnhancer` with smooth gain ramps and safety warnings (`VolumeBoostDialog`).
- **5-Band Graphic EQ & Fallback**: Pre-allocates `ExoPlayer`'s `audioSessionId` and switches the sink out of Float32 / Direct Output only while legacy Android `AudioEffect`s are active. On ROMs rejecting native `Equalizer` / `BassBoost` (`status -38`), falls back seamlessly to `HiResDspAudioProcessor`.
- **Additional Effects**: Independent `BassBoost`, `Virtualizer` (Spatial Audio), `ReverbEffect` (`EnvironmentalReverb` / `PresetReverb`), `DynamicsEffect` (`DynamicsProcessing`), Speed / Pitch / 432 Hz tuning, and Smart Sleep Timer (countdown, *"End of current track"*, 10 s fade-out).

---

## 7. Automated Audio Verification Suites

| Test Suite | Coverage |
|---|---|
| `AudioQualityTierTest` | Strict vs Catalog Hi-Res classification (24/44.1 FLAC, 16/44.1 FLAC, 320 kbps MP3, DSD) |
| `OutputDepthPolicyTest` | Full route/depth/DSP truth table (USB bit-perfect bypass, 16-bit AA/BT dither, 24-bit LDAC) |
| `HiResDspAudioProcessorTest` | TPDF silence distribution (`-1 / 0 / +1 LSB`, zero mean), lossy headroom, USB bypass |
| `HiResDspEquivalenceTest` | Bit-for-bit (`assertArrayEquals`) equivalence of flattened 64-bit DSP vs reference across 1/2/6 ch & all encodings + 24-bit null test |
| `ReplayGainAndLoudnessTest` | 1 kHz `-23 dBFS` sine → `-23.0 LUFS ± 0.1`, true-peak clipping cap, RG/Opus tag parsing |
| `AudioQualityAnalyzerTest` | Synthetic 16 kHz low-pass white noise (`SUSPECT_TRANSCODE`), full-band (`GENUINE`), zero-padded 16→24-bit (`PADDED_BIT_DEPTH`) |
| `OffloadPolicyTest` | Complete `OffloadPolicy` eligibility truth table |
| `OutputConfigurationUtilsTest` | Reflection safety and sample-rate downsampling detection |
