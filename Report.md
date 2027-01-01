# Project Sonus — Progress Report

> **Standing instruction (added 2027-01-01):** At the end of *every* assistant message,
> append that message's progress to this file — what was done, what was decided, what
> remains. Keep entries dated, honest about verification, and in chronological order.
>
> **Standing instruction (added 2027-01-01, reporting rules):**
> 1. **Append-only:** after every milestone, add onto this report — older content is
>    never removed or rewritten. Corrections/superseded items are recorded as new
>    dated entries, so the full history (including mistakes and their fixes) survives.
> 2. **Push at the end of every report:** each report update is committed and pushed
>    to the repo (`MrNobody-141/Sonus`, `main`) in the same turn — the remote copy
>    is always in sync with the local report.

- App: **Project Sonus** (on-device voice cloning + TTS, NeuTTS Mini 1)
- Target: Android 12 (API 31) → Android 16 (API 36), arm64-v8a
- Last updated: 2027-01-01

## Status summary

| Area | State |
|---|---|
| Architecture & tech stack | ✅ Decided, documented in `ARCHITECTURE.md` + `plan.md` |
| `config.json` | ✅ Received, saved (root + `app/src/main/assets/`), one field added (`voice_encoder`) |
| Models in place | ✅ 3 GGUFs (backbone 51.6 MB, decoder 23.3 MB, voice-encoder 46.9 MB) in `app/src/main/assets/models/` |
| Stock voices + language data | ✅ 20 upstream `.mtv` + `voices.json` + `neutts-data/` in assets |
| Native engine | ✅ Scaffolded: vendored `libneutts.so` + own JNI bridge (`sonus_jni.c`) + upstream `neutts.h` |
| Android project scaffold | ✅ 12 Gradle modules, Compose UI, Room/DataStore, system TTS service |
| Unit tests written | ✅ `TextChunkerTest`, `AudioTrackPlayerMathTest` (not yet executed — no SDK/Gradle on this machine) |
| Actual Gradle build | ⏳ Blocked: needs JDK 17 + Android SDK 36 + NDK r28+ + `gradle wrapper` generation |
| On-device verification | ⏳ Blocked: needs physical arm64 device/emulator |

---

## Progress log

### 2027-01-01 — Discovery & planning

- Inspected working directory: found the 3 NeuTTS Mini 1 GGUF files (verified GGUF v3, ~122 MB total).
- Researched upstream sources (web search tool was paywalled; used GitHub API directly):
  - `neuphonic/neutts` — official model + C++ runtime (`runtime/`, ggml-based, Android build script, `neutts.h` C API).
  - `11sm11/NeuVoice-Android` — reference arm64 Android impl of the same model (system TTS service, `.mtv` clones, text chunking).
- Created `plan.md` v1: goals, initial tech stack, UX direction, milestones, open questions.
- Asked the user 4 scoping questions (system-TTS registration, stock voices, languages, app name).

### 2027-01-01 — User decisions recorded

- Speech must be in the **cloned voice for TTS** → interpreted as: system TTS engine included, active voice speaks everywhere (flagged as an assumption to correct if wrong).
- **Full stock set** (20 voices) bundled.
- Languages: user first picked English + major EU; later `config.json` listed 9 languages → config treated as authoritative (data-driven, trimmable later with no code change).
- App named **Project Sonus**. Package set to `com.sonus.app`.

### 2027-01-01 — Global agent skills installed

- Installed 44 skills into `~/.agents/skills/` from GitHub:
  - 17 from `new-silvermoon/awesome-android-agent-skills` (architecture, data layer, ViewModel, Gradle logic, coroutines, Compose UI/navigation, accessibility, testing, emulator, performance…).
  - 26 from `skydoves/compose-performance-skills` (recomposition, stability, R8, baseline profiles, lazy layouts…).
  - 1 from `dinoy-raj/material-3-expressive-skill` (`material-3-expressive`).
- Skipped `aldefy/compose-skill` (repo returned 404).

### 2027-01-01 — Architecture locked & project scaffolded

