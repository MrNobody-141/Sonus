# Project Sonus — Architecture

> Living document. Every module, boundary and decision below describes the code as it
> exists in this repository. When code and this file disagree, fix one of them — in the
> same commit. Product goals/roadmap live in [`plan.md`](plan.md); this file is *how*.

## 1. What the app is

Project Sonus is a fully on-device Android voice-cloning + text-to-speech app for
**NeuTTS Mini 1** (Neuphonic). Nothing is sent to a server. The app:

1. speaks text through the device speaker in a chosen voice (`:core:audio`);
2. lets users hear built-in stock voices and their own cloned voices;
3. clones voices on-device (record 3–20 s or import WAV + transcript → voice-encoder
   produces a portable `.mtv` voice pack);
4. speaks text of **unbounded length** by streaming engine-sized chunks;
5. persists cloned voices across launches and can import/export/share them;
6. registers as a **system TTS engine**, so the active (cloned) voice speaks in any app.

Target platform: Android 12 (API 31) → Android 16 (API 36), arm64-v8a.

## 2. Design principles

1. **Modularity over cleverness.** Twelve Gradle modules, each with one job. A feature
   can be rewritten, or the engine swapped, without touching the others.
2. **Dependencies point inward.** UI/features depend on interfaces (`:core:model`,
   `:core:engine-api`); implementations hide in `:core:data` / `:core:engine-neutts`.
3. **One composition root.** `:app`'s `AppContainer` is the only place concrete
   implementations are wired. No service locators, no global singletons in features.
4. **Pure core, thin edges.** Anything testable without Android (chunking, PCM math,
   config/domain shapes) is pure Kotlin and unit-tested with plain JUnit.
5. **Errors are values.** Cross-layer failures return `AppResult<T>` / `AppError`;
   exceptions are for programming errors and coroutine cancellation only.
6. **Config is data, not code.** Model files, sample rate and languages come from
   `assets/config.json`. Adding a language or model variant later is a data change.
7. **Document at the point of decision.** Every public class/module carries KDoc
   explaining *why*, and this file records the *what-if* (extension recipes, §12).

## 3. Module graph

```
                        ┌──────────────────────────── app ────────────────────────────┐
                        │  MainActivity (drawer shell) · AppContainer (wiring)        │
                        │  SonusTtsService (system engine) · Theme                    │
                        └───┬──────────────┬───────────────┬──────────────┬───────────┘
                            ▼              ▼               ▼              ▼
                      feature:speak  feature:voices  feature:clone  feature:settings
                            │              │               │              │
                            └──────┬───────┴───────┬───────┴──────┬───────┘
                                   ▼               ▼              ▼
          ┌─────────────── core:model ──────────────┐  core:engine-api   core:audio
          │ Voice · SpeechConfig · repositories     │  TtsEngine (port)  AudioPlayer/
          │ (VoiceRepository, SettingsRepository)   │        ▲           AudioCapture
          └───────▲───────────────────▲─────────────┘        │                ▲
                  │                   │                      │                │
              core:data          core:text            core:engine-neutts  (AudioTrack/
          Room · DataStore ·   TextChunker            JNI · AssetExtractor   AudioRecord
          VoiceFileStore ·     (pure)                 libneutts.so           impls in
          ConfigLoader                                               sonus_jni bridge   :core:audio)
                                   │
                                core:common  (AppResult/AppError · DispatcherProvider)
```

| Module | Job | Depends on | Needs Android SDK to *test*? |
|---|---|---|---|
| `:app` | Composition root, shell UI, system TTS service, theme, manifest | everything | yes (instrumented) |
| `:feature:speak` | Speak screen + ViewModel | model, engine-api, audio, common | no (VM logic mockable) |
| `:feature:voices` | Voice Manager screen + ViewModel | model, engine-api, audio, common | no |
| `:feature:clone` | Clone screen + ViewModel | model, engine-api, audio, common | no |
| `:feature:settings` | Settings screen + ViewModel | model, engine-api, common | no |
| `:feature:monitor` | Performance screen + ViewModel + `PerformanceSampler` (permission-free platform metrics: RAM/PSS, CPU from `/proc`, battery, thermal, storage, traffic) | common, model, compose | sampler logic is Android-API-bound (instrumented on device); sampling only while screen visible |
| `:core:model` | Domain types + repository ports | common | no |
| `:core:common` | `AppResult`/`AppError`, dispatcher seam | — | no |
| `:core:text` | `TextChunker` (unlimited-text strategy) | model, common | no — pure unit tests |
| `:core:audio` | `AudioPlayer` (speaker), `AudioCapture` (mic/WAV) | model, common | math is pure; device parts instrumented |
| `:core:engine-api` | `TtsEngine` port + `CloneVoiceResult` | model, common | no |
| `:core:engine-neutts` | JNI engine impl + asset extraction + native bridge | engine-api, model, common, text | yes (needs `.so` + device) |
| `:core:data` | Room, DataStore, file store, config loader, repo impls | model, common | IO parts instrumented; logic light |

