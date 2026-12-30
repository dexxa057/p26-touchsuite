#!/usr/bin/env bash
# Package the release's actual DEX and language assets under an isolated test UID.
set -euo pipefail
src="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$src/../../.." && pwd)"
apk="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
out="${2:?Temporary output directory required}"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
export PATH="$JAVA_HOME/bin:$PATH"
sdk="${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}"
bt="$sdk/build-tools/35.0.0"
lib="$sdk/platforms/android-35/android.jar"
eval_dir=""
if [[ -n "${3:-}" ]]; then eval_dir="$(cd "$3" && pwd)"; fi
voice_dir=""
if [[ -n "${4:-}" ]]; then voice_dir="$(cd "$4" && pwd)"; fi
mkdir -p "$out"
cd "$out"
tmp="$(mktemp -d "$PWD/bench.XXXXXXXX")"
if ! test -f signing.jks; then
    keytool -genkeypair -keystore signing.jks -storepass testonly -keypass testonly -alias validation \
        -keyalg RSA -keysize 2048 -validity 2 -dname CN=P26Test >/dev/null 2>&1
fi
cd "$tmp"
mkdir gen classes
"$bt/apksigner" verify "$apk"
unzip -q "$apk" 'assets/*' -x 'assets/p26-touchd'
for f in "$root"/android/assets/dict_*.tsv; do
    head -n 20000 "$f" > "assets/sample_$(basename "$f")"
done
"$bt/aapt2" compile --dir "$root/android/res" -o res.zip
"$bt/aapt2" link -0 bin -0 idx -I "$lib" --manifest "$root/android/AndroidManifest.xml" --java gen -o api.apk res.zip
if [[ -n "$eval_dir" ]]; then
    for lang in fr en tr de es it zh ko ja; do
        cp "$eval_dir/eval_$lang.tsv" assets/
        if [[ -f "$eval_dir/new_$lang.tsv" ]]; then cp "$eval_dir/new_$lang.tsv" assets/; fi
        if [[ -f "$eval_dir/strokes_$lang.gz" ]]; then
            cp "$eval_dir/strokes_$lang.gz" assets/
        fi
    done
fi
if [[ -n "$voice_dir" ]]; then
    cp "$voice_dir"/{tiny.bin,sample.pcm} assets/
fi
# Mirror the app's compile classpath. Only the test drivers go into the
# benchmark DEX. The isolated package does not request Shizuku access.
python3 "$root/scripts/shizuku_deps.py" "$tmp/shizuku"
"$bt/aidl" --lang=java -I "$root/android/aidl" -o gen \
    "$root/android/aidl/com/zinwa/p26touch/ITouchStarter.aidl"
javac --release 11 -encoding UTF-8 -cp "$lib:$tmp/shizuku/*" -d classes "$src/Measure.java" "$src/PredictionTrials.java" "$src/EmojiViewTrials.java" "$src/ToolsTrials.java" \
    "$root"/android/src/com/zinwa/p26touch/*.java gen/com/zinwa/p26touch/{R,ITouchStarter}.java
"$bt/d8" --min-api 33 --lib "$lib" --classpath classes --output . classes/local/p26/benchmark/Measure.class classes/com/zinwa/p26touch/{PredictionTrials,EmojiViewTrials,ToolsTrials}.class
"$bt/aapt2" link -0 bin -0 idx -I "$lib" --manifest "$src/AndroidManifest.xml" -A assets -o tmp.apk
# Exercise the exact same storage path as the release, including compressed
# dictionary reads. Earlier APKs keep their original, mapped WD73 files.
if [[ -f assets/phrases_fr.idx ]]; then
    compressed=(assets/words_*.idx assets/lexicon.idx)
    if [[ -f assets/rerank_shared.idx ]]; then compressed+=(assets/outputs.idx); fi
    zip -qd tmp.apk "${compressed[@]}"
    zip -q9 tmp.apk "${compressed[@]}"
fi
unzip -p "$apk" classes.dex > classes2.dex
zip -q tmp.apk classes.dex classes2.dex
if unzip -Z1 "$apk" | grep -Fx 'lib/arm64-v8a/libp26swipe.so'; then
    unzip -q "$apk" 'lib/arm64-v8a/libp26swipe.so'
    zip -q tmp.apk lib/arm64-v8a/libp26swipe.so
fi
if unzip -Z1 "$apk" | grep -Fx 'lib/arm64-v8a/libp26dictation.so'; then
    unzip -q "$apk" 'lib/arm64-v8a/libp26dictation.so'
    zip -q tmp.apk lib/arm64-v8a/libp26dictation.so
fi
"$bt/zipalign" -f -p 4 tmp.apk aligned.apk
"$bt/apksigner" sign --ks ../signing.jks --ks-pass pass:testonly --out ../benchmark.apk aligned.apk
unzip -p ../benchmark.apk classes2.dex | cmp - classes2.dex
"$bt/aapt2" dump permissions ../benchmark.apk