Per user instruction: best-possible stack prioritising scalability, modularity, documented architecture at every step.

- Wrote `ARCHITECTURE.md`: principles, 12-module graph, dependency rules, layering,
  error model (`AppResult`/`AppError`), native-engine boundary + rebuild instructions,
  data flows (speak/clone/voices), system-TTS design, config handling, threading,
  UI/navigation, extension recipes ("add a language/model/feature/engine"), testing
  strategy, build instructions, ADRs, known limitations.
- Updated `plan.md` (status → scaffolded; module structure; config/language decision).
- Created the Gradle multi-module project:
  - Build system: root `build.gradle.kts`, `settings.gradle.kts` (12 modules),
    `gradle/libs.versions.toml` (all versions centralised), `gradle.properties`, `.gitignore`.
  - `:core:common` — `AppResult`/`AppError`, `DispatcherProvider` seam.
  - `:core:model` — `Voice`, `CloneRequest`, `SynthesisRequest`, `SpeechConfig`, `Language`,
    `VoiceRepository`/`SettingsRepository` ports.
  - `:core:text` — `TextChunker` (sentence/clause splitting, lossless, ≤450 chars/chunk;
    engine caps each native call at ~30 s of audio) + unit tests.
  - `:core:audio` — `AudioPlayer`/`AudioTrackPlayer` (streaming AudioTrack 24 kHz PCM16,
    pitch-preserving 0.5×–2× time-scale) + `AudioCapture` (microphone Flow + WAV decoder)
    + pure-math unit tests.
  - `:core:engine-api` — `TtsEngine` port (streaming Flow synthesis, voice creation).
  - `:core:engine-neutts` — `NeuttsEngine` (mutex-serialised native calls, channel-based
    PCM streaming, cancellation via JNI callback), `NeuttsNative` (1:1 `neutts.h` binding),
    `AssetExtractor` (first-run model copy, marker-guarded), `cpp/sonus_jni.c` + `Android.mk`,
    vendored `libneutts.so`, `LICENSE_NEUTTS.txt`/`LICENSE_APACHE_2.0.txt`.
  - `:core:data` — Room (`VoiceEntity`/`VoiceDao`/`VoiceDatabase`), `VoiceRepositoryImpl`
    (stock seeding from `voices.json`, clone/import/delete), `VoiceFileStore` (`.mtv` +
    transcript sidecar), `ConfigLoader` (parses `config.json`), `SettingsRepositoryImpl` (DataStore).
  - `:feature:speak` — Speak screen (unbounded text, voice picker, rate slider) + ViewModel.
  - `:feature:voices` — Voice Manager (preview/set-active/share/delete, empty/error states) + ViewModel.
  - `:feature:clone` — Clone screen (record/import WAV, transcript, duration guards,
    engine quality warnings) + ViewModel.
  - `:feature:settings` — Settings/diagnostics/licences screen + ViewModel.
  - `:app` — `AppContainer` composition root, drawer shell (`ModalNavigationDrawer` with
    Voice Manager entry), Material 3 theme (dynamic colour + authored fallback),
    launcher icon, `SonusTtsService` (system TTS engine speaking the active/cloned voice)
    + `CheckVoiceDataActivity`/`GetSampleTextActivity`, FileProvider voice sharing.
- Assets assembled in `app/src/main/assets/`: models (user GGUFs), `config.json`,
  `neutts-data/` (text front-end packs), `voices/` (20 stock `.mtv` + `voices.json`) — 33 files, ~137 MB.
- Pre-build fixes found & applied during a self-review scan: missing KSP plugin in
  `:core:data`, missing Compose compiler plugin/`compose=true` in feature modules,
  Room migration-fallback API made version-safe, one Kotlin syntax slip in `AudioTrackPlayer`.
- Verification performed: no TODO/placeholder markers, brace balance across all Kotlin
  files, module/file inventory. **Not verified:** actual compilation/device run (see blockers).

### 2027-01-01 — This report

- Created `Report.md` per user instruction; agreed standing rule: append progress at the end of every message (see top of this file).

