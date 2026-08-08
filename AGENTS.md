# AGENTS.md

On-device IL2CPP dumper for Android. Kotlin + Compose app (single `:app` module, namespace `com.nnk218.il2cppdumper`); AGP 9.3.1 with built-in Kotlin plugin, Gradle wrapper 9.6.1, SDK at `/opt/android-sdk` (`local.properties`). No CI, no pre-commit hooks. Works fully with root; a non-root mode (manual dump import) covers parsing/export/search.

## Commands

- Build release APK: `./gradlew assembleRelease` (signed with the debug keystore at `~/.android/debug.keystore`)
- Run JVM conformance suite: `./gradlew test` (single module: add `--tests "com.nnk218.il2cppdumper.parser.ParserConformanceTest"` to filter)
- Anti-drift check for the native C++ parser: `scripts/verify_native.sh` — compiles `app/src/main/cpp/*.cpp` with `scripts/native_verify.cpp` and compares **all** parser outputs byte-for-byte against the oracle golds over every fixture. Run it after touching the native parser or regenerating goldens.
- Regenerate test data:
  1. `scripts/sync_fixtures.sh <game-dir>...` — copies `global-metadata.dat` + `libil2cpp.so` into `app/src/test/resources/pairs/<name>/`
  2. `scripts/make_golden.sh [path/to/dump_game.py]` — runs the PC oracle and writes `gold/<name>/`

## Test data gotchas (critical)

