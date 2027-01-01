# Project Sonus

**On-device voice cloning and text-to-speech for Android — powered by NeuTTS Mini 1.**

Project Sonus clones a voice entirely on your phone, saves it for reuse, and speaks any
text — of any length — in that voice: in the app, and system-wide as Android's
text-to-speech engine. No server, no uploads, airplane-mode friendly.

> **Upstream project — [Neuphonic](https://github.com/neuphonic):**
> engine & runtime → <https://github.com/neuphonic/neutts> ·
> models → <https://huggingface.co/neuphonic/neutts-mini-1>
>
> Project Sonus is an Android app built on Neuphonic's NeuTTS runtime; for engine/model
> documentation, benchmarks and other platforms, head upstream.

![Platform](https://img.shields.io/badge/Android-12%20→%2016%20(API%2031–36)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Engine](https://img.shields.io/badge/Engine-NeuTTS%20Mini%201-0F5E5C)
![License](https://img.shields.io/badge/License-Apache--2.0-blue)

---

## Features

- **Clone voices on-device** — record 3–20 s (5–8 s is ideal) or import a WAV, add its
  transcript, and the voice-encoder creates a portable voice pack — in seconds, offline.
- **Speak unlimited text** — long passages are streamed sentence-by-sentence
  (no per-request length cap), starting almost immediately, with 0.5×–2× tempo control.
- **Voice Manager** — every stock voice (20, nine languages) and your clones in one place:
  preview, set active, share/export (`.mtv` + transcript), delete, or import voices made
  on another device.
- **System TTS engine** — pick Project Sonus in Android Settings and *any* app
  (readers, TalkBack, …) speaks with your active cloned voice.
- **Performance monitor** — a dedicated drawer tab showing live RAM, per-app/system CPU,
  battery level/temperature/voltage, thermal status & headroom, storage and traffic —
  using only permission-free Android APIs, sampled only while the tab is open.
- **Private by design** — recordings, clones and text never leave the device unless
  you explicitly share a voice file.
- **Modern Material 3 UI** — dynamic colour on Android 12+, flat authored surfaces,
  hamburger navigation, spring motion, full accessibility labelling.

## Tech stack

| Layer | Choice |
|---|---|
| Language / UI | Kotlin · Jetpack Compose · Material 3 |
| Android | minSdk 31 (Android 12) · targetSdk 36 (Android 16) · arm64-v8a |
| Speech engine | Official Neuphonic runtime (`libneutts.so`, ggml) + thin JNI bridge, behind a `TtsEngine` port |
| Models | NeuTTS Mini 1 — backbone + decoder GGUF (speech), voice-encoder GGUF (cloning) |
| Persistence | Room (voice catalog) · app files (`.mtv` packs + transcripts) · DataStore (settings) |
| Audio | Streaming `AudioTrack` (24 kHz PCM16) · `AudioRecord` + WAV import |
| Build | Gradle + version catalog · R8 release builds |

The codebase is **12 Gradle modules** (`:app`, `:core:*`, `:feature:*`) with dependencies
pointing at interfaces only — swap the engine, database or a whole feature without touching
the rest. Full rationale, data flows and extension recipes: **[ARCHITECTURE.md](ARCHITECTURE.md)**.
Progress and decisions log: **[Report.md](Report.md)** · **[plan.md](plan.md)**.

## Quick start

### Prerequisites

- Android Studio (JDK 17 bundled) — or JDK 17 + Android SDK platform 36 + NDK r28+
- An arm64 Android device (Android 12–16) or arm64 emulator (the native engine is arm64)

### 1 · Get the models (not in git)

The model weights (~122 MB) are **not tracked in this repository** — fetch them once:

- **Download** the three GGUFs for `neuphonic/neutts-mini-1` from
  [Hugging Face](https://huggingface.co/neuphonic/neutts-mini-1) (accept the model terms
  on that page first), or
- **Run the helper** (copies files from the repo root, or uses the `hf` CLI if installed):

  ```powershell
  .\scripts\fetch-models.ps1        # Windows
  ```
  ```bash
  ./scripts/fetch-models.sh         # macOS/Linux
  ```

Place them at `app/src/main/assets/models/`:

```
neutts-backbone-q8_0.gguf        (≈ 52 MB)
neutts-decoder-q8_0.gguf         (≈ 23 MB)
neutts-voice-encoder-q8_0.gguf   (≈ 47 MB, only needed to *create* clones)
```

`assets/config.json` already names these files, the 24 kHz sample rate and the nine
supported languages (`en fr de es pt it ko zh ja`) — edit it to change models/languages.

### 2 · Build & run

```bash
gradle wrapper            # once, if the wrapper is missing
./gradlew :app:assembleDebug
./gradlew :core:text:test :core:audio:test   # pure-logic unit tests (no device needed)
```

Open the project in Android Studio and run `:app` on your device. On first launch the
app unpacks the models (~140 MB) into app storage — give it a few seconds.

## Usage

1. **Speak** — open *Speak*, paste any amount of text, pick a voice, tap **Speak**.
2. **Hear voices** — *Voice Manager* (hamburger menu) → ▶ previews any stock or cloned voice.
3. **Clone** — *Clone a voice*: name it, choose the language, record 5–8 s of clear speech
   (or import a WAV), type the exact transcript, tap **Create voice**. It appears in
   Voice Manager immediately and persists across restarts.
4. **Reuse anywhere** — set the voice active in Voice Manager, then optionally select
   Project Sonus in Android **Settings › Accessibility › Text-to-speech output**.
   Tip: set the app's battery usage to *Unrestricted* for long screen-off reading.

## Project structure

```
app/                    composition root, drawer shell, theme, system TTS service
core/
  common/               AppResult/AppError, dispatcher seam
  model/                Voice, SpeechConfig, repository ports
  text/                 TextChunker — unlimited-text strategy
  audio/                AudioTrack streaming playback, mic capture, WAV decode, tempo math
  data/                 Room, DataStore, voice file store, config loader
  engine-api/           TtsEngine port
  engine-neutts/        JNI implementation, asset extraction, native bridge (cpp/)
feature/
  speak/  voices/  clone/  settings/  monitor/   one Screen + ViewModel per feature
assets (app/src/main/assets/)
  models/               GGUF weights (fetched locally — see Quick start)
  voices/               20 stock .mtv voices + voices.json
  neutts-data/          text front-end (normalisers, acronyms)
  config.json           model files, sample rate, languages
```

## Credits & licences

- Speech engine & models: [NeuTTS / NeuTTS Mini 1](https://github.com/neuphonic/neutts) and
  [neuphonic/neutts-mini-1](https://huggingface.co/neuphonic/neutts-mini-1) by **Neuphonic**
  (see `core/engine-neutts/LICENSE_NEUTTS.txt`; clone only voices you have the right to use).
- Native runtime components: ggml, KleidiAI, ICU subset (notices in the upstream repo).
- Project Sonus app code: **Apache License 2.0** (see [`LICENSE`](LICENSE);
  engine/model licences above always apply to their respective artefacts).

## Status

Unit tests pass and the debug APK assembles locally (`:app:assembleDebug`, verified
contents: native libs, models, stock voices). On-device verification (clone→speak
round-trip, system-TTS handshake) is the next milestone — see
[Report.md](Report.md) for the full progress log. Contributions and issues welcome —
please keep changes inside module boundaries (see ARCHITECTURE.md §12 extension recipes).
