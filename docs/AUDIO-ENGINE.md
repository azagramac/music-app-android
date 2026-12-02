# Audio Engine & DSP Architecture

This document details the audiophile playback pipeline, FFmpeg decoding, 64-bit Float internal DSP, Direct Bit-Perfect USB output, Bluetooth A2DP telemetry, and Signal Path diagnostics in **Music** (`dev.azagra.music`).

---

## 1. End-to-End Audio Signal Pipeline

```mermaid
flowchart LR
    Source["Source: Local File / .cue Clip / SimpleCache / Remote Raw Stream"]
    Decoder["MusicRenderersFactory (MediaCodec + NextLib FFmpeg + MIDI)"]
    DSP["HiResDspAudioProcessor (64-bit Double: 10-Band EQ, Auto-Preamp, tanh Limiter, BS2B Crossfeed, TPDF Dither)"]
    Bal["BalanceAudioProcessor (24/32-bit Float/PCM Stereo Balance)"]
    Sink["DirectOutputAudioSink (32-bit Float / MIXER_BEHAVIOR_BIT_PERFECT)"]
    FX["Session AudioFX (LoudnessEnhancer, Reverb, Dynamics, System EQ)"]
    Out["Hardware Output (USB DAC / Wired / Bluetooth A2DP / Android Auto / Speaker)"]

    Source --> Decoder --> DSP --> Bal --> Sink --> FX --> Out
```

---

## 2. Media3 ExoPlayer Core (`MusicService` + `MusicRenderersFactory`)

- **Engine**: Dual **AndroidX Media3 ExoPlayer `1.11.1`** instances supporting sample-accurate **true gapless playback**, configurable **crossfade / automix** ramps, optional **Audio Offload**, and **Skip Silence**.
- **Power & Streaming Stability**:
  - Uses ExoPlayer's `C.WAKE_MODE_NETWORK` instead of manual `PowerManager.WakeLock` acquisition — automatically releasing CPU/Wi-Fi locks on pause while keeping screen-off NAS streaming uninterrupted.
  - Service coroutines run under `SupervisorJob() + CoroutineExceptionHandler` to isolate non-fatal failures.
- **Pure Stereo Signal Attributes**: Enforces `C.SPATIALIZATION_BEHAVIOR_NEVER` whenever in-app spatial audio is disabled, preventing Android 15/16 system spatializers from coloring pure stereo mixes.
- **FFmpeg & MIDI Decoding (`MusicRenderersFactory.kt`)**:
  - Extends `DefaultRenderersFactory` with `EXTENSION_RENDERER_MODE_ON`, bundling native `arm64-v8a` **NextLib FFmpeg (`nextlib-media3ext 1.11.1-0.16.0`)** and `media3-exoplayer-midi`.
  - `AudioCodecInspector.kt` inspects file headers/containers (separating **ALAC** vs **AAC** inside `.m4a`, detecting DSD rates, and classifying **Hi-Res** / **Hi-Fi** tiers).

### Supported Audio Formats

| Category | Formats / Extensions | Decoder Path |
|---|---|---|
| **Lossless & Hi-Res** | `FLAC` (up to 32-bit / 192 kHz+), `ALAC` (`.alac`, `.m4a`), `WAV` (PCM 16/24/32-bit & Float), `AIFF`, `DSD` (`.dsf`, `.dff`), `APE` (Monkey's Audio), `WavPack` (`.wv`), `Dolby TrueHD` | MediaCodec / Raw PCM / NextLib FFmpeg |
| **Lossy & Surround** | `MP3`, `AAC` (LC/HE), `Opus`, `Ogg Vorbis`, `WMA`, `AC-3`, `E-AC-3`, `DTS` | MediaCodec / NextLib FFmpeg |
| **Synthesizer & Images** | `MIDI` (`.mid`, `.midi`), single-file `.cue` sheets (`FLAC`/`WAV`/`APE`/`WV` + `.cue` via `ClippingConfiguration`) | `media3-exoplayer-midi` / `CueSheetParser` |
| **Streaming Protocols** | `HTTP`/`HTTPS`, `HLS` (`.m3u8`), `SmoothStreaming`, `RTSP`, Subsonic/Navidrome (`format=raw`), Jellyfin, Ampache | Media3 DataSource + `SimpleCache` |

---

## 3. 64-Bit Float Internal DSP (`HiResDspAudioProcessor.kt`)

All internal DSP math runs in **64-bit IEEE-754 floating point (`Double`)** to eliminate intermediate quantization noise across PCM 16-bit, 24-bit packed, 32-bit, and 32-bit float streams:

1. **Zero-Copy Bit-Perfect Bypass**: When EQ is disabled/flat and BS2B Crossfeed is off, `onConfigure()` returns `AudioFormat.NOT_SET`, completely bypassing the processor with zero sample copies.
2. **10-Band ISO Parametric Equalizer**: Cascaded biquad peaking and low/high-shelf filters (`31 Hz`, `62 Hz`, `125 Hz`, `250 Hz`, `500 Hz`, `1 kHz`, `2 kHz`, `4 kHz`, `8 kHz`, `16 kHz`).
3. **9 Built-In AutoEQ Presets (`ParametricEqPresets.kt`)**: *Flat*, *Harman Over-Ear*, *Harman IEM*, *Nothing Ear*, *Hi-Res Clarity*, *Warm Audiophile*, *Deep Bass*, *Vocal Focus*, and *Car / Android Auto* (with optional auto-car switching).
4. **Automatic Headroom Preamp + `tanh` Soft Anti-Clipping Limiter**: Automatically calculates negative preamp compensation from positive EQ peaks and applies smooth `tanh` soft limiting above `0.98` full-scale to prevent harsh digital clipping.
5. **BS2B Headphone Crossfeed**: 3 selectable profiles (*Default*, *CMoy*, *Jan Meier*) reducing headphone listening fatigue; automatically bypassed when connected to Android Auto.
6. **16-Bit TPDF Dithering**: Applies Triangular Probability Density Function dithering when quantizing back to 16-bit PCM output.
7. **Stereo Balance (`BalanceAudioProcessor.kt`)**: Sample-accurate L/R balance across PCM 16/24/32-bit and 32-bit Float with zero-copy bypass when centered (`0.5f`).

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
