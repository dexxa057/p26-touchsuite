#!/usr/bin/env bash
set -euo pipefail
src="$(cd "$(dirname "$0")" && pwd)"
out="${1:?Provide a new temporary output directory}"
mkdir -p "$out"
cd "$out"
mkdir assets
python3 "$src"/../multilingual.py --device assets/multi.tsv
cp "$src"/assets/*.tsv "$src"/../{phrases,holdout}.tsv assets/
cp "$src"/AndroidManifest.xml "$src"/*.java "$src"/check.py .
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
export PATH="$JAVA_HOME/bin:$PATH"
sdk="${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}"
bt="$sdk/build-tools/35.0.0"
lib="$sdk/platforms/android-35/android.jar"
mkdir -p classes
javac --release 11 -encoding UTF-8 -cp "$lib" -d classes *.java
"$bt/d8" --min-api 33 --lib "$lib" --output . classes/local/p26/validation/*.class
"$bt/aapt2" link -I "$lib" --manifest AndroidManifest.xml -A assets -o tmp.apk
zip -q tmp.apk classes.dex
if [[ "${2:-}" == "--chat" ]]; then
    mkdir -p lib/arm64-v8a
    ndk="$sdk/ndk/28.0.12674087/toolchains/llvm/prebuilt/darwin-x86_64/bin"
    "$ndk/aarch64-linux-android35-clang++" -std=c++20 -O2 -fPIC -shared -static-libstdc++ \
        -fvisibility=hidden -ffunction-sections -Wl,--gc-sections,-z,max-page-size=16384 \
        "$src/chat_replay.cpp" -o lib/arm64-v8a/libchat_replay.so
    zip -q tmp.apk lib/arm64-v8a/libchat_replay.so
fi
"$bt/zipalign" -f -p 4 tmp.apk aligned.apk
if ! test -f signing.jks; then keytool -genkeypair -keystore signing.jks -storepass testonly -keypass testonly -alias validation -keyalg RSA -keysize 2048 -validity 2 -dname CN=P26Test >/dev/null 2>&1; fi
"$bt/apksigner" sign --ks signing.jks --ks-pass pass:testonly --out validation.apk aligned.apk
"$bt/aapt2" dump permissions validation.apk
