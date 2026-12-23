#!/usr/bin/env bash
set -euo pipefail
APK="$(realpath "${1:?Pass the APK path}")"
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
BT="$SDK/build-tools/35.0.0"
OUT="$(dirname "$APK")"

"$BT/apksigner" verify --verbose --print-certs "$APK" > "$OUT/signature.txt"
"$BT/zipalign" -c 4 "$APK"
"$BT/aapt" dump badging "$APK" > "$OUT/badging.txt"
"$BT/aapt" dump xmltree "$APK" AndroidManifest.xml > "$OUT/manifest.txt"
"$BT/aapt" dump --values resources "$APK" > "$OUT/resources.txt"
unzip -Z -1 "$APK" > "$OUT/apk-entries.txt"
"$BT/dexdump" "$APK" | grep 'Class descriptor' > "$OUT/classes.txt"

grep -Fq "package: name='com.rocasadmin.musicflow.m01.torrent'" "$OUT/badging.txt"
grep -Fq "sdkVersion:'29'" "$OUT/badging.txt"
grep -Fq "targetSdkVersion:'35'" "$OUT/badging.txt"
grep -Fq "application-label:'MusicFlow M01 Torrent Lab'" "$OUT/badging.txt"
grep -Fq "launchable-activity: name='com.rocasadmin.musicflow.m01.torrent.MainActivity'" "$OUT/badging.txt"
if grep -Eq 'E: (uses-permission|permission)(-| |$)' "$OUT/manifest.txt"; then
    echo "FAIL: APK declares a permission" >&2
    exit 1
fi
grep -Fq 'Torrent engine unavailable' "$OUT/resources.txt"
grep -Fq 'No transfers occur.' "$OUT/resources.txt"
mapfile -t CORE_SOURCES < <(find ../src/com/rocasadmin/musicflow/m01/torrent -maxdepth 1 -name '*.java' -type f | sort)
if (( ${#CORE_SOURCES[@]} == 0 )); then
    echo "FAIL: missing torrent core sources" >&2
    exit 1
fi
for source in "${CORE_SOURCES[@]}"; do
    class="$(basename "$source" .java)"
    if ! grep -Fq "Class descriptor  : 'Lcom/rocasadmin/musicflow/m01/torrent/$class;'" "$OUT/classes.txt"; then
        echo "FAIL: missing core class $class in APK" >&2
        exit 1
    fi
done
if grep -Eq '(^lib/|\.so($|/))' "$OUT/apk-entries.txt"; then
    echo "FAIL: APK contains native libraries or a lib/ directory" >&2
    exit 1
fi
{
    echo "No lib/ entries or .so files in APK."
    echo "ABI-neutral Java/Dex placeholder; no ARM64 native engine is present or tested."
} > "$OUT/abi.txt"
(cd "$OUT" && sha256sum "$(basename "$APK")" > SHA256SUMS.txt && sha256sum -c SHA256SUMS.txt)
echo "PASS: signature, alignment, package, SDK, launcher, permission-free manifest, honest UI text, core classes and no native libraries"
