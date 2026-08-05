#!/usr/bin/env bash
# Copy dump pairs into app/src/test/resources/pairs/<name>/.
# Each source dir must contain global-metadata.dat + libil2cpp.so; the fixture
# is named after the dir's basename.
#
# Usage: scripts/sync_fixtures.sh <dir> [<dir>...]
set -euo pipefail
cd "$(dirname "$0")/.."

RES=app/src/test/resources/pairs
mkdir -p "$RES"

for src in "$@"; do
    m="$src/global-metadata.dat"
    b="$src/libil2cpp.so"
    if [ ! -f "$m" ] || [ ! -f "$b" ]; then
        echo "skip: $src (missing global-metadata.dat or libil2cpp.so)" >&2
        continue
    fi
    name="$(basename "$src")"
    mkdir -p "$RES/$name"
    cp "$m" "$RES/$name/global-metadata.dat"
    cp "$b" "$RES/$name/libil2cpp.so"
    echo "synced: $name ($(stat -c%s "$m") + $(stat -c%s "$b") bytes)"
done