**Dependency rules (enforced by the graph, not by convention):**

- Features never import `:core:data` or `:core:engine-neutts` types (only `:core:model`
  ports and `:core:engine-api`). Gradle will fail the build if they try to *use* them
  through an exposed API dependency — `implementation` hides transitives.
- `:core:model` and `:core:common` import nothing Android. They are the stable core.
- Native/JNI types (`Long` pointers, `NeuttsNative`) exist **only** in `:core:engine-neutts`.
- New feature = new `:feature:*` module + one line in `settings.gradle.kts` + wiring in
  `AppContainer`/`MainActivity`. No existing module changes.

## 4. Layering inside a feature

Each feature module is `Screen (Compose) → ViewModel (StateFlow<UiState>) → ports`.
Screens are stateless apart from Ephemeral UI state (menus, dialogs); all durable or
shared state flows from repositories/settings through the ViewModel. ViewModels are
created by factory lambdas in `MainActivity` from `AppContainer` — this keeps the
manual-DI story in one place while every ViewModel stays constructor-injected and
unit-testable. (Migrating to Hilt/Koin later touches only `AppContainer` + factories.)

## 5. Error model

`core:common` defines the contract used everywhere:

- `AppResult<T> = Success(T) | Failure(AppError)` — returned by repositories, engine, audio.
- `AppError` is a sealed hierarchy (`EngineNotReady`, `UnsupportedLanguage`,
  `VoiceNotFound`, `InvalidVoice`, `InvalidAudio`, `PermissionDenied`, …). Add a case
  when a *new user-visible failure mode* appears; do not add generic catch-alls.
- Cancellation is never converted to a failure: `CancellationException`always rethrows.
- UI maps `AppError.message` to text; ViewModels own the `error: String?` state field.

## 6. Native engine (the part most likely to be swapped)

Boundary: `:core:engine-api` exposes `TtsEngine` (load, `supportsLanguage`,
`synthesize(Flow)`, `createVoice`). `:core:engine-neutts` implements it over the
upstream Neuphonic runtime (`runtime/include/neutts.h`, ggml-based C++).

**Native artefacts in this repo**

| File | What | Provenance |
|---|---|---|
| `core/engine-neutts/.../jniLibs/arm64-v8a/libneutts.so` | Upstream runtime (prebuilt) | Built from `neuphonic/neutts` `runtime/`; same build the reference app ships. Rebuild: §6.1 |
| `core/engine-neutts/src/main/cpp/sonus_jni.c` + `Android.mk` | Our thin JNI bridge (`libsonus_jni.so`) | Written for this project; marshals types only, no policy |
| `core/engine-neutts/src/main/cpp/include/neutts.h` | Upstream C API header | Verbatim from `neuphonic/neutts` |
| `app/src/main/assets/models/*.gguf` | backbone / decoder / voice-encoder | User-supplied files, named by `config.json`. **Git-ignored** — fetch via `scripts/fetch-models.ps1/.sh` (README §Quick start) |
| `app/src/main/assets/neutts-data/**`, `assets/voices/**` | Text front-end data, 20 stock `.mtv` + `voices.json` | Upstream runtime/model packs |

Licences: `LICENSE_NEUTTS.txt` + `LICENSE_APACHE_2.0.txt` are copied into
`:core:engine-neutts/` and summarised in-app (Settings → Licences). Keep them with
any redistributed `.so`.

### 6.1 Rebuilding `libneutts.so` from source (preferred for releases)

