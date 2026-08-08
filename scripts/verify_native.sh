#!/usr/bin/env bash
# Anti-drift check for the native C++ parser (M4c).
#
# Compiles the full C++ parser (app/src/main/cpp) with a small harness and runs
# it over every synced fixture pair, comparing ALL parser outputs byte-for-byte
# against the oracle golds. Fails (exit 1) on any mismatch.
#
# Run this whenever the parser changes (native OR oracle) and after regenerating
# goldens with scripts/make_golden.sh. The Kotlin side of the check is
# `./gradlew test` (ParserConformanceTest etc.).
#
# Usage: scripts/verify_native.sh
set -euo pipefail
cd "$(dirname "$0")/.."

RES=app/src/test/resources
BIN=/tmp/il2cpp_native_verify
CC="${CXX:-g++}"
SRCS=(elf metadata sha256 utf8 specs context sectionhelper json buildscript dumpcs parser)

"$CC" -std=c++17 -O2 -Iapp/src/main/cpp scripts/native_verify.cpp \
    $(printf 'app/src/main/cpp/%s.cpp ' "${SRCS[@]}") \
    -o "$BIN"

fails=0
count=0
for p in "$RES"/pairs/*/; do
    [ -d "$p" ] || continue
    name="$(basename "$p")"
    [ -d "$RES/gold/$name" ] || { echo "skip $name (no gold)"; continue; }
    count=$((count + 1))
    if ! "$BIN" "$RES/pairs/$name" "$RES/gold/$name" "$name"; then
        fails=$((fails + 1))
    fi
done

echo "----------------------------------------"
echo "verified $count fixture(s), $fails failure(s)"
exit "$fails"
