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
# Apply the baseline through both Cargo's generic and target-specific environment.
# The Candle fork also contains inline SDOT assembly behind target_feature cfg.
# Disable that path explicitly for Android so a portable ARM64 binary is produced.
export RUSTFLAGS="-C target-cpu=cortex-a53 -C target-feature=-dotprod"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C target-cpu=cortex-a53 -C target-feature=-dotprod"

# Fetch sources first, then patch only the cached Candle source used by this CI build.
# This forces Candle's NEON scalar fallback on Android even if another build setting
# accidentally enables dotprod. The upstream source tree is not modified.
cargo fetch --manifest-path "$ONDE_ROOT/Cargo.toml" --target "$TARGET"
CARGO_HOME_DIR="${CARGO_HOME:-$HOME/.cargo}"
mapfile -t CANDLE_NEON_FILES < <(find "$CARGO_HOME_DIR/registry/src" -type f \
  -path '*/onde-candle-core-0.11.0/src/quantized/neon.rs' -print)
if [[ "${#CANDLE_NEON_FILES[@]}" -ne 1 ]]; then
  echo "Expected exactly one cached onde-candle-core 0.11.0 NEON source; found ${#CANDLE_NEON_FILES[@]}." >&2
  exit 1
fi
python3 - "${CANDLE_NEON_FILES[0]}" <<'PY'
from pathlib import Path
import re
import sys

path = Path(sys.argv[1])
source = path.read_text()

def replace_function(name: str, body: str) -> None:
    global source

    feature_attr = re.compile(
        rf'(?m)^#\[target_feature\(enable = "dotprod"\)\]\n(?=unsafe fn {name}\()'
    )
    source, attr_count = feature_attr.subn("", source)
    if attr_count != 1:
        raise SystemExit(
            f"Expected exactly one dotprod target_feature on {name}; found {attr_count}"
        )

    function = re.compile(rf'(?ms)^unsafe fn {name}\(.*?^\}}')
    source, function_count = function.subn(lambda _: body, source)
    if function_count != 1:
        raise SystemExit(
            f"Expected exactly one {name} definition; found {function_count}"
        )

replace_function(
    "vdotq_s32",
    """unsafe fn vdotq_s32(a: int8x16_t, b: int8x16_t) -> int32x4_t {
    let mut lhs = [0i8; 16];
    let mut rhs = [0i8; 16];
    vst1q_s8(lhs.as_mut_ptr(), a);
    vst1q_s8(rhs.as_mut_ptr(), b);

    let mut out = [0i32; 4];
    for lane in 0..4 {
        let mut sum = 0i32;
        for offset in 0..4 {
            let index = lane * 4 + offset;
            sum += (lhs[index] as i32) * (rhs[index] as i32);
        }
        out[lane] = sum;
    }
    vld1q_s32(out.as_ptr())
}"""
)

replace_function(
    "vdotq_s32_pair",
    """unsafe fn vdotq_s32_pair(
    a0: int8x16_t,
    b0: int8x16_t,
    a1: int8x16_t,
    b1: int8x16_t,
) -> int32x4_t {
    let mut lhs0 = [0i8; 16];
    let mut rhs0 = [0i8; 16];
    let mut lhs1 = [0i8; 16];
    let mut rhs1 = [0i8; 16];
    vst1q_s8(lhs0.as_mut_ptr(), a0);
    vst1q_s8(rhs0.as_mut_ptr(), b0);
    vst1q_s8(lhs1.as_mut_ptr(), a1);
    vst1q_s8(rhs1.as_mut_ptr(), b1);

    let mut out = [0i32; 4];
    for lane in 0..4 {
        let mut sum = 0i32;
        for offset in 0..4 {
            let index = lane * 4 + offset;
            sum += (lhs0[index] as i32) * (rhs0[index] as i32);
            sum += (lhs1[index] as i32) * (rhs1[index] as i32);
        }
        out[lane] = sum;
    }
    vld1q_s32(out.as_ptr())
}"""
)

for name in ("vdotq_s32", "vdotq_s32_pair"):
    match = re.search(rf'(?ms)^unsafe fn {name}\(.*?^\}}', source)
    if not match:
        raise SystemExit(f"Could not verify patched function {name}.")
    function_source = match.group(0)
    if "sdot" in function_source.lower():
        raise SystemExit(f"SDOT is still present in generic helper {name}.")
    prefix = source[max(0, match.start() - 128):match.start()]
    if '#[target_feature(enable = "dotprod")]' in prefix:
        raise SystemExit(f"{name} still has a DotProd target feature.")

path.write_text(source)
print("Portable generic NEON helpers patched and statically verified.")
PY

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

# Count specialized DotProd instructions for diagnostics. These kernels are
# runtime-dispatched by CPU feature detection; the two generic helpers above
# are patched to portable arithmetic and checked before compilation.
SDOT_COUNT="$("$OBJDUMP" -d --no-show-raw-insn "$DEST" | awk '
  /^[[:space:]]*[0-9a-f]+:/ {
    line=$0
    sub(/^[[:space:]]*[0-9a-f]+:[[:space:]]*/, "", line)
    mnemonic=line
    sub(/[[:space:]].*$/, "", mnemonic)
    if (mnemonic == "sdot") count++
  }
  END { print count+0 }
')"

echo "Onde ARM64 baseline library installed:"
sha256sum "$DEST"
echo "Portable generic NEON dot helpers verified; specialized SDOT instructions: $SDOT_COUNT"
