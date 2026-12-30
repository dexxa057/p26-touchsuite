#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
sdk="${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}"
ndk="$sdk/ndk/28.0.12674087"
cmake="$sdk/cmake/3.31.1/bin"
archive="$root/build/whisper-v1.9.6.tar.gz"
source="$root/build/whisper.cpp-1.9.6"
build="$root/build/arm64-whisper-1.9.6"
mkdir -p "$root/build"
if [[ ! -f "$archive" ]]; then
    curl -fsSL --retry 2 --max-time 180 https://codeload.github.com/ggml-org/whisper.cpp/tar.gz/refs/tags/v1.9.6 -o "$archive.part"
    mv "$archive.part" "$archive"
fi
echo "7ab15dc88022d2425ad94dcffd8abbf1b6d7018089b4e48d6b40780738e0b445  $archive" | shasum -a 256 -c -
if [[ ! -f "$source/.ready" ]]; then
    tar -xzf "$archive" -C "$root/build"
    touch "$source/.ready"
fi
export GIT_CEILING_DIRECTORIES="$root/build"
cmp "$source/LICENSE" "$root/android/assets/WHISPER-LICENSE.txt"
"$cmake/cmake" -S "$root/daemon/voice" -B "$build" -G Ninja -DCMAKE_MAKE_PROGRAM="$cmake/ninja" \
    -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a \
    -DANDROID_PLATFORM=android-33 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release \
    -DBUILD_SHARED_LIBS=OFF -DWHISPER_SRC="$source" -DGGML_NATIVE=OFF -DGGML_OPENMP=OFF -DGGML_CPU_ARM_ARCH=armv8-a \
    -DWHISPER_BUILD_EXAMPLES=OFF -DWHISPER_BUILD_TESTS=OFF -DWHISPER_BUILD_SERVER=OFF
"$cmake/cmake" --build "$build" --target p26dictation --parallel 4
"$ndk/toolchains/llvm/prebuilt/darwin-x86_64/bin/llvm-strip" -o "$1" "$build/libp26dictation.so"
