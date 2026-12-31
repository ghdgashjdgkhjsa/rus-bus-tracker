#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
export JAVA_HOME="/home/n0uzer/.local/jdk-21"
export ANDROID_HOME="/home/n0uzer/Android/Sdk"
export ANDROID_NDK_HOME="/home/n0uzer/Android/Sdk/ndk/27.2.12479018"
export CC_aarch64_linux_android="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android24-clang"
export AR_aarch64_linux_android="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_aarch64_linux_android"

echo "==> Building Rust core (aarch64-linux-android --release)..."
cd "$ROOT_DIR/rust-core"
cargo build --release --target aarch64-linux-android

echo "==> Copying librus_bus_core.so into jniLibs..."
mkdir -p "$ROOT_DIR/android/app/src/main/jniLibs/arm64-v8a"
cp "$ROOT_DIR/rust-core/target/aarch64-linux-android/release/librus_bus_core.so" \
   "$ROOT_DIR/android/app/src/main/jniLibs/arm64-v8a/librus_bus_core.so"

echo "==> Building Android Debug APK..."
cd "$ROOT_DIR/android"
./gradlew assembleDebug

echo "==> Verifying bundled Rust library in APK..."
APK="$ROOT_DIR/android/app/build/outputs/apk/debug/app-debug.apk"
ls -lh "$APK"
unzip -l "$APK" | grep librus_bus_core.so
echo "==> Done!"
