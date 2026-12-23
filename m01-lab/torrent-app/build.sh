#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK" ]]; then
    echo "Set ANDROID_HOME or ANDROID_SDK_ROOT to an Android SDK." >&2
    exit 1
fi
PLATFORM="$SDK/platforms/android-35/android.jar"
BT="$SDK/build-tools/35.0.0"
for path in "$PLATFORM" "$BT/aapt" "$BT/d8" "$BT/dexdump" "$BT/zipalign" "$BT/apksigner"; do
    if [[ ! -e "$path" ]]; then
        echo "Missing Android SDK component: $path" >&2
        exit 1
    fi
done

ROOT="$PWD"
WORK="$ROOT/build"
OUT="$ROOT/deliverable"
rm -rf "$WORK" "$OUT"
mkdir -p "$WORK"/{tmp,gen,classes,dex,test-classes} "$OUT"
trap 'rm -rf "$WORK"' EXIT
export TMPDIR="$WORK/tmp"
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:+$JAVA_TOOL_OPTIONS }-Djava.io.tmpdir=\"$TMPDIR\""

mapfile -t CORE_SOURCES < <(find ../src/com/rocasadmin/musicflow/m01/torrent -maxdepth 1 -name '*.java' -type f | sort)
if (( ${#CORE_SOURCES[@]} == 0 )); then
    echo "Missing standalone torrent core sources" >&2
    exit 1
fi
mapfile -t TEST_SOURCES < <(find ../test/com/rocasadmin/musicflow/m01/torrent -name '*.java' -type f | sort)
if (( ${#TEST_SOURCES[@]} == 0 )); then
    echo "Missing standalone torrent core tests" >&2
    exit 1
fi
javac --release 8 -d "$WORK/test-classes" "${CORE_SOURCES[@]}" "${TEST_SOURCES[@]}"
{
    test_count=0
    for source in "${TEST_SOURCES[@]}"; do
        if grep -Eq 'public[[:space:]]+static[[:space:]]+void[[:space:]]+main[[:space:]]*\(' "$source"; then
            test_class="${source#../test/}"
            test_class="${test_class%.java}"
            test_class="${test_class//\//.}"
            echo "Running $test_class"
            java -cp "$WORK/test-classes" "$test_class"
            test_count=$((test_count + 1))
        fi
    done
    if (( test_count == 0 )); then
        echo "No runnable torrent core tests found" >&2
        exit 1
    fi
    echo "PASS: $test_count torrent core test program(s)"
} | tee "$OUT/tests.txt"

"$BT/aapt" package -f -m -M AndroidManifest.xml -S res -I "$PLATFORM" -J "$WORK/gen" -F "$WORK/unsigned.apk"
javac --release 8 -cp "$PLATFORM" -d "$WORK/classes" \
    "$WORK/gen/com/rocasadmin/musicflow/m01/torrent/R.java" \
    src/com/rocasadmin/musicflow/m01/torrent/MainActivity.java "${CORE_SOURCES[@]}"
jar cf "$WORK/classes.jar" -C "$WORK/classes" .
"$BT/d8" --lib "$PLATFORM" --min-api 29 --output "$WORK/dex" "$WORK/classes.jar"
zip -q -j "$WORK/unsigned.apk" "$WORK/dex/classes.dex"
"$BT/zipalign" -f 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"
keytool -genkeypair -keystore "$WORK/debug.jks" -storepass android \
    -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=MusicFlow M01 Torrent Lab Debug,O=ROCAS,C=MX" >/dev/null 2>&1
APK="$OUT/MusicFlow-M01-Torrent-Lab-debug.apk"
"$BT/apksigner" sign --ks "$WORK/debug.jks" --ks-pass pass:android \
    --key-pass pass:android --v4-signing-enabled false --out "$APK" "$WORK/aligned.apk"

bash ./verify.sh "$APK"
