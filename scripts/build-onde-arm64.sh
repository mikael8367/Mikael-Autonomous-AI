#!/usr/bin/env bash
# Requested APK build: rebuild the ARM64 inference library for an older baseline CPU.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ONDE_ROOT="${1:-$ROOT/.onde-sdk}"
TARGET="aarch64-linux-android"
ABI="arm64-v8a"
SOURCE="$ONDE_ROOT/sdk/kotlin/lib/src/androidMain/jniLibs/$ABI/libonde.so"
DEST="$ROOT/app/src/main/jniLibs/$ABI/libonde.so"

if [[ ! -f "$ONDE_ROOT/sdk/kotlin/scripts/build-android.sh" ]]; then
  echo "Onde SDK source 1.3.5 not found at: $ONDE_ROOT" >&2
  exit 1
fi
if [[ -z "${ANDROID_NDK_HOME:-}" || ! -d "$ANDROID_NDK_HOME" ]]; then
  echo "ANDROID_NDK_HOME must point to an installed Android NDK." >&2
  exit 1
fi
command -v cargo >/dev/null
command -v rustup >/dev/null
command -v cargo-ndk >/dev/null

export RUSTUP_TOOLCHAIN=stable
rustup toolchain install stable --profile minimal --target "$TARGET"
rustup target add --toolchain stable "$TARGET"
rustup target list --toolchain stable --installed | grep -Fx "$TARGET"

# Cortex-A53 is a conservative ARMv8-A baseline and does not implement FEAT_DotProd.
# This build is specifically intended for older ARM64 Android devices such as the A12.
# Apply both the CPU baseline and explicit feature disable to every Cargo dependency.
export RUSTFLAGS="-C target-cpu=cortex-a53 -C target-feature=-dotprod"
FILTER_ABI="$ABI" "$ONDE_ROOT/sdk/kotlin/scripts/build-android.sh"

if [[ ! -s "$SOURCE" ]]; then
  echo "Onde build did not produce $SOURCE" >&2
  exit 1
fi

install -D "$SOURCE" "$DEST"

OBJDUMP="$(find "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt" -type f -name llvm-objdump -print -quit)"
if [[ -z "$OBJDUMP" ]]; then
  echo "llvm-objdump was not found in the Android NDK." >&2
  exit 1
fi

# Inspect actual decoded instruction mnemonics and print evidence on failure.
SDOT_LINES="$("$OBJDUMP" -d --no-show-raw-insn "$DEST" | awk '
  /^[[:space:]]*[0-9a-f]+:/ {
    line=$0
    sub(/^[[:space:]]*[0-9a-f]+:[[:space:]]*/, "", line)
    mnemonic=line
    sub(/[[:space:]].*$/, "", mnemonic)
    if (mnemonic == "sdot") print $0
  }')"
if [[ -n "$SDOT_LINES" ]]; then
  echo "The rebuilt libonde.so contains decoded SDOT instructions; refusing to package it:" >&2
  printf '%s\n' "$SDOT_LINES" | head -40 >&2
  exit 1
fi

echo "Onde ARM64 baseline library installed:"
sha256sum "$DEST"
echo "Verified: no decoded SDOT instructions found in the rebuilt ARM64 library."