- `app/src/test/resources/pairs/` and `gold/` are **gitignored** and large (90 MB libs). A fresh clone has none.
- Conformance tests use `assumeTrue`, so `./gradlew test` **passes silently green when fixtures are missing** — a green run proves nothing unless the fixture dirs exist. Check `app/src/test/resources/pairs/` has the 5 games before trusting results.
- The PC oracle is the sibling Python repo `il2cpp_dumper` at `../il2cpp_dumper/dumpers/dump_game.py` (that's `make_golden.sh`'s default; `il2cpp_dumper/docs/PORT_PLAN.md` is the port plan).
- `HarnessTest` hardcodes exact output-count manifests for `com.loadcomplete.minitales` and `undyinghero`. Regenerating goldens with a different oracle version (or adding fixtures) can break it intentionally — update `EXPECTED` if you changed the oracle.
- `gold/<name>/manifest.json` (output counts per game) can be missing for some games if `make_golden.sh` wasn't run to completion. It only gates `ScriptJsonConformanceTest.kotlinScriptJsonMatchesManifestCounts` (via `assumeTrue`), so a missing one shows as a **silent skip**. Regenerate it **without the oracle** from the existing golds: parse `gold/<name>/script.json` and count `ScriptMethod`/`ScriptString`/`ScriptMetadata`/`ScriptMetadataMethod`/`Addresses` + the file count in `gold/<name>/DummyDll`, then write `{"methods":...,"strings":...,"metadata":...,"metaMethods":...,"addresses":...,"dummyDllFiles":...}`. The counts must equal what the parsers produce (use `scripts/verify_native.sh` output as the cross-check).
- Test workers are capped at 2048m heap (SectionHelper builds multi-million-entry maps over the fixtures); keep that in `app/build.gradle.kts` if you change it.
- `parser.resources` JVM system property overrides the test-resources dir lookup in `TestHarness`.
- Feature unit tests: `DumpSearchTest` (parses the gold `script.json` and filters) and `ExporterFridaScriptTest` need `org.json` on the JVM classpath — added as `testImplementation(libs.orgjson)` in `app/build.gradle.kts` (Android's bundled org.json only exists on-device).

## Golden rule: byte-identical parity with the oracle

`app/src/main/java/com/nnk218/il2cppdumper/parser/` is a Kotlin port of `dump_game.py`'s core. Outputs (`script.json`, `stringliteral.json`, `Strings.txt`, `dump.cs`, `DummyDll/*.cs`) must stay **byte-for-byte identical** to the PC oracle — this is the whole point of the repo. Never "prettify", reformat, or "fix" output. Verified against 5 games (4× il2cpp v31 + 1× v39).

Parse flow (mirrors `TestHarness.runPipeline`): `Metadata` → `Elf64Binary.applyRelocations` → `symbolSearch` (fallback `SectionHelper.findCodeRegistration`/`findMetadataRegistration` → `autoPlusInit`) → `init` → `Il2CppContext` → `Parser`.

## Structure / quirks

- `app/src/main/cpp/` holds all native code. `scanmem.cpp` is the root memory-scan helper (build with `app/src/main/cpp/build.sh`, which stages the ARM64 binary into `app/src/main/assets/scanmem`; it's kept extractable via `noCompress += "scanmem"`). The rest (`elf.cpp`, `metadata.cpp`, `specs.cpp`, `context.cpp`, `sectionhelper.cpp`, `json.cpp`, `buildscript.cpp`, `dumpcs.cpp`, `parser.cpp`, `sha256.cpp`, `utf8.cpp` + `jni_wrapper.cpp`) is the **complete C++ port of the parser** (`Metadata.kt` → `Parser.kt`), built as `libil2cppnative` via `externalNativeBuild` (CMake) and exposed to Kotlin through `com.nnk218.il2cppdumper.native.NativeParser` (`symbolSearch`, `applyRelocations`, `elfFingerprint`, `metadataFingerprint`, `metadataSummary`, and the full path-based `parse`). The port is verified byte-for-byte against the oracle on all 5 fixtures: every output matches — keep it that way if you touch it. `Parser.parse` has an opt-in `ParseConfig(useNative = true)` that routes through the native backend; **`MainActivity` sets it to true** (the app parses natively), while the JVM conformance tests keep the default false so they never load JNI. The native `parse` reports per-phase progress through `NativeParseProgress` (phase ints mirror `ParsePhase` order); if it throws, `Parser.parse` falls back to the Kotlin parser automatically. Building the APK now requires an NDK; `28.2.13676358` is installed.
- Packages: `apps/` running-app detection, `bubble/` floating window (BubbleService, foreground specialUse; also hosts the live dump search index `DumpSearch` + Frida `.js` export), `export/` dump-root selection (`Exporter.dumpRoot`/`documentsDumpDir`), staging/publishing (`DumpStager`), the shared stage→parse→publish pipeline (`DumpRunner`), Frida script generation (`Exporter.writeFridaScript`), `maps/` /proc/pid/maps reader, `parser/` oracle port (plus `ElfFingerprint`, a Kotlin port of `scripts/elf_fingerprint.py`), `root/` libsu, `scan/` scanmem runner.
- `MainActivity.kt` is a ~40 KB single file holding most of the UI.
- Gradle configuration cache is enabled; version catalog is `gradle/libs.versions.toml`.
- Device verification requires a rooted device (API 24+) with "Display over other apps" granted; the UI stays locked until that permission is given.
- **Non-root mode**: `ProcessLister.listRunningApps` falls back to `ActivityManager.getRunningAppProcesses()` when root is unavailable. The home screen shows an **"Import dump (non-root)"** card with two independent pickers — `1. Metadata (global-metadata.dat)` and `2. Binary (libil2cpp.so)` — and an **"Import & parse"** button. It copies the pair into the app-private dump root (`Exporter.dumpRoot(context, rootAvailable=false)` under `Exporter.IMPORT_PACKAGE` = `"imported"`), then runs `DumpRunner.parse` (stage → native parse → publish) and shows the counts **and the saved output path inline**. Publish target: `Documents/Il2CppDumps/imported/out/` when root is available (same folder structure as the root flow), else the app-private `out/`. The imported package then appears in the "Imported dumps" list (tappable → MapsScreen). In `MapsScreen`, imported dumps (`app.pids.isEmpty()`) always use the app-private dump dir (`documentsDumpDir(context, pkg, rootAvailable && !isImported)`), and scan/dump buttons are disabled + labelled "requires root" without root. `DumpStager.stage`/`publishOutputs` fall back to direct `File` copy (no shell) when root is absent.
- Commit history uses milestone-prefixed messages (`M0:`, `M1-M4:`, `M4b Phase 2:`) — keep that style for new commits.
