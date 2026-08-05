#!/usr/bin/env bash
# Regenerate oracle goldens for every synced fixture pair using the PC Python
# parser, and write a small manifest.json of the output counts per game.
#
# Usage: scripts/make_golden.sh [path/to/dump_game.py]
set -euo pipefail
cd "$(dirname "$0")/.."

SCRIPTS_DIR="$(cd "$(dirname "$0")" && pwd)"
if [ -n "${1:-}" ]; then
    DUMPER="$1"
else
    DEFAULT="$(cd "$SCRIPTS_DIR/../.." && pwd)/il2cpp_dumper/dumpers/dump_game.py"
    if [ -f "$DEFAULT" ]; then
        DUMPER="$DEFAULT"
    else
        echo "error: oracle dump_game.py not found; pass its path as \$1" >&2
        exit 1
    fi
fi
RES=app/src/test/resources
mkdir -p "$RES/gold"

for p in "$RES"/pairs/*/; do
    name="$(basename "$p")"
    out="$RES/gold/$name"
    rm -rf "$out"
    echo "== $name =="
    python3 "$DUMPER" -g "$RES/pairs/$name" -o "$out" --dump-cs >/dev/null
    python3 "$(dirname "$DUMPER")/dump_metadata.py" -i "$RES/pairs/$name/global-metadata.dat" --fingerprint -o "$out/fingerprint.txt"
    python3 "$(dirname "$0")/elf_fingerprint.py" "$RES/pairs/$name/libil2cpp.so" "$out" >/dev/null
    python3 - "$out" <<'PY'
import json, os, sys
out = sys.argv[1]
with open(os.path.join(out, "script.json")) as f:
    d = json.load(f)
counts = {
    "methods": len(d["ScriptMethod"]),
    "strings": len(d["ScriptString"]),
    "metadata": len(d["ScriptMetadata"]),
    "metaMethods": len(d["ScriptMetadataMethod"]),
    "addresses": len(d["Addresses"]),
}
dll = os.path.join(out, "DummyDll")
counts["dummyDllFiles"] = len(os.listdir(dll)) if os.path.isdir(dll) else 0
with open(os.path.join(out, "manifest.json"), "w") as f:
    json.dump(counts, f)
print(json.dumps(counts))
PY
done