```bash
git clone https://github.com/neuphonic/neutts && cd neutts
git submodule update --init   # ggml, pinned by upstream
export ANDROID_NDK=/path/to/ndk-r28+ ANDROID_HOME=/path/to/sdk
runtime/scripts/build_android.sh        # → dist/android/libs/arm64-v8a/libneutts.so (+ .aar, neutts-data/)
```

Copy the fresh `.so` over `jniLibs/arm64-v8a/`, refresh `neutts.h` + data assets, and
bump nothing else — the bridge binds the stable `neutts_*` C API. (The script also
emits `neutts.aar` (prefab) if we later prefer consuming it as a Gradle dependency
instead of a vendored `.so`; that swap is local to `:core:engine-neutts`.)

### 6.2 Engine invariants (from upstream `neutts.h`, honoured in `NeuttsEngine`)

- One call at a time per model → a `Mutex` serialises every native call.
- One call speaks ≤ ~30 s → all text goes through `TextChunker` first.
- Close voices before the model; handles are `Long` (0 = null) inside this module only.
- Streaming callbacks run on the native thread; PCM blocks cross via a copy into a
  `Channel`, and returning `false` from the callback stops generation (our cancel path).
- Speech rate is **not** an engine parameter: tempo is applied pitch-preservingly in
  `:core:audio` (`timeScale`, linear-interp resample, 0.5×–2×), which keeps the engine
  simple and the system-TTS path consistent.

## 7. Data flows

### 7.1 Speak (unlimited text)

```
SpeakScreen text ─▶ SpeakViewModel.speak()
  └─ TtsEngine.synthesize(SynthesisRequest)            (:core:engine-neutts)
       ├─ TextChunker.chunk(text)                      (:core:text, ≤450 chars/chunk)
       ├─ per chunk: neutts_synthesize_stream ─▶ JNI callback ─▶ Channel<FloatArray>
       └─ Flow<AppResult<FloatArray>> ─▶ AudioPlayer.write ─▶ AudioTrack (24 kHz PCM16)
```
Stop = cancel the collecting job + `AudioPlayer.flush()`. Nothing buffers the whole
utterance, so memory is O(chunk). Chunk size 450 chars ≈ ≤30 s speech with headroom;
it is a named constant in `TextChunker`, tunable per voice later.

### 7.2 Clone a voice

```
CloneScreen ─▶ CloneViewModel
  ├─ record: AudioCapture.record() Flow<FloatArray> … stop → Recording(samples, 24 kHz)
  └─ import: AudioCapture.decodeWav(stream) → Recording        (WAV only, see §7.4)
  └─ guards: name ≠ blank, transcript ≠ blank, 2 s ≤ duration ≤ 20 s (5–8 s ideal)
  └─ TtsEngine.createVoice(CloneRequest, fileName)
       └─ neutts_voice_create_ex(encoder, samples, transcript, lang) → voices/<file>.mtv
            + warning bits (short/long/noisy/echo/…) → CloneVoiceResult
  └─ VoiceRepository.insertClone(Voice)   (Room row + transcript sidecar)
```
Only *creating* a voice needs the voice-encoder GGUF; speaking a clone needs only
backbone+decoder and the `.mtv` — clones are portable across devices/installs.

### 7.3 Voice Manager / persistence

- **Room** (`sonus.db`, `voices` table): id, display name, language code, transcript,
  origin (STOCK/CUSTOM), file name, created-at. Stock rows seeded once from
  `assets/voices/voices.json` (skipping `replaced_by` aliases); stock rows are undeletable.
- **Files**: `files/voices/<id>.mtv` + `<id>.transcript.txt` sidecar. The sidecar keeps a
  voice usable/interoperable even if the DB is reset, and is what export shares.
- **Settings**: DataStore (`selected_voice_id`, `speech_rate`). Defaults live in the
  repository impl, not in UI.
- **Export/share**: FileProvider URIs for `.mtv` (+ sidecar) via `ACTION_SEND_MULTIPLE`,
  transcript also copied to clipboard. **Import** reads `.mtv` bytes + user-supplied
  name/language/transcript through `VoiceRepository.importVoice`.
- Repositories expose `Flow`s; screens never query Room directly and never see paths.

### 7.4 Audio input/output specifics

