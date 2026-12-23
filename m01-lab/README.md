# MusicFlow M01 — acquisition lab 0.1.0-lab.1

Standalone Android app (package com.rocasadmin.musicflow.m01, API 29–35). Does not alter or install over Alpha 5.

- Internet Archive: explicitly open-licensed audio items only; audio files, declared format and estimated bitrate from bytes/duration. 
- Wikimedia Commons: open-license or declared public-domain audio; format and file size when available.
- Jamendo: optional personal developer client ID, only tracks with audiodownload_allowed and returned HTTPS download URL. Requests FLAC, high-quality VBR MP3 and Ogg variants; available format is provider-declared until verified.
- Audius: public discovery results; official original download only if the API explicitly declares it downloadable, ungated and with supported original format. Otherwise links to track pages. No streaming extraction. Other catalogs open official searches only.
- Local file import; selected audio downloaded or copied without conversion. Verifies nonempty file, expected byte count when available, SHA-256 and audio packet readability via MediaExtractor. Writes a JSON result beside original in Downloads/MusicFlow M01.
- No full decode certification, authentication, master verification, tagging, playlist queue, conversion, art, or other modules. Actual provider connectivity and Android 15 acceptance must be tested on device.

Build: Android SDK platform 35 and build-tools 35.0.0 + JDK 21, bash m01-lab/build.sh. CI validates policy tests, build, package and signature. Debug key generated per build; successive builds may need uninstall/reinstall (back up files if asked).

## BitTorrent investigation — not implemented

The existing APK is **not** a BitTorrent candidate. It has no torrent engine,
magnet or torrent-file import, selective transfer, persistent torrent queue, or
peer-sharing controls. Do not use its signature or checksum as evidence for
the requested torrent APK.

Component evaluation (upstream claims, not device-test results):

- [libtorrent4j 2.1.0-39](https://github.com/aldenml/libtorrent4j/releases/tag/v2.1.0-39):
  MIT-licensed Java/SWIG binding; its [upstream README](https://github.com/aldenml/libtorrent4j/blob/master/README.md)
  lists Android `arm64-v8a`, file selection and fast resume. The release
  states Android API 28 minimum and identifies NDK 29, OpenSSL and Boost.
  It is the preferred engine candidate, **not an integrated dependency**.
  Before inclusion, verify the exact Maven artifacts, checksums, native ELF
  dependencies and 16 KiB page-size compatibility, and include all applicable
  upstream and transitive license notices. ARM64 availability alone does not
  establish Android 15 compatibility.
- [LibreTorrent 4.1.1](https://github.com/proninyaroslav/libretorrent/tree/4.1.1):
  GPL-3.0 Android application based on libtorrent4j; its release provides an
  ARM64 APK. It is a useful reference for lifecycle and selective-download
  behaviour, not a library adopted here.
- [FrostWire for Android](https://github.com/frostwire/frostwire/blob/master/android/README.md):
  GPL-3.0 application using its own jlibtorrent binding. Its Android build
  requires additional native components; its current build instructions target
  API 34. No component or indexer has been adopted.
- [Jackett](https://github.com/Jackett/Jackett): GPL-2.0 proxy with
  per-indexer translation to a common API. Only the separation of catalog
  adapters from the transfer engine is relevant here; neither Jackett nor its
  indexers are included.

For later reconciliation, a catalog boundary should accept title, artist and
album and return source, item ID, license/permission evidence and a torrent
reference without starting a transfer. Catalogs must be explicitly enabled and
authorized; Internet Archive item metadata and rights must be checked per item,
not inferred from the host. A separate engine boundary should resolve metadata
with a deadline and expose file indices, sizes and availability. Selection,
consent, Wi-Fi/upload policy and durable per-torrent/per-track state must be
established before starting peer communication. Piece verification does not
establish that a source is authorized or that audio is lossless.

Acceptance remains blocked on implementation and evidence: a pinned and
audited native engine; safe file selection and storage, integrity and media
inspection; persistent pause/resume and cancellation; an authorized multi-track
fixture and controlled seed covering corruption, duplicates, insufficient
space and invalid metadata; and a separately identified signed ARM64 APK
with CI manifest, ABI and SHA-256 evidence. Real authorized integration and
Android 15 ARM64 device acceptance have not been performed.
