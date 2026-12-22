#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Android SDK required}}"
PLATFORM="$ANDROID_HOME/platforms/android-35/android.jar"
BT="$ANDROID_HOME/build-tools/35.0.0"
test -f "$PLATFORM"
test -x "$BT/aapt"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/test" "$tmp/classes" "$tmp/dex" deliverable
javac --release 8 -d "$tmp/test" src/com/rocasadmin/musicflow/m01/Quality.java test/com/rocasadmin/musicflow/m01/QualityTest.java
java -cp "$tmp/test" com.rocasadmin.musicflow.m01.QualityTest | tee deliverable/tests.txt
javac --release 8 -cp "$PLATFORM" -d "$tmp/classes" $(find src -type f -name '*.java')
jar cf "$tmp/classes.jar" -C "$tmp/classes" .
"$BT/d8" --lib "$PLATFORM" --min-api 29 --output "$tmp/dex" "$tmp/classes.jar"
"$BT/aapt" package -f -M AndroidManifest.xml -S res -I "$PLATFORM" -F "$tmp/unsigned.apk"
zip -j "$tmp/unsigned.apk" "$tmp/dex/classes.dex"
"$BT/zipalign" -p -f 4 "$tmp/unsigned.apk" "$tmp/aligned.apk"
keytool -genkeypair -keystore "$tmp/ci-debug.jks" -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=MusicFlow M01 Lab,O=ROCAS,C=MX" >/dev/null
APK="deliverable/MusicFlow-M01-v0.1.0-lab.1.apk"
"$BT/apksigner" sign --ks "$tmp/ci-debug.jks" --ks-pass pass:android --key-pass pass:android --out "$APK" "$tmp/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs "$APK" | tee deliverable/signature.txt
"$BT/aapt" dump badging "$APK" | tee deliverable/badging.txt
grep -F "package: name='com.rocasadmin.musicflow.m01'" deliverable/badging.txt
grep -F "application-label:'MusicFlow M01'" deliverable/badging.txt
grep -F "launchable-activity: name='com.rocasadmin.musicflow.m01.MainActivity'" deliverable/badging.txt
(cd deliverable && sha256sum MusicFlow-M01-v0.1.0-lab.1.apk > SHA256SUMS.txt)
