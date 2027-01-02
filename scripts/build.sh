#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIST_DIR="$ROOT_DIR/dist"
KEYSTORE_DIR="$ROOT_DIR/.keystore"
WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/p26-touchsuite-build.XXXXXXXX")"
trap 'rm -rf "$WORK_DIR"' EXIT
APP_VERSION="3.8.4"
APP_VERSION_CODE="31"

export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
export PATH="$JAVA_HOME/bin:$PATH"

ANDROID_SDK="${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}"
BUILD_TOOLS="$ANDROID_SDK/build-tools/35.0.0"
ANDROID_JAR="$ANDROID_SDK/platforms/android-35/android.jar"
NDK_DIR="$ANDROID_SDK/ndk/28.0.12674087/toolchains/llvm/prebuilt/darwin-x86_64/bin"
NDK_CLANG="$NDK_DIR/aarch64-linux-android35-clang++"
NDK_STRIP="$NDK_DIR/llvm-strip"

mkdir -p "$WORK_DIR/gen" "$WORK_DIR/classes" "$WORK_DIR/dex" "$WORK_DIR/magisk/system/bin" "$DIST_DIR" "$KEYSTORE_DIR"

# Keep development keystore outside dist/ while preserving seamless update compatibility
LEGACY_KS="$DIST_DIR/p26-debug.keystore"
DEFAULT_DEV_KS="$KEYSTORE_DIR/p26-dev.keystore"
if [[ -f "$LEGACY_KS" ]]; then
    if [[ ! -f "$DEFAULT_DEV_KS" ]]; then
        mv "$LEGACY_KS" "$DEFAULT_DEV_KS"
    else
        rm -f "$LEGACY_KS"
    fi
fi

echo "==> [1/4] Compilation du daemon ARM64 p26-touchd v${APP_VERSION} (C++20 / NDK 28, -Werror)..."
"$NDK_CLANG" -std=c++20 -O2 -Wall -Wextra -Werror -static-libstdc++ \
    "$ROOT_DIR/daemon/p26_touchd.cpp" \
    -o "$DIST_DIR/p26-touchd"
"$NDK_STRIP" "$DIST_DIR/p26-touchd"

# Embarquer le binaire ARM64 dans les assets de l'APK pour le démarrage auto (Root / Shizuku)
cp "$DIST_DIR/p26-touchd" "$ROOT_DIR/android/assets/p26-touchd"
mkdir -p "$WORK_DIR/lib/arm64-v8a"
"$NDK_CLANG" -shared -fPIC -O3 -std=c++20 -Wall -Werror -static-libstdc++ -Wl,-z,max-page-size=16384 "$ROOT_DIR/daemon/swipe_filter.cpp" -lz -o "$WORK_DIR/lib/arm64-v8a/libp26swipe.so"
"$NDK_STRIP" "$WORK_DIR/lib/arm64-v8a/libp26swipe.so"
bash "$ROOT_DIR/scripts/voice380.sh" "$WORK_DIR/lib/arm64-v8a/libp26dictation.so"

echo "==> [2/4] Compilation des ressources, du logo adaptatif et du code Android (SDK 35, zéro dépréciation)..."
"$BUILD_TOOLS/aapt2" compile \
    --dir "$ROOT_DIR/android/res" \
    -o "$WORK_DIR/res.zip"

# Ship only the binary dictionaries. The TSV and historical LM inputs stay in the repository.
mkdir -p "$WORK_DIR/assets"
cp "$ROOT_DIR"/android/assets/{*.txt,emoji_search.dat,bigrams_multilang.tsv,ngrams_v36.bin,p26-touchd,lexicon.idx,tailkeys.idx,shortlist.idx,sequence.idx,outputs.idx,output_bias.idx,rerank_shared.idx,rerank_it.idx,route.idx,bridge_rank.idx} "$WORK_DIR/assets/"
for lang in fr en tr de es it zh ko ja; do
    cp "$ROOT_DIR"/android/assets/{words,rank,dialog,net,bridge,turns,residual,subword}_"$lang".idx "$WORK_DIR/assets/"
done
python3 "$ROOT_DIR/scripts/dialogue383.py" "$WORK_DIR/assets"
python3 "$ROOT_DIR/scripts/sections374.py" "$WORK_DIR/assets"
"$BUILD_TOOLS/aapt2" link -0 bin -0 idx \
    -I "$ANDROID_JAR" \
    --manifest "$ROOT_DIR/android/AndroidManifest.xml" \
    -A "$WORK_DIR/assets" \
    --java "$WORK_DIR/gen" \
    -o "$WORK_DIR/unsigned.apk" \
    "$WORK_DIR/res.zip"

python3 "$ROOT_DIR/scripts/shizuku_deps.py" "$WORK_DIR/shizuku"
"$BUILD_TOOLS/aidl" --lang=java -I "$ROOT_DIR/android/aidl" -o "$WORK_DIR/gen" \
    "$ROOT_DIR/android/aidl/com/zinwa/p26touch/ITouchStarter.aidl"
JAVA_SOURCES=()
while IFS= read -r -d '' f; do
    JAVA_SOURCES+=("$f")
done < <(find "$ROOT_DIR/android/src" "$WORK_DIR/gen" -name "*.java" -print0)

