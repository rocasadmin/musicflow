# MusicFlow M01 — acquisition lab 0.1.0-lab.1

Standalone Android app (package com.rocasadmin.musicflow.m01, API 29–35). Does not alter or install over Alpha 5.

- Internet Archive: explicitly open-licensed audio items only; audio files, declared format and estimated bitrate from bytes/duration. 
- Wikimedia Commons: open-license or declared public-domain audio; format and file size when available.
- Jamendo: optional personal developer client ID, only tracks with audiodownload_allowed and returned HTTPS download URL. Requests FLAC, high-quality VBR MP3 and Ogg variants; available format is provider-declared until verified.
- Audius: public discovery results; official original download only if the API explicitly declares it downloadable, ungated and with supported original format. Otherwise links to track pages. No streaming extraction. Other catalogs open official searches only.
- Local file import; selected audio downloaded or copied without conversion. Verifies nonempty file, expected byte count when available, SHA-256 and audio packet readability via MediaExtractor. Writes a JSON result beside original in Downloads/MusicFlow M01.
- No full decode certification, authentication, master verification, tagging, playlist queue, conversion, art, or other modules. Actual provider connectivity and Android 15 acceptance must be tested on device.

Build: Android SDK platform 35 and build-tools 35.0.0 + JDK 21, bash m01-lab/build.sh. CI validates policy tests, build, package and signature. Debug key generated per build; successive builds may need uninstall/reinstall (back up files if asked).
