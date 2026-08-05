#!/usr/bin/env bash
# Build the scanmem root helper for arm64-v8a and stage it into assets/.
set -euo pipefail
cd "$(dirname "$0")"

NDK="${NDK:-/opt/android-sdk/ndk-bundle}"
API="${API:-24}"
SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
OUT_DIR="$(dirname "$SRC_DIR")/assets"

CC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android${API}-clang++"

mkdir -p "$OUT_DIR"
"$CC" -O2 -static-libstdc++ -o "$OUT_DIR/scanmem" "$SRC_DIR/scanmem.cpp"
"$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" "$OUT_DIR/scanmem"
echo "built $OUT_DIR/scanmem"
