# Project Sonus — On-device Voice Cloning & Speech App (NeuTTS Mini 1)

Status: **scaffolded** — multi-module project built per `ARCHITECTURE.md` (the authoritative
architecture doc). `config.json` received and saved at repo root + `app/src/main/assets/`.
Verified in this directory: `neutts-backbone-q8_0.gguf` (51.6 MB), `neutts-decoder-q8_0.gguf` (23.3 MB),
`neutts-voice-encoder-q8_0.gguf` (46.9 MB) — GGUF v3, ~122 MB total, copied to `app/src/main/assets/models/`.

## 1. Goal

A standalone Android app (no server, no uploads) that can:

1. Play speech through the device speaker (`AudioTrack`, 24 kHz 16-bit mono PCM — the model's output).
2. Let the user hear stock voices and their own cloned/preview voices.
3. Clone a voice on-device: record 3–15 s (or import an audio file) + its transcript -> voice-encoder embedding stored as a reusable `.mtv` voice.
4. Speak arbitrary text with the selected voice, with no practical text-size limit (streamed sentence-chunk queue, not one giant inference).
5. Persist cloned voices across launches (`.mtv` file + transcript + metadata), and import/export/share them.
6. Reach a Voice Manager in one tap from the hamburger (drawer) menu.

## 2. Tech stack

| Layer | Choice | Why |
|---|---|---|
| Language | Kotlin (JVM target 17) | Required by Compose + the official Android runtime; JDK 17 toolchain pinned for Gradle |
| UI | Jetpack Compose + Material 3 Expressive (`material3`), Navigation 3 | Modern native UI, `ModalNavigationDrawer` hamburger, dynamic color on Android 12+ |
| Android versions | minSdk 31 (Android 12), targetSdk/compileSdk 36 (Android 16); test matrix 12/13/14/15/16 | Covers exactly the requested versions; per-version permission/16 KB-page differences handled per API level |
| Inference runtime | Official Neuphonic runtime (`neuphonic/neutts` → `runtime/`, ggml-based C++), built as `libneutts.so` (arm64-v8a), JNI via its `neutts.h`, packaged with `neutts.aar`/prefab | This is the runtime these exact GGUFs are built for. Building it ourselves via `runtime/scripts/build_android.sh` (needs NDK r28+ for 16 KB page alignment on Android 15/16) beats bundling an unknown prebuilt `.so`. arm64-v8a only (the GGUF CPU tiers in the runtime are arm64-tuned) |
| Models | The 3 `.gguf` files in this directory, copied to `assets/models/` (`noCompress` so they memory-map / extract cleanly), plus `neutts-data/` (normaliser/acronyms) from the runtime | ~122 MB unpacked on first launch into app-private storage |
| Audio recording | `AudioRecord` (mic), WAV import decode; downsample/trim to the encoder's expected input | Cloning input path |
| Audio playback | Streaming `AudioTrack` fed chunk-by-chunk from the engine (fast first chunk), pitch-preserving time-scale wrapper for 0.5x–2x rate | "No limit" long text without waiting for full synthesis |
| Persistence | Room (voice metadata: id, name, language, transcript, created-at, file path, is-stock) + app-private files for `.mtv`; DataStore for selected voice / rate / settings | Voices survive restarts; metadata queryable; files shareable via SAF |
| Import/export | Storage Access Framework (`OpenDocument`/`CreateDocument`) for `.mtv` + `<name>_transcript.txt` | No broad storage permission needed on Android 12–16 |
| Concurrency | Kotlin Coroutines + Flow; inference on a dedicated dispatcher/thread, never main | Chunk queue, cancellable synthesis |
| Build | Gradle (Kotlin DSL) + Version Catalog, Android Studio Hedgehog-era templates updated to latest stable AGP/Kotlin/Compose BOM at scaffold time | Reproducible, conventional structure |
| Tests | JUnit unit tests for text chunker, voice store, config parsing; instrumented smoke test (engine load + short synth) on device/emulator where the ABI allows | Chunking must never drop/dupe sentences |
| System TTS engine | Register as a system `TextToSpeechService` (`tts_engine.xml`) whose active voice is the user's selected cloned (or stock) voice, in addition to in-app speaking | User decision: spoken words — in-app and system-wide — must be in the cloned voice. Proven pattern in `11sm11/NeuVoice-Android` |
| Languages | All 9 from `config.json`: en, fr, de, es, pt, it, ko, zh, ja — data-driven (config + front-end packs), no per-language code | Config is authoritative; matches runtime front-ends and the full stock set |
| Stock voices | Full upstream set: 20 `.mtv` voices + `voices.json` (labelled by language/gender), bundled in `assets/voices/` | User decision; usable immediately, clones sit alongside them in Voice Manager |

Reference implementation (architecture/behaviour inspiration, not copied wholesale):
`11sm11/NeuVoice-Android` — same model family, same `.mtv` format, `TextChunker`, `CustomVoiceStore`,
`VoiceRegistry`. Upstream engine + model licensing (Neuphonic/Apache notices from the `neutts` repo)
ships in `assets/neutts-licenses/` and is surfaced in an in-app Licenses screen.

## 3. Skills installed globally (2027-01-01)

Sourced from GitHub, flattened into `~/.agents/skills/` (44 skills):

- `new-silvermoon/awesome-android-agent-skills` (17): `android-architecture`, `android-data-layer`,
  `android-viewmodel`, `android-gradle-logic`, `android-coroutines`, `android-retrofit`,
  `kotlin-concurrency-expert`, `compose-ui`, `compose-navigation`, `compose-performance-audit`,
  `android-accessibility`, `android-testing`, `android-emulator-skill`, `coil-compose`,
  `xml-to-compose-migration`, `gradle-build-performance`, `rxjava-to-coroutines-migration`.
- `skydoves/compose-performance-skills` (26): recomposition/stability/lazy-layout audits, R8 config,
  baseline profiles, release-mode testing, `Modifier.Node` migration, efficient effects, etc.
- `dinoy-raj/material-3-expressive-skill` (1): `material-3-expressive` — M3 Expressive tokens, motion
  springs, component geometry for Compose.

Not installed: `aldefy/compose-skill` (repo returned 404 at install time).

## 4. App structure — implemented as 12 modules (see ARCHITECTURE.md §3 for the full graph)

```
app/                 composition root, drawer shell, system TTS service, theme
core/common          AppResult/AppError, DispatcherProvider
core/model           Voice, SpeechConfig, VoiceRepository/SettingsRepository ports
core/text            TextChunker (unlimited-text strategy, unit-tested)
core/audio           AudioPlayer/AudioTrackPlayer, AudioCapture (mic + WAV), TimeScaler math
core/data            Room, DataStore, VoiceFileStore, ConfigLoader, repository impls
core/engine-api      TtsEngine port
core/engine-neutts   JNI impl (NeuttsEngine, NeuttsNative, AssetExtractor, cpp/sonus_jni.c,
                     libneutts.so, neutts.h) — the only module touching native pointers
feature/speak|voices|clone|settings   Screen + ViewModel per feature
app/src/main/assets/ models/*.gguf, config.json, neutts-data/, voices/ (20 stock .mtv)
```

App name: **Project Sonus**. Package: `com.sonus.app` (in `app/build.gradle.kts` +
manifest; change there + `tts_engine.xml` settingsActivity if a different id is wanted).

## 5. UX design direction (must not read as AI-generated)

- Material 3 Expressive, restrained: one authored accent colour + dynamic colour, real tonal surfaces,
  no purple/blue gradients, no glassmorphism, no emoji/icon-soup, generous spacing, clear type hierarchy.
- Home = "Speak": big text field (unbounded, scrollable), selected-voice chip, rate slider, one primary
  Speak/Stop control, gentle progress for chunk position in long text.
- Hamburger drawer: Speak, Voice Manager (primary entry), Clone a voice, Settings, Licenses/Help.
  Voice Manager lists stock + cloned voices with preview (play), set-active, rename, share/export, delete.
- Clone flow: name → record (waveform + level meter, 3–15 s guardrails) or import file → transcript
  field → "Create voice" → preview button → saved to Voice Manager automatically.
- Motion: M3 spring motion for drawer/screen transitions, subtle press states, haptics on primary actions.
  Every control ≥48dp, content descriptions, font-scale/RTL safe (per `android-accessibility` skill).

## 6. Build & engine plan

1. Scaffold Gradle project (once questions in §8 are answered and `config.json` arrives).
2. Obtain `libneutts.so`: preferred — run upstream `runtime/scripts/build_android.sh` with NDK r28+
   (produces per-CPU-tier arm64 build + `neutts.aar` + `neutts-data/`); fallback — vendor the prefab AAR.
   Needs a dev machine with Android SDK + NDK + JDK 17 (this machine currently has JDK 25 and no
   `LocalAppData\Android\Sdk` — install Android Studio/JDK 17 before first build).
3. Wire JNI: engine init with the 3 GGUFs + data dir, `encodeReference` for cloning (`.mtv` out),
   streaming synth callback → `AudioTrack`.
4. Long text: sentence-aware chunker (never split mid-sentence unless a sentence alone exceeds the
   engine limit), sequential chunk synthesis with cross-chunk streaming, Stop cancels cleanly.
5. Permissions by API: `RECORD_AUDIO` (13+ runtime prompt fine), notifications only if the optional
   system-TTS/foreground path is chosen; SAF for files (no `READ_EXTERNAL_STORAGE`).

## 7. Milestones

1. Scaffold + theme + drawer shell + placeholder screens. 2. Engine load + stock-voice synth/playback.
3. Long-text chunking + rate control. 4. Voice Manager (stock list, preview, select). 5. Cloning
(record/import → encode → `.mtv` persist) + import/export/share. 6. Polish per skills, tests,
release build (R8 + baseline profile), device test on Android 12–16 range.

## 8. Blockers / pending input

- `config.json` received; saved verbatim (plus `voice_encoder`, required to name the
  encoder file). It lists 9 languages (en/fr/de/es/pt/it/ko/zh/ja) — treated as
  authoritative over the earlier EU-only preference; language support is data-driven
  (`config.json` + front-end data), so trimming to EU later is a config change, not code.
- Decided & implemented in scaffold: system-TTS registration **in** (cloned voice speaks
  system-wide), full 20 stock voices bundled, app name = Project Sonus, package `com.sonus.app`.
- Still needed to *build/run*: JDK 17 + Android SDK 36 + NDK r28+ on the dev machine
  (this machine currently has JDK 25 and no SDK); a physical arm64 device or arm64
  emulator for engine tests. First build will surface any version-catalog fixes.