javac --release 11 -encoding UTF-8 -Xlint:deprecation -Xlint:unchecked -Werror \
    -cp "$ANDROID_JAR:$WORK_DIR/shizuku/*" \
    -d "$WORK_DIR/classes" \
    "${JAVA_SOURCES[@]}"

CLASS_FILES=()
while IFS= read -r -d '' f; do
    CLASS_FILES+=("$f")
done < <(find "$WORK_DIR/classes" -name "*.class" -print0)

"$BUILD_TOOLS/d8" \
    --lib "$ANDROID_JAR" \
    --min-api 33 \
    --output "$WORK_DIR/dex" \
    "${CLASS_FILES[@]}" "$WORK_DIR"/shizuku/*.jar

(cd "$WORK_DIR/dex" && zip -q "$WORK_DIR/unsigned.apk" classes.dex)
# Bound the download size. ModelData opens these as read-only direct buffers.
(cd "$WORK_DIR" &&
    compressed=(assets/words_*.idx assets/lexicon.idx assets/outputs.idx) &&
    zip -qd unsigned.apk "${compressed[@]}" &&
    zip -q9 unsigned.apk "${compressed[@]}" lib/arm64-v8a/*.so)

"$BUILD_TOOLS/zipalign" -f -p 4 "$WORK_DIR/unsigned.apk" "$WORK_DIR/aligned.apk"

echo "==> [3/4] Signature de P26TouchSuite.apk (hors dist/)..."
KEYSTORE="${P26_KEYSTORE:-$DEFAULT_DEV_KS}"
KS_ALIAS="${P26_KS_ALIAS:-p26debug}"
KS_PASS="${P26_KS_PASS:-android}"
KEY_PASS="${P26_KEY_PASS:-android}"

if [[ ! -f "$KEYSTORE" ]]; then
    keytool -genkeypair \
        -keystore "$KEYSTORE" \
        -storepass "$KS_PASS" \
        -keypass "$KEY_PASS" \
        -alias "$KS_ALIAS" \
        -keyalg RSA \
        -keysize 2048 \
        -validity 10000 \
        -dname "CN=P26TouchSuite,O=Zinwa,C=FR" >/dev/null 2>&1
    chmod 600 "$KEYSTORE"
fi

"$BUILD_TOOLS/apksigner" sign \
    --ks "$KEYSTORE" \
    --ks-key-alias "$KS_ALIAS" \
    --ks-pass "pass:$KS_PASS" \
    --key-pass "pass:$KEY_PASS" \
    --out "$DIST_DIR/P26TouchSuite.apk" \
    "$WORK_DIR/aligned.apk"

"$BUILD_TOOLS/apksigner" verify "$DIST_DIR/P26TouchSuite.apk"

echo "==> [4/4] Génération du module auto-boot Magisk / KernelSU (P26-TouchSuite-Magisk.zip v${APP_VERSION})..."
cat > "$WORK_DIR/magisk/module.prop" << EOF
id=p26_touchsuite
name=P26 TouchSuite Auto-Boot Daemon
version=v${APP_VERSION}
versionCode=${APP_VERSION_CODE}
author=P26 TouchSuite
description=Lance p26-touchd sur le Zinwa P26. Avec touch_keypad, choisir Touch Input Mode dans les réglages du téléphone.
EOF

cat > "$WORK_DIR/magisk/service.sh" << 'EOF'
#!/system/bin/sh
MODDIR=${0%/*}
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
done
# Only legacy root installs force touch mode. Respect DeviceSettings on touch_keypad.
for dir in /sys/devices/platform/soc/1101a000.i2c/i2c-6/6-0020/input/input*; do
    [ -f "$dir/key_mode_enable" ] && [ "$(cat "$dir/name")" = touch_kbd ] && echo 0 > "$dir/key_mode_enable"
done
cp "$MODDIR/system/bin/p26-touchd" /data/local/tmp/p26-touchd
chmod 755 /data/local/tmp/p26-touchd
APP_UID="$(cmd package list packages -U com.zinwa.p26touch 2>/dev/null | sed -n 's/.*uid:\([0-9][0-9]*\).*/\1/p' | head -n 1)"
if [ -n "$APP_UID" ]; then
    /data/local/tmp/p26-touchd --daemon --app-uid "$APP_UID"
else
    /data/local/tmp/p26-touchd --daemon
fi
EOF
chmod 755 "$WORK_DIR/magisk/service.sh"
cp "$DIST_DIR/p26-touchd" "$WORK_DIR/magisk/system/bin/p26-touchd"
chmod 755 "$WORK_DIR/magisk/system/bin/p26-touchd"
rm -f "$DIST_DIR/P26-TouchSuite-Magisk.zip"
(cd "$WORK_DIR/magisk" && zip -qr "$DIST_DIR/P26-TouchSuite-Magisk.zip" .)

(cd "$DIST_DIR" && shasum -a 256 P26TouchSuite.apk P26-TouchSuite-Magisk.zip p26-touchd > SHA256SUMS.txt)
ls -lh "$DIST_DIR/p26-touchd" "$DIST_DIR/P26TouchSuite.apk" "$DIST_DIR/P26-TouchSuite-Magisk.zip"
echo "==> Build complet v${APP_VERSION} (code ${APP_VERSION_CODE}) terminé avec succès !"