- Output: streaming `AudioTrack`, `USAGE_ASSISTANCE_ACCESSIBILITY`/`CONTENT_TYPE_SPEECH`,
  24 kHz mono PCM16, minimum×2 buffer. Float→PCM16 conversion and tempo scaling are
  pure functions in `AudioTrackPlayer`'s companion (unit-tested).
- Input: `AudioRecord` PCM_FLOAT at 24 kHz in 100 ms blocks (drives the level meter);
  WAV decoder supports PCM8/16/24 + float32, deintermixes to mono. MP3 etc. are refused
  with a clear error — adding a `MediaCodec` decoder later hides behind `AudioCapture`.

### 7.5 First-run model extraction

`AssetExtractor` copies `assets/models/*.gguf` + `assets/neutts-data/**` to
`files/engine/` guarded by a marker file keyed on `name:size` per model, so app
updates with new models re-extract and ordinary launches are no-ops. Assets are
`noCompress` in Gradle so extraction is a straight copy. Total on-disk ≈ 140 MB.

## 8. System TTS engine (`:app` → `tts/`)

`SonusTtsService : TextToSpeechService` (permission `BIND_TTS_SERVICE`,
`@xml/tts_engine` meta-data) plus `CheckVoiceDataActivity` / `GetSampleTextActivity`
handshakes. It reuses the *same* engine + repositories as the in-app Speak screen:

- `onGetVoices()` maps every catalog voice to a framework `Voice` named by domain id.
- `onSynthesizeText` resolves voice = requested voice → user-selected voice →
  same-language voice → first voice; streams via the engine flow and writes PCM16 to
  `SynthesisCallback` (tempo via the same `timeScale`); `onStop()` cancels the job.
- Framework callbacks are blocking, so the service bridges with `runBlocking`/
  latch around the coroutine job — contained entirely in this class.

Consumer setup: Android Settings › Accessibility › Text-to-speech output › Project Sonus.

## 9. Configuration (`assets/config.json`)

Supplied with the models and copied verbatim (plus `voice_encoder`, needed to name the
encoder file that cloning requires):

```json
{ "name": "NeuTTS Mini 1", "backbone": "neutts-backbone-q8_0.gguf",
  "decoder": "neutts-decoder-q8_0.gguf", "voice_encoder": "neutts-voice-encoder-q8_0.gguf",
  "sample_rate": 24000, "languages": ["en","fr","de","es","pt","it","ko","zh","ja"] }
```

`ConfigLoader` (`:core:data`) parses it into `SpeechConfig`; engines/player read sample
rate and file names from there — changing models is a config+assets change. Languages
not in the `Language` enum are dropped at load (fail-safe, never crash).

## 10. UI / navigation

- Single-activity Compose app. Shell = `ModalNavigationDrawer` (hamburger) +
  `TopAppBar`; destinations are a `Destination` enum held in shell state:
  **Speak · Voice Manager · Clone a voice · Settings**. Back returns to Speak.
- Material 3 with dynamic colour on Android 12+ and an authored deep-teal/warm-neutral
  fallback (`ui/Theme.kt`) — flat surfaces, no gradients/glass. Visual rules and the
  component/expressive patterns follow the globally installed `material-3-expressive`,
  `compose-ui`, and `android-accessibility` skills (48dp targets, content descriptions,
  font-scaling-safe layouts, no meaning-by-colour-only).
