#!/usr/bin/env bash
# build-rust.sh — build the Paion rust-core crate into Android jniLibs.
#
# Requires:
#   - rustup
#   - cargo-ndk  (cargo install cargo-ndk)
#   - Android NDK installed and ANDROID_NDK_HOME exported
#
# Usage:
#   scripts/build-rust.sh [--debug]

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
RUST_DIR="$ROOT_DIR/rust-core"
JNI_OUT="$ROOT_DIR/app/src/main/jniLibs"

MODE="release"
if [[ "${1:-}" == "--debug" ]]; then
    MODE="debug"
fi

REQUIRED_TARGETS=("aarch64-linux-android" "x86_64-linux-android")

echo "==> Paion rust-core build ($MODE)"

# 1. Check rustup + cargo
command -v rustup >/dev/null 2>&1 || {
    echo "error: rustup not found. Install from https://rustup.rs" >&2
    exit 1
}
command -v cargo >/dev/null 2>&1 || {
    echo "error: cargo not found." >&2
    exit 1
}

# 2. Ensure cargo-ndk is installed
if ! cargo ndk --version >/dev/null 2>&1; then
    echo "==> Installing cargo-ndk"
    cargo install cargo-ndk
fi

# 3. Ensure required Rust targets are installed
INSTALLED_TARGETS="$(rustup target list --installed)"
for t in "${REQUIRED_TARGETS[@]}"; do
    if ! grep -q "^$t\$" <<<"$INSTALLED_TARGETS"; then
        echo "==> Adding Rust target: $t"
        rustup target add "$t"
    fi
done

# 4. Check NDK
if [[ -z "${ANDROID_NDK_HOME:-}" && -z "${NDK_HOME:-}" ]]; then
    echo "warn: ANDROID_NDK_HOME not set. cargo-ndk will attempt auto-detection." >&2
fi

if [[ ! -d "$RUST_DIR" ]]; then
    echo "warn: $RUST_DIR does not exist yet — skipping rust build."
    exit 0
fi

mkdir -p "$JNI_OUT"

# 5. Build
cd "$RUST_DIR"

CARGO_ARGS=("build")
if [[ "$MODE" == "release" ]]; then
    CARGO_ARGS+=("--release")
fi

cargo ndk \
    -t arm64-v8a \
    -t x86_64 \
    -o "$JNI_OUT" \
    "${CARGO_ARGS[@]}"

echo "==> Done. jniLibs output: $JNI_OUT"
