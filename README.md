# IL2CPP Dumper Android

On-device IL2CPP dumper for Android. Dumps `global-metadata.dat` and
`libil2cpp.so` from a running game's memory (root), then parses them on the
phone into the same artifacts the PC `il2cpp_dumper` tools produce. Works with
root for full memory scanning; without root, a manual import flow covers
parsing/export/search.

```
package: com.nnk218.il2cppdumper
```

## Features

- **Root-based acquisition**: scans a running game's memory for the decrypted
  `global-metadata.dat` and dumps the mapped `libil2cpp.so` (via the bundled
  native `scanmem` helper).
- **Non-root mode**: import a `global-metadata.dat` + `libil2cpp.so` pair from
  the home screen (two file pickers) and "Import & parse" runs the whole
  pipeline without root — results are stored under
  `Documents/Il2CppDumps/imported/out/` when root is available, otherwise in
  app-private storage.
- **Native C++ parser**: the parse pipeline runs through a byte-for-byte
  verified C++ port of the PC oracle (JNI `NativeParser`), with automatic
  fallback to the Kotlin parser and per-phase progress reporting.
- **Byte-identical output** to the PC oracle:
  - `script.json`
  - `stringliteral.json`
  - `Strings.txt`
  - `dump.cs`
  - `DummyDll/*.cs`
- **Floating window**: minimize the app into a draggable bubble, expand it into
  a floating panel (drag by the title bar, resize from any corner), maximize to
  full screen, and close with a confirmation prompt. Keep dumping while using
  other apps.
- **Live dump search**: search method/class names from the parsed dump directly
  in the floating window, and export a Frida `Interceptor.attach` script
  (`frida_hooks.js`) for the current results with one tap.
- **Verified against the oracle** byte-for-byte on 5 real games (4× il2cpp v31
  + 1× v39).

## Requirements

- Android 7+ (API 24+); developed and tested on Android 13.
- **Root** for memory scanning/dumping; **"Display over other apps"** is
  required for the floating window (the UI stays locked until granted).
- Without root, provide your own dump pair via the import card.

## Build

```
./gradlew assembleRelease
```

The release APK is signed with the debug keystore via the `release` signing
config; for distribution, replace it with your own keystore in
`app/build.gradle.kts`. The APK name can be set to e.g.
`Il2cppDumperAndroid.releaseV1.apk`.

Run the JVM conformance suite (byte-identical vs the PC oracle):

```
./gradlew test
```

Anti-drift check for the native C++ parser (compare all outputs against the
oracle golds):

```
scripts/verify_native.sh
```

Building now requires the Android NDK (a native CMake module `libil2cppnative`
implements the parser).

## Usage

### With root

1. Install and open the app. On first launch, grant **"Display over other apps"**
   (required for the floating window); the main menu stays locked until granted.
2. Open the target game and let it finish loading.
3. In the app, pick the running game from the list.
4. Tap **Scan for metadata** — writes `global-metadata.dat`.
5. Tap **Dump libil2cpp.so** — writes the binary.
6. Tap **Parse dumps** — parses natively and publishes the outputs.
7. Results are written to
   `Documents/Il2CppDumps/<package>/out/` on the device.

### Without root

1. Open the home screen's **"Import dump (non-root)"** card.
2. **Pick file** for `1. Metadata — global-metadata.dat`.
3. **Pick file** for `2. Binary — libil2cpp.so`.
4. Tap **"Import & parse"** — the pair is copied, parsed, and the result counts
   plus the saved output path are shown inline.
5. The imported dump appears under **"Imported dumps"** for later re-opening
   (parse, search, Frida export, share all work).
6. When root is available, results land in
   `Documents/Il2CppDumps/imported/out/`; otherwise in app-private storage.

### Floating window controls

| Button | Action |
|---|---|
| ▾ | Minimize to the floating bubble |
| ⛶ | Toggle maximize / floating size |
| ✕ | Close the app (with confirmation) |
| ✓ | Close the keyboard (search field) |
| Frida | Export the current search results as `frida_hooks.js` |

- Drag the **bubble** to move it; tap it to restore the floating window.
- Drag the **title bar** to move the floating window.
- Drag any **corner** of the floating window to resize it.
- The **search field** filters methods/classes from the newest dump; the
  keyboard closes via the ✓ button, the IME Done key, tapping a result, or
  scrolling the results.

## Project layout

```
app/src/main/java/com/nnk218/il2cppdumper/
  apps/        running-app detection (root ps, or ActivityManager without root)
  bubble/      floating window + bubble (BubbleService), live search (DumpSearch)
  export/      dump-root selection, staging/publishing (DumpStager),
               shared parse pipeline (DumpRunner), Frida export (Exporter)
  maps/        /proc/<pid>/maps reader
  native/      JNI facade (NativeParser) over the C++ parser
  parser/      Metadata, Elf, Context, SectionHelper, BuildScript, DumpCs,
               DummyDll, Parser (Kotlin port of dump_game.py core)
  root/        root availability check (libsu)
  scan/        native scanmem metadata/binary dump
```

## Conformance & fixtures

The PC Python toolchain is the oracle. Test fixtures live in
`app/src/test/resources/pairs/<package>/` and goldens in `.../gold/<package>/`;
fixtures are auto-discovered (no hardcoded list). Regenerate goldens with:

```
scripts/make_golden.sh [path/to/dump_game.py]
```

Each phase of the port is gated by a JVM conformance test asserting
byte-identical output. The C++ port is checked with `scripts/verify_native.sh`.
See `il2cpp_dumper/docs/PORT_PLAN.md` for the port status and design.
