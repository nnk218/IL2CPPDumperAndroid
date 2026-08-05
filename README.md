# IL2CPP Dumper Android

On-device IL2CPP dumper for rooted Android devices. Dumps `global-metadata.dat`
and `libil2cpp.so` from a running game's memory, then parses them on the phone
into the same artifacts the PC `il2cpp_dumper` tools produce.

```
package: com.nnk218.il2cppdumper
```

## Features

- **Root-based acquisition**: scans a running game's memory for the decrypted
  `global-metadata.dat` and dumps the mapped `libil2cpp.so` (via the bundled
  native `scanmem` helper).
- **On-device parsing** — produces byte-identical output to the PC oracle:
  - `script.json`
  - `stringliteral.json`
  - `Strings.txt`
  - `dump.cs`
  - `DummyDll/*.cs`
- **Floating window**: minimize the app into a draggable bubble, expand it into
  a floating panel (drag by the title bar, resize from any corner), maximize to
  full screen, and close with a confirmation prompt. Keep dumping while using
  other apps.
- **Verified against the oracle** byte-for-byte on 5 real games (4× il2cpp v31
  + 1× v39).

## Requirements

- Rooted Android device (API 24+; developed and tested on Android 13).
- The target game must be running with its IL2CPP metadata decrypted in memory.
- "Display over other apps" permission is required for the floating window.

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

## Usage

1. Install and open the app. On first launch, grant **"Display over other apps"**
   (required for the floating window); the main menu stays locked until granted.
2. Open the target game and let it finish loading.
3. In the app, pick the running game from the list.
4. Tap **Scan for metadata** — writes `global-metadata.dat`.
5. Tap **Dump libil2cpp.so** — writes the binary.
6. Tap **Parse dumps** — parses and publishes the outputs.
7. Results are written to
   `Documents/Il2CppDumps/<package>/out/` on the device.

### Floating window controls

| Button | Action |
|---|---|
| ▾ | Minimize to the floating bubble |
| ⛶ | Toggle maximize / floating size |
| ✕ | Close the app (with confirmation) |

- Drag the **bubble** to move it; tap it to restore the floating window.
- Drag the **title bar** to move the floating window.
- Drag any **corner** of the floating window to resize it.

## Project layout

```
app/src/main/java/com/nnk218/il2cppdumper/
  apps/        running-app detection (root ps/dumpsys)
  bubble/      floating window + draggable bubble (BubbleService)
  export/      Documents dump dir + root staging/publishing (DumpStager)
  maps/        /proc/<pid>/maps reader
  parser/      Metadata, Elf, SectionHelper, Context, BuildScript,
               DumpCs, DummyDll, Parser (port of dump_game.py core)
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
byte-identical output. See `il2cpp_dumper/docs/PORT_PLAN.md` for the port
status and design.
