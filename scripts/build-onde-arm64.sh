#!/usr/bin/env bash
# Requested APK build: rebuild the ARM64 inference library without dotprod.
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

# The crash log points to Candle's ARM dot-product kernel. Force a baseline
# ARM64 build so this library never emits SDOT for devices without FEAT_DotProd.
# Pin rustup and cargo to the same stable toolchain installed by CI; otherwise
# the target can be added to one toolchain while cargo invokes another.
export RUSTUP_TOOLCHAIN=stable
rustup toolchain install stable --profile minimal --target "$TARGET"
rustup target add --toolchain stable "$TARGET"
rustup target list --toolchain stable --installed | grep -Fx "$TARGET"
# RUSTFLAGS is inherited by every Cargo dependency, including Candle and the
# vendored Mistral stack. This target build is ARM64-only.
export RUSTFLAGS="-C target-feature=-dotprod"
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
if "$OBJDUMP" -d "$DEST" | grep -E '(^|[[:space:]])sdot([[:space:]]|$)' >/dev/null; then
  echo "The rebuilt libonde.so still contains SDOT instructions; refusing to package it." >&2
  exit 1
fi

echo "Onde ARM64 baseline library installed:"
sha256sum "$DEST"
echo "Verified: no SDOT instructions found in the rebuilt ARM64 library."