### 2027-01-01 — Git initialised & pushed to GitHub

- Ran `git init -b main`, added remote `https://github.com/MrNobody-141/Sonus.git` (verified: repo exists and was empty).
- Excluded the root-level GGUF duplicates via `.gitignore` (`/neutts-*.gguf`) — canonical copies live in `app/src/main/assets/models/`; keeps the repo ~140 MB and under GitHub's 100 MB/file limit (largest tracked file: 51.6 MB backbone).
- Initial commit `8380ab4` ("Project Sonus: on-device NeuTTS Mini 1 voice cloning & TTS app (initial scaffold)", 115 files) pushed to `main`; verified via `git ls-remote` and the GitHub API (remote HEAD = `8380ab4`). GitHub warned the 51.6 MB backbone GGUF exceeds its 50 MB recommendation but accepted it (< 100 MB hard limit).

### 2027-01-01 — Models removed from GitHub; professional README

- Per user instruction ("don't add the larger models into github"): all GGUFs removed from the remote — git-ignored (`app/src/main/assets/models/*.gguf` + root duplicates), history rewritten (fresh orphan commit + force-push) so the ~122 MB models do not linger in old commits. Local copies on this machine are untouched.
- Added `scripts/fetch-models.ps1` + `scripts/fetch-models.sh` (copy from repo root → `hf` CLI → manual instructions) and `app/src/main/assets/models/.gitkeep` so the directory exists in a fresh clone.
- Added a detailed, professional `README.md`: feature list, badges, tech-stack table, module/architecture summary, Quick start (prereqs, model fetching from Hugging Face, build/test commands), usage guide (speak/clone/voice manager/system TTS), project structure, credits/licences, status.
- Added Apache-2.0 `LICENSE` for app code; updated `ARCHITECTURE.md` §6 model row to note git-ignore + fetch script.

### 2027-01-01 — README redirects to upstream Neuphonic

- Added a prominent upstream callout near the top of `README.md` linking the Neuphonic GitHub org/repo (`github.com/neuphonic/neutts`) and the `neuphonic/neutts-mini-1` Hugging Face model page, clarifying Project Sonus is an Android client built on their runtime.
- Note: committing/pushing this change follows completion of the in-flight models-history-rewrite force-push (avoid concurrent git operations).

### 2027-01-01 — Development continues: build tooling & CI

- Environment audit: this machine has only JDK 25 (no Gradle, Android SDK, Studio, or `gh`) — Gradle 8.14.3 refuses to run on JDK 25, so a portable Temurin JDK 17 was downloaded to the temp folder and Gradle wrapper generation started with it (result pending at time of writing).
- Added `.github/workflows/android.yml` (CI): JDK 17 + Android SDK 36 → runs `:core:text:test`, `:core:audio:test`, and `:app:compileDebugKotlin` on every push/PR — remote compile verification without a local SDK.
- Pinned `ndkVersion = "28.0.13004108"` (NDK r28+) in `:app` and `:core:engine-neutts` for 16 KB page alignment on Android 15/16.
- Code cleanups: removed unused imports in `TtsAuxActivities` and a dead helper/import in `SonusTtsService`.

### 2027-01-01 — Portable toolchain, wrapper generated, first real local build

- Installed a portable toolchain in the temp folder (no system changes): Temurin JDK 17.0.21.1, Gradle 8.14.3, Android SDK (cmdline-tools + platforms;android-36 + build-tools;36.0.0 + platform-tools; licences accepted via fed stdin).
- **Gradle wrapper generated** (`gradlew`, `gradlew.bat`, `gradle/wrapper/*`, Gradle 8.14.3) after fixing two real build-script bugs it exposed:
  - Deprecated Kotlin DSL `kotlinOptions { jvmTarget = "17" }` is an error under Kotlin 2.2 → migrated all 13 build files to `kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }`.
  - Version-catalog accessor `libs.androidx.material3` unresolved → renamed entry to `androidx-compose-material3` (`libs.androidx.compose.material3`) everywhere.
