#!/usr/bin/env bash
set -euo pipefail

if [ $# -ne 2 ]; then
    echo "usage: scripts/build-quickjs-android.sh <ndk-dir> <out-dir>" >&2
    exit 2
fi

ndk_dir="$(cd "$1" && pwd)"
mkdir -p "$2"
out_dir="$(cd "$2" && pwd)"
repo_root="$(cd "$(dirname "$0")/.." && pwd)"
source_dir="$repo_root/third_party/quickjs-ng"
build_root="$(dirname "$out_dir")/quickjs-build"
jobs="${QUICKJS_BUILD_JOBS:-2}"

if [ ! -f "$ndk_dir/build/cmake/android.toolchain.cmake" ]; then
    echo "Android NDK toolchain not found under $ndk_dir" >&2
    exit 1
fi

for abi in arm64-v8a x86_64; do
    build_dir="$build_root/$abi"
    rm -rf "$build_dir"
    mkdir -p "$build_dir"
    cmake -S "$source_dir" -B "$build_dir" \
        -DCMAKE_TOOLCHAIN_FILE="$ndk_dir/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" \
        -DANDROID_PLATFORM=android-29 \
        -DCMAKE_BUILD_TYPE=Release \
        -DBUILD_SHARED_LIBS=OFF \
        -DQJS_ENABLE_INSTALL=OFF \
        -DCMAKE_EXE_LINKER_FLAGS="-Wl,-z,max-page-size=16384"
    cmake --build "$build_dir" --target qjs_exe --parallel "$jobs"
    mkdir -p "$out_dir/$abi"
    cp "$build_dir/qjs" "$out_dir/$abi/libqjs.so"
    chmod 0755 "$out_dir/$abi/libqjs.so"
done
