#!/usr/bin/env bash
# Standalone offline tests. All APKs, signing keys and build files stay in the output directory.
set -euo pipefail
src="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$src/../../.." && pwd)"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
export PATH="$JAVA_HOME/bin:$PATH"
sdk="${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}"
bt="$sdk/build-tools/35.0.0"
lib="$sdk/platforms/android-35/android.jar"
out="${1:?Temporary output directory required}"
mkdir -p "$out"
cd "$out"
cd "$(mktemp -d "$PWD/updates.XXXXXXXX")"
mkdir classes assets
for key in test other; do
    keytool -genkeypair -keystore "$key.jks" -storepass testonly -keypass testonly -alias validation \
        -keyalg RSA -keysize 2048 -validity 2 -dname "CN=$key"
done
pkg=local.p26.updates
manifest() {
    cat > AndroidManifest.xml <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$1"
    android:versionCode="$2" android:versionName="$3">
    <uses-sdk android:minSdkVersion="33" android:targetSdkVersion="35"/>
    <application android:testOnly="true" android:allowBackup="false" android:label="P26 Update Test"/>
    <instrumentation android:name="com.zinwa.p26touch.UpdateTests" android:targetPackage="$1"/>
</manifest>
XML
}
fixture() {
    manifest "$3" "$4" "$5"
    "$bt/aapt2" link -I "$lib" --manifest AndroidManifest.xml -o unsigned.apk
    "$bt/apksigner" sign --ks "$2.jks" --ks-pass pass:testonly --out "assets/$1.apk" unsigned.apk
}
fixture good test "$pkg" 19 3.7.4
fixture signer other "$pkg" 19 3.7.4
fixture package test local.p26.unrelated 19 3.7.4
fixture code test "$pkg" 18 3.7.4
fixture name test "$pkg" 19 3.8.0
manifest "$pkg" 18 3.7.3
javac --release 11 -encoding UTF-8 -cp "$lib" -d classes "$src/UpdateTests.java" \
    "$root/android/src/com/zinwa/p26touch/UpdateRelease.java"
"$bt/d8" --min-api 33 --lib "$lib" --output . classes/com/zinwa/p26touch/*.class
"$bt/aapt2" link -I "$lib" --manifest AndroidManifest.xml -A assets -o tmp.apk
zip -q tmp.apk classes.dex
"$bt/zipalign" -f -p 4 tmp.apk aligned.apk
"$bt/apksigner" sign --ks test.jks --ks-pass pass:testonly --out ../updates.apk aligned.apk