- First compile pass then found and fixed: `AudioTrack.WRITE_MODE_STREAM` → `WRITE_BLOCKING` (the actual API constant); a misused `assertArrayEquals` in `AudioTrackPlayerMathTest`; and a `Short` vs `Int` boxing trap in the same test (`Short.MAX_VALUE.toInt()`).

### 2027-01-01 — Performance monitor feature (`:feature:monitor`)

- Per user request: dedicated **Performance** tab in the hamburger drawer (`Destination.PERFORMANCE`, Speed icon), its own module following the feature pattern.
- `PerformanceSampler` (permission-free, IO dispatcher, 1 s cadence, collection-bound):
  RAM total/available/low-memory + app PSS/private-dirty + Java heap; app CPU % (`/proc/self/stat` tick deltas) and system CPU % (`/proc/stat`), core count, load average, CPU frequency (best-effort); battery level/status/health/temperature/voltage/plugged/energy-counter (sticky intent + `BatteryManager`); thermal status + headroom (`PowerManager`, API 29/31 guarded) and readable thermal zones (best-effort — SELinux blocks them on most devices, shown as "Not available"); storage totals/app-cache size; cumulative traffic; uptime/device/Android/ABI.
- `MonitorScreen` renders section cards (Memory/CPU/Battery/Thermal/Storage/System) with usage bars; sampling starts/stops with screen visibility (`LaunchedEffect`/`DisposableEffect`) so it costs nothing when the tab is closed. No permissions are requested or needed.
- Wired in `settings.gradle.kts` (`:feature:monitor`), `:app` dependency, and `MainActivity` drawer + factory. Documented in `ARCHITECTURE.md` (module table) and `README.md` (features + structure).
- Final verification build (`:core:text:test :core:audio:test :app:compileDebugKotlin`) result pending at time of writing; commit/push follows it.

### 2027-01-01 — First successful local build; monitor resource inventory

- Compile-fix chain after the first real build (all found by the compiler, all fixed):
  unclosed KDoc in `AssetExtractor` (`/**` inside a comment starts a nested Kotlin block comment) → reworded; missing `:core:text` dependency in `:core:engine-neutts`; missing `activity-compose` in feature modules (for `rememberLauncherForActivityResult`); Room leaked into `:app` → database creation moved behind `VoiceDatabaseFactory` in `:core:data`, and Room switched to `api` there because `VoiceDatabase` (public surface) extends `RoomDatabase`.
- **Result: `BUILD SUCCESSFUL`** — `:core:text:test` + `:core:audio:test` pass, `:app:compileDebugKotlin` (all modules incl. `:feature:monitor`) compiles. Verified locally with JDK 17.0.21.1 + Gradle 8.14.3 wrapper + SDK 36 in the portable temp toolchain. CI (`.github/workflows/android.yml`) mirrors this remotely.
- **What the monitor monitors** (user asked): Memory (total/available/low + app PSS, private-dirty, Java heap), CPU (app %, system %, cores, freq best-effort, loadavg), Battery (level/status/health/temp/voltage/source/energy), Thermal (status, headroom, readable zones best-effort), Storage (volume total/free, app cache), System (uptime, cumulative RX/TX traffic, device/Android/ABI). Everything is permission-free; readings Android blocks (CPU freq, SoC zones, energy counter on some OEMs) show "Not available".
- Build-log artefacts from local verification removed from the working tree before committing.

### 2027-01-01 — Full debug APK assembled locally; CI setup fixed

- Installed NDK 28.0.13004108 into the portable SDK and ran `:app:assembleDebug`.
  - First attempt failed in `ndk-build` configure: the project path contains a space (`GAME TEST`) and AGP/ndk-build mishandles it (`APP_BUILD_SCRIPT points to an unknown file` while the file exists). Workaround used locally: build through a directory junction with no spaces (`…\Temp\opencode\sonus` → project dir); on-device/CI/Linux paths have no such issue. Stale-daemon file locks cleared (`gradlew --stop` + build-dir cleanup) before the clean run.
  - **Result: `BUILD SUCCESSFUL` — `app-debug.apk` (207.8 MB).** Contents verified with zip listing: `lib/arm64-v8a/libneutts.so` + `libsonus_jni.so` (our bridge builds and links), the 3 model GGUFs, all 20 stock `.mtv` voices, manifest, multidex classes.
