# Audio Engine & DSP Architecture

This document details the audiophile playback pipeline, FFmpeg decoding, 64-bit Float internal DSP, Direct Bit-Perfect USB output, Bluetooth A2DP telemetry, and Signal Path diagnostics in **Music** (`dev.azagra.music`).

---

## 1. End-to-End Audio Signal Pipeline

```mermaid
flowchart LR
    Source["Source: Local File / .cue Clip / SimpleCache / Remote Raw Stream"]
    Decoder["MusicRenderersFactory (MediaCodec + NextLib FFmpeg + MIDI)"]
    DSP["HiResDspAudioProcessor (64-bit Double: ReplayGain Ramp, Lossy Headroom, 10-Band EQ, Auto-Preamp, tanh Limiter, BS2B Crossfeed, Adaptive 16-bit TPDF Dither)"]
    Bal["BalanceAudioProcessor (24/32-bit Float/PCM Stereo Balance)"]
    Sink["DirectOutputAudioSink (32-bit Float / MIXER_BEHAVIOR_BIT_PERFECT)"]
    FX["Session AudioFX (LoudnessEnhancer, Reverb, Dynamics, System EQ)"]
    Out["Hardware Output (USB DAC / Wired / Bluetooth A2DP / Android Auto / Speaker)"]

    Source --> Decoder --> DSP --> Bal --> Sink --> FX --> Out
```

---

## 2. Media3 ExoPlayer Core (`MusicService` + `MusicRenderersFactory`)

- **Engine**: Dual **AndroidX Media3 ExoPlayer `1.11.1`** instances supporting sample-accurate **true gapless playback**, configurable **crossfade / automix** ramps, optional **Audio Offload**, and **Skip Silence**.
- **Power, Buffering & Streaming Stability**:
  - **Dynamic Wake Mode**: Uses `C.WAKE_MODE_LOCAL` for local files and `C.WAKE_MODE_NETWORK` strictly for HTTP/HTTPS/RTSP streams — zero Wi-Fi locks during local playback.
  - **RAM-Bounded `AdaptiveLoadControlFactory`**: Byte-bounded `DefaultLoadControl` (`16 MB` local, `24–64 MB` remote/Android Auto with `prioritizeTimeOverSizeThresholds = false`) paired with `OkHttpDataSource` (HTTP/2) and `StableAudioCacheKey` (token-free `SimpleCache` keys).
  - **Smart Hardware Offload (`OffloadPolicy.kt`)**: Opt-in screen-off offload for local playback when internal 64-bit DSP, USB Direct Bit-Perfect, Android Auto, visualizer, and crossfade are inactive, with `setIsGaplessSupportRequired(true)` and ReplayGain attenuation via `player.volume`.
  - **Zero-Polling Event Scheduling**: Replaces the legacy 200 ms monitor loop with one-shot crossfade/scrobble timers, `onPositionDiscontinuity` loop detection, and ≤ 1 Hz Glyph updates.
  - Service coroutines run under `SupervisorJob() + CoroutineExceptionHandler` to isolate non-fatal failures.
- **Pure Stereo Signal Attributes**: Enforces `C.SPATIALIZATION_BEHAVIOR_NEVER` whenever in-app spatial audio is disabled, preventing Android 15/16 system spatializers from coloring pure stereo mixes.
- **FFmpeg & MIDI Decoding (`MusicRenderersFactory.kt`)**:
  - Extends `DefaultRenderersFactory` with `EXTENSION_RENDERER_MODE_ON`, bundling native `arm64-v8a` **NextLib FFmpeg (`nextlib-media3ext 1.11.1-0.16.0`)** and `media3-exoplayer-midi`.
  - `AudioCodecInspector.kt` inspects file headers/containers (separating **ALAC** vs **AAC** inside `.m4a` and detecting DSD rates), while **`AudioQualityTier.kt`** provides a single unified Hi-Res / Hi-Fi / HQ classifier across local scanning, URI resolution, remote providers, and UI, with a configurable **Strict** vs **Catalog** (24-bit / 44.1 kHz) Hi-Res criterion.

### Supported Audio Formats