- Permissions are requested in context (mic only on the Clone screen's Record tap);
  file access uses SAF/FileProvider — no broad storage permission on any API level.

## 11. Threading & lifecycle

| Work | Dispatcher | Rule |
|---|---|---|
| UI state | Main (ViewModel `viewModelScope`, `WhileSubscribed`) | screens never block |
| File IO / Room / DataStore | `Dispatchers.IO` via `DispatcherProvider.io` | repositories own this |
| Native inference + playback writes | `Dispatchers.Default` (`inference`) | never Main; serialized by engine mutex |
| System TTS callbacks | framework thread (blocking) | bridged in `SonusTtsService` only |

`DispatcherProvider` is the test seam: inject `StandardTestDispatcher` in unit tests.

## 12. Extension recipes (the "expand freely" contract)

| Want | Do |
|---|---|
| **New language** | Add ISO code to `config.json` + front-end data to `assets/neutts-data/` (+ `Language` enum entry). No Kotlin logic changes. Voice Manager/Speak pick it up from data. |
| **New model variant** | Ship new GGUFs, update `config.json` names/sample-rate. Engine code unchanged (same C API). |
| **New engine/runtime** | Implement `TtsEngine` in a new `:core:engine-*` module; rewire one line in `AppContainer`. Features untouched. |
| **New feature/screen** | New `:feature:*` module depending on ports; add destination + factory in `:app`. |
| **New voice source** (cloud pack, QR import…) | Add a `VoiceRepository` method + impl in `:core:data`; UI consumes the port. |
| **New audio codec import** | Extend behind `AudioCapture.decodeWav` (e.g. MediaCodec path); clone flow unchanged. |
| **DI framework (Hilt/Koin)** | Replace `AppContainer` wiring + VM factories. Ports/ViewModels already constructor-injected. |
| **Navigation 3 / deep links** | Replace the `Destination` enum state in `MainActivity` with a Nav3 back-stack; feature screens stay as-is. |
| **Tests for a new pure rule** | Put the rule in `:core:text`/`:core:common`/companion math + JUnit test; run `./gradlew :core:text:test`. |

## 13. Testing strategy

- **Unit (JVM, no device):** `TextChunker` contract (lossless, ≤limit, decimal-safe,
  huge-token handling), PCM16/time-scale math, config/domain rules as they grow.
- **ViewModel tests:** fake repositories/engine/player (ports make this trivial);
  run under `StandardTestDispatcher` via `DispatcherProvider`.
- **Instrumented (device/emulator, arm64):** engine load + one short synth per
  language, clone→speak round-trip, system-TTS handshake (`dumpsys texttospeech`),
  rotation/process-death voice persistence. Emulators without arm64 native libs
  cannot run `:core:engine-neutts` — use a physical arm64 device for these.
- Release: R8 + resource shrinking on; JNI/Room keep rules in `app/proguard-rules.pro`.

## 14. Build

```bash
# Prereqs: JDK 17, Android SDK (platform 36), NDK r28+ (16 KB pages for Android 15/16)
./gradlew :app:assembleDebug
./gradlew :core:text:test :core:audio:test   # pure-logic suites, no device needed
./gradlew :app:assembleRelease               # R8 shrunk
```

Versions are centralised in `gradle/libs.versions.toml` (AGP/Kotlin/Compose BOM/Room/…):
upgrading any dependency is a one-line edit. Kotlin 2.2 + Compose compiler plugin,
JVM target 17, `minSdk 31 / targetSdk 36` for every module (`:app` owns target/compile).

## 15. Architecture decision records (summary)

1. **Native Kotlin/Compose, multi-module** over single-module/Flutter: the engine is a
   native C++ library; Compose gives the modern Android UX surface directly, and module
   boundaries keep the native/dot-separated concerns isolated. (Cross-platform UI would
   still need this exact native layer + a Kotlin bridge.)
2. **Official upstream runtime (`libneutts.so`) + own thin JNI bridge** over embedding
   llama.cpp ourselves: the GGUFs are authored for this runtime; the bridge is ~200 lines
   of type marshaling with all policy in Kotlin. Rebuildable from source (§6.1).
3. **Chunk-streaming over whole-text synthesis:** required by the engine's ~30 s/call
   limit; also gives fast first audio and true "no text limit".
4. **Room + files + DataStore** split by data shape (queryable metadata / binary packs /
   tiny prefs), with flows as the single read API.
5. **Manual DI (`AppContainer`)** over a DI framework today: zero magic, one wiring file,
   trivially replaceable (§12) — appropriate until module count/team size demands codegen.
6. **System TTS service reuses the in-app engine path** (same voice, same tempo math):
   one speaking behaviour everywhere, no duplicate implementation to drift.

## 16. Known limitations / roadmap hooks

- arm64-v8a only (upstream runtime tuning); x86_64 emulator builds need an x86 `.so` build.
- WAV-only import (by design, §7.4); MP3/M4A via MediaCodec is the documented next step.
- Voice handle reopened per utterance (correct, slightly slower) — cache point marked in `NeuttsEngine`.
- `fallbackToDestructiveMigration` until the first shipped schema; add real migrations before release data matters.
- No playback persistence across process death for in-app speech (by design); system-TTS path is the vehicle for background reading, with the battery-optimisation note in Settings.