- GitHub Actions diagnosis (both runs, `fe3fc22` + `04ee415`): failure was in the **"Set up Android SDK" step** (`android-actions/setup-android@v3`) itself, before any project code ran. Replaced it with direct `sdkmanager` calls (runners preinstall the SDK); the push containing this fix retriggers CI.
- `README.md` status updated: unit tests pass, debug APK assembles locally, on-device verification is next.
- This entry, the workflow fix and the README update committed and pushed in the same turn (append-only rule; older entries untouched).

### 2027-01-01 — Status check (user-requested) + CI path fix

- **Local:** git clean, `main` in sync with origin at `98845f2` (before this entry). Debug APK present from the assembly milestone (207.8 MB). Unit tests + `:app:compileDebugKotlin` + `:app:assembleDebug` all pass locally (portable JDK 17 / Gradle 8.14.3 / SDK 36 / NDK 28 toolchain); the app has **not yet been run on a physical device** — that remains the main unverified area (clone→speak round-trip, system-TTS handshake, monitor readings on real hardware).
- **GitHub:** remote has no model GGUFs (verified), README professionalised with Neuphonic redirect.
- **CI:** run for `98845f2` still failed, now at the "Install Android SDK packages" step (previous runs failed at the setup-android action step). Job logs aren't readable unauthenticated (HTTP 403), but the step sequence points at `sdkmanager` not being on the runner PATH. Fix applied in this commit: call sdkmanager by full path (`$ANDROID_SDK_ROOT/cmdline-tools/latest/bin/sdkmanager`), list the directory for debuggability, and write `local.properties`. CI is therefore still **unproven** until the next run completes — recorded honestly rather than assumed fixed.
- This status entry appended (append-only) and pushed with the workflow fix in the same turn.

### 2027-01-01 — Reporting rules confirmed (append-only + push every report)

- User instruction recorded: after every milestone, append to this report without removing older content; push report changes to the repo at the end of every report update.
- Applied immediately: both rules added to the standing-instruction block at the top of this file; this entry appended (nothing above it modified). Report committed and pushed in the same turn.
- Superseding note (new entry, per append-only rule): the "Open blockers" list below is preserved as written earlier, but items 1–2 are now partly done — JDK 17 + Gradle wrapper + SDK 36 exist in the portable temp toolchain and the local build/tests pass (see previous entry). Remaining from that list: on-device verification, full APK assembly test with NDK, Room migrations before release.

---

## Open blockers / next steps

1. **Dev environment:** install JDK 17 + Android Studio (SDK platform 36, NDK r28+ for
   16 KB page alignment on Android 15/16), generate the Gradle wrapper (`gradle wrapper`),
   then `./gradlew :app:assembleDebug`. Expect minor version-catalog fixes on first build.
2. **Run pure tests:** `./gradlew :core:text:test :core:audio:test`.
3. **On-device check (arm64):** engine load + short synth per language, clone→speak
   round-trip, Voice Manager preview, system-TTS selection in Android Settings.
4. **Before release:** real Room migrations (currently destructive fallback), voice-handle
   caching optimisation in `NeuttsEngine`, MP3 import via MediaCodec (optional),
   confirm package id `com.sonus.app`.

## Key decisions (one line each)

- Multi-module native Kotlin/Compose: features depend on ports, implementations hide behind them.
- Official upstream `libneutts.so` + own thin JNI bridge; rebuildable from `neuphonic/neutts` (ARCHITECTURE §6.1).
- Long text = streamed chunks (`TextChunker`), never one giant engine call.
- Cloned voices are portable `.mtv` files + transcript sidecars; metadata in Room, prefs in DataStore.
- Manual DI (`AppContainer`) for now — replaceable without touching features.
- `config.json` is authoritative for models/languages/sample rate.
