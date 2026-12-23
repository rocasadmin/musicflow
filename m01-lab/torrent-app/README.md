# MusicFlow M01 Torrent Lab

This is a **separate, UI-only debug APK**, package
`com.rocasadmin.musicflow.m01.torrent` (Android 10/API 29 or later,
target 35). It packages the standalone pure-Java torrent core but the UI is
not connected to it or to the existing M01 app. There is no
torrent engine, magnet or torrent import, networking, upload or download;
no transfer is performed. It requests no permissions. Its ABI-neutral Dex
contains **no native libraries**: running on an ARM64 device does not mean an
ARM64 engine is present. No Android device acceptance has been performed.

## Local build and verification

On Linux, install JDK 17 or 21, Android SDK platform `android-35` and
build-tools `35.0.0`, plus Bash, `zip`, `unzip`, and standard coreutils.
Set `ANDROID_HOME` (or `ANDROID_SDK_ROOT`) to the SDK directory, then from
the repository root run:

```sh
bash m01-lab/torrent-app/build.sh
```

The script compiles and runs the adjacent pure-Java torrent core's standalone
test programs on the JDK, compiles the core and app for Android, creates a fresh
debug key, signs the APK, and runs `verify.sh`. The ignored `deliverable/`
directory contains the APK, test output, SHA-256, signature and certificate report, manifest and
badging dumps, resource dump, Dex class and APK entry listings, and ABI evidence. To rerun
verification on that APK:

```sh
bash m01-lab/torrent-app/verify.sh m01-lab/torrent-app/deliverable/MusicFlow-M01-Torrent-Lab-debug.apk
```

Verification checks signing, alignment, package, SDK levels, launcher,
absence of declared permissions and native libraries, placeholder status text,
and presence of the adjacent core classes in the Dex. These are build-time
checks, not Android UI or transfer tests.
The build procedure is repeatable, but APK bytes and fingerprints are **not**
reproducible: a new debug key is generated and deleted on each build.
Different builds cannot update one another without uninstalling the previous
APK; do not use this key or APK for release. No deployment occurs in CI.