| Category | Formats / Extensions | Decoder Path |
|---|---|---|
| **Lossless & Hi-Res** | `FLAC` (up to 32-bit / 192 kHz+), `ALAC` (`.alac`, `.m4a`), `WAV` (PCM 16/24/32-bit & Float), `AIFF`, `DSD` (`.dsf`, `.dff`), `APE` (Monkey's Audio), `WavPack` (`.wv`), `Dolby TrueHD` | MediaCodec / Raw PCM / NextLib FFmpeg |
| **Lossy & Surround** | `MP3`, `AAC` (LC/HE), `Opus`, `Ogg Vorbis`, `WMA`, `AC-3`, `E-AC-3`, `DTS` | MediaCodec / NextLib FFmpeg |
| **Synthesizer & Images** | `MIDI` (`.mid`, `.midi`), single-file `.cue` sheets (`FLAC`/`WAV`/`APE`/`WV` + `.cue` via `ClippingConfiguration`) | `media3-exoplayer-midi` / `CueSheetParser` |
| **Streaming Protocols** | `HTTP`/`HTTPS`, `HLS` (`.m3u8`), `SmoothStreaming`, `RTSP`, Subsonic/Navidrome (`format=raw`), Jellyfin, Ampache | Media3 DataSource + `SimpleCache` |

---

## 3. 64-Bit Float Internal DSP (`HiResDspAudioProcessor.kt`)

All internal DSP math runs in **64-bit IEEE-754 floating point (`Double`)** using flat coefficient/state `DoubleArray`s (`FlatBiquadBank`), bulk `ByteBuffer` fast paths (gain-only `FLOAT → FLOAT` and stereo `FLOAT → FLOAT` EQ), and zero per-call heap allocations — verified **bit-for-bit identical** against the reference implementation by `HiResDspEquivalenceTest`:

1. **Zero-Copy Bit-Perfect Bypass (`OutputDepthPolicy.kt`)**: When DSP (EQ, Crossfeed, ReplayGain) is disabled on direct/USB output, `OutputDepthPolicy` returns `BYPASS_BIT_PERFECT` and `onConfigure()` returns `AudioFormat.NOT_SET`, completely bypassing the processor bit-for-bit.
2. **ReplayGain 64-Bit Stage (Pre-EQ)**: Applies per-track or per-album loudness normalization before EQ with a smooth **5–20 ms linear ramp** on gapless track changes and independent per-player gain during crossfade.
3. **Configurable Lossy Headroom**: Applies a configurable attenuation (`-1.5 dB` default, `0` to `-6 dB`) to lossy sources (MP3, AAC, Ogg, Opus) whenever peak metadata is unavailable, preventing inter-sample clipping without touching direct bit-perfect USB paths.
4. **10-Band ISO Parametric Equalizer**: Cascaded biquad peaking and low/high-shelf filters (`31 Hz`, `62 Hz`, `125 Hz`, `250 Hz`, `500 Hz`, `1 kHz`, `2 kHz`, `4 kHz`, `8 kHz`, `16 kHz`).
5. **9 Built-In AutoEQ Presets (`ParametricEqPresets.kt`)**: *Flat*, *Harman Over-Ear*, *Harman IEM*, *Nothing Ear*, *Hi-Res Clarity*, *Warm Audiophile*, *Deep Bass*, *Vocal Focus*, and *Car / Android Auto* (with optional auto-car switching).
6. **Automatic Headroom Preamp + `tanh` Soft Anti-Clipping Limiter**: Automatically calculates negative preamp compensation from positive EQ peaks and applies smooth `tanh` soft limiting above `0.98` full-scale to prevent harsh digital clipping.
7. **BS2B Headphone Crossfeed**: 3 selectable profiles (*Default*, *CMoy*, *Jan Meier*) reducing headphone listening fatigue; automatically bypassed when connected to Android Auto.
8. **Adaptive 16-Bit TPDF Dithering (`xorshift64`)**: When `OutputDepthPolicy` detects a 16-bit target (Android Auto or 16-bit Bluetooth codecs like SBC/AAC/aptX) fed by 24-bit/float sources, `HiResDspAudioProcessor` declares `C.ENCODING_PCM_16BIT` at track/route configure time (never mid-buffer) and quantizes with allocation-free `xorshift64` TPDF dithering + `roundToInt()` + safe clipping. 24-bit LDAC and USB DAC outputs preserve full float/high-depth output.
9. **Stereo Balance (`BalanceAudioProcessor.kt`)**: Sample-accurate L/R balance across PCM 16/24/32-bit and 32-bit Float with zero-copy bypass when centered (`0.5f`).

---

## 3.1 Loudness Analysis (ITU-R BS.1770-4 / EBU R128) & Real Quality Analyzer

- **Tag Reader (`ReplayGainTagReader.kt`)**: Reads `REPLAYGAIN_TRACK_GAIN/PEAK`, `REPLAYGAIN_ALBUM_GAIN/PEAK`, and Opus RFC 7845 `R128_TRACK_GAIN` / `R128_ALBUM_GAIN` tags when present.
- **Pure-Kotlin Loudness & 4x True Peak (`LoudnessAnalyzer.kt`)**: Streams PCM from `AudioPcmDecoder.kt` through two-stage BS.1770-4 K-weighting filters, 400 ms gating blocks (75% overlap, -70 LUFS absolute / -10 LU relative gates), and a 48-tap 4-phase polyphase FIR true-peak detector. `ReplayGainCalculator.kt` normalizes to a configurable LUFS target (`-18 LUFS` default) while capping true peak at `-1.0 dBTP`.
- **Real Quality Analyzer (`AudioQualityAnalyzer.kt`)**: Samples 3 × 10 s windows (25%/50%/75% or full track if ≤ 35 s) to compute:
  - **Effective 24-bit depth**: flags `PADDED_BIT_DEPTH` if ≥ 99.9% of samples have zero lower 8 bits.
  - **Spectral cutoff (8192-point Hann radix-2 FFT)**: flags `SUSPECT_TRANSCODE` (< 19 kHz on 44.1 kHz lossless) and `UPSAMPLED_SUSPECT` (< 24 kHz on ≥ 88.2 kHz lossless), always displayed as a heuristic hint ("indicio") in Track Info and the **Quality Report**.
- **Room v9 Cache & Priority Scanner (`AudioAnalysisManager.kt`)**: Persists results in Room `audio_analysis` (invalidated automatically when file size or modification timestamp changes) using a single low-priority background coroutine (`limitedParallelism(1)`) prioritizing active track → queue → library with optional charging-only throttling.

---

## 4. Direct Output & Bit-Perfect Routing (`DirectOutputAudioSink.kt`)

Adapted from **LineageOS Twelve** audiophile routing concepts:

- **Android 14+ Bit-Perfect Mixer**: Queries `AudioManager.getSupportedMixerAttributes()` and negotiates `AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT` when playing to compatible **USB DACs** and wired headphones.
- **Safe Exclusion List**: Automatically skips exclusive mixer locks on **Bluetooth A2DP**, wireless **Android Auto** (`TYPE_REMOTE_SUBMIX` / `TYPE_IP`), and automotive/USB accessories (`TYPE_USB_ACCESSORY` / `TYPE_BUS`) to prevent silent audio or dropped car sessions.
- **32-Bit Float PCM Output**: Requests `C.ENCODING_PCM_FLOAT` when enabled and supported by the sink.
- **Pinned Output Device**: Allows choosing a preferred hardware `AudioDeviceInfo` from Audio Settings.
- **Reflection Safety**: Media3 internal `AudioTrack` reflection fields include explicit fallback logging and unit test coverage (`OutputConfigurationUtilsTest.kt`).

---

## 5. Live Signal Path & Bluetooth Telemetry

- **Signal Path Diagnostics (`OutputConfiguration.kt`, `OutputConfigurationUtils.kt`, `AudioDetailsBottomSheet`)**:
  - Displays live end-to-end telemetry: **Source** (codec, sample rate, bit depth, bitrate) → **DSP / Transcoding** (64-bit DSP active/bypass, resampling) → **Hardware Output** (device type, mixer behavior, output encoding).
  - Computes automatic verdicts: **Bit-Perfect**, **32-bit Float**, **Resampled / Downsampled**, or **Lossy Bluetooth Link**.
- **Bluetooth A2DP Telemetry (`BluetoothAudioInspector.kt`)**:
  - Reads active `BluetoothCodecStatus` (Android 15/16 `extendedCodecType` + legacy fallback) to detect **LDAC**, **LHDC**, **aptX HD**, **aptX Adaptive**, **aptX**, **LC3**, **Opus**, **AAC**, and **SBC** along with active sample rate and bit depth.
  - Renders live Now Playing pills (`LDAC 96k/24b`, `BIT-PERFECT`, `ANDROID AUTO`) and amber lossy-link warnings (`SBC ↓` / `AAC ↓`) when playing lossless files over lossy Bluetooth codecs.

---

## 6. Session AudioFX & Playback Features

- **Volume Boost (`LoudnessEffect.kt`)**: Hardware `LoudnessEnhancer` with smooth gain ramps and safety warnings (`VolumeBoostDialog`).
- **5-Band Graphic Equalizer & Extra Bass Fallback**: Pre-allocates `ExoPlayer`'s `audioSessionId` and automatically switches the audio sink from 32-bit Float / Direct Output to standard PCM only while legacy Android `AudioEffect`s are active (preserving 32-bit Float & Bit-Perfect USB DAC output when legacy FX are off or using the 10-band 64-bit DSP). On ROMs where `AudioFlinger` rejects native `Equalizer`/`BassBoost` (`status -38`), seamlessly falls back to the internal 64-bit Float `HiResDspAudioProcessor` with 10 built-in 5-band presets.
- **Additional Effects**: Independent `BassBoost`, `Virtualizer` (Spatial Audio), `ReverbEffect` (`EnvironmentalReverb` with `PresetReverb` fallback), `DynamicsEffect` (`DynamicsProcessing` multi-band compressor/limiter), and Speed / Pitch / 432 Hz tuning.
- **Smart Sleep Timer**: Supports minute countdowns, **"End of current track"**, and a **10-second progressive volume fade-out**.
