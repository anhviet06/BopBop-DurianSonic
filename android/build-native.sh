#!/usr/bin/env bash
# Builds the Rust JNI library for both ABIs and both Gradle variants (run from the repo root or anywhere).
#   debug   -> android/app/src/debug/jniLibs   (with `test-hooks`, exposes DebugHooks.nativeDebugPanic for androidTest)
#   release -> android/app/src/release/jniLibs (NO test hooks)
# Needs: cargo-ndk, rust targets aarch64/x86_64-linux-android, NDK 28.2 (path below), MinGW on PATH (see specs/.../plan.md).
set -euo pipefail
cd "$(dirname "$0")/.."
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-D:\\Android-SDK\\ndk\\28.2.13676358}"
export RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"
cargo ndk -t x86_64 -t arm64-v8a -o android/app/src/debug/jniLibs   build --release -p durian-sonic-android --features test-hooks
cargo ndk -t x86_64 -t arm64-v8a -o android/app/src/release/jniLibs build --release -p durian-sonic-android
