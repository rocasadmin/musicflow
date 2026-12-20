# MusicFlow

**Build the best music collection — not just download songs.**

MusicFlow is a free, open-source Android project focused on personal music libraries, original audio quality, intelligent organization and verified artwork. Maintained independently by [rocasadmin](https://github.com/rocasadmin).

[![GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue)](https://github.com/rocasadmin/musicflow/blob/main/LICENSE)
[![Project status](https://img.shields.io/badge/Status-In%20development-orange)](https://github.com/rocasadmin/musicflow/tree/musicflow/independent)

## Our goals
- Preserve the best available source audio without unnecessary recompression; distinguish lossless sources from transcoded lossy audio.
- Organize authorized individual downloads and playlists, with original album information and artwork.
- Support Opus, FLAC and AAC with verified metadata and audio integrity.
- Offer intelligent recording matching and quality suggestions through local AI and free, permitted sources.
- Keep downloads free, without mandatory subscriptions or feature paywalls.

## Downloads and development
MusicFlow is currently in active development. The independent v0.1.0 architecture is not yet release-ready; features above are goals, not claims of completed integration.

- [Releases](https://github.com/rocasadmin/musicflow/releases) — verified public releases will appear here when available. Do not install an upstream APK as MusicFlow.
- [Current Android development](https://github.com/rocasadmin/musicflow/tree/musicflow/development) — interim test candidate.
- [Independent v0.1.0 development](https://github.com/rocasadmin/musicflow/tree/musicflow/independent) — new architecture and audio-quality policy.
- [Build and test history](https://github.com/rocasadmin/musicflow/actions).

## Support MusicFlow
MusicFlow is intended to remain free for everyone. If you enjoy it, you can help by sharing feedback, testing permitted audio sources, reporting reproducible issues, or voluntarily supporting development. Optional donations will support maintenance, testing and documentation; they will never be required for access to the app or its music features.

Official MusicFlow donation links will be published here only after the receiving account is verified. **No payment is requested at this time.** See [support policy](SUPPORT.md).

## License and acknowledgments
MusicFlow is independently maintained, not affiliated with or endorsed by Seal. The initial source baseline was [JunkFood02/Seal](https://github.com/JunkFood02/Seal) at commit [5a4f5fb](https://github.com/JunkFood02/Seal/commit/5a4f5fb920e668424b4ffffa321d36f269c2e019). Its contributor credits, copyright notices and GPL-3.0 obligations are retained. MusicFlow's own additions are distributed under GPL-3.0; see [LICENSE](LICENSE) and [ACKNOWLEDGMENTS.md](ACKNOWLEDGMENTS.md).

Use MusicFlow only with content and sources you are authorized to access, download and organize. No DRM circumvention or entitlement to copyrighted material is implied.

---

## Español

**La filosofía de MusicFlow es tener la mejor colección musical posible, no simplemente descargar canciones.** Una app gratuita y de código abierto para Android, enfocada en preservar la calidad del audio, organizar bibliotecas y encontrar metadatos y carátulas verificables. Las aportaciones serán voluntarias; nunca serán necesarias para descargar ni usar la aplicación. El proyecto sigue en desarrollo, con versiones públicas únicamente cuando superen las pruebas.

## Technical candidate notes


## Candidate features
- Standard authorized audio download and playlist processing using the yt-dlp engine.
- Optional original-album mode for ordinary new MP3/M4A downloads: MusicBrainz release matching, Cover Art Archive front artwork, verified stream-copy tagging, file names derived from title/artist, and playlist ordering prefixes. Private modes, clips, subtitle workflows and ambiguous results use normal download behavior.
- Existing-file organizer: choose MP3/M4A documents and preview matches, then choose a destination and create verified corrected copies. Originals are never modified.
- Missing or ambiguous metadata does not justify guessing. Artwork may be absent. Tags and artwork are retrieved from public MusicBrainz and Cover Art Archive services; only use content you have permission to download and organize.

## Use the debug candidate
Enable Settings → Format → Audio → Convert audio to MP3 or M4A → Embed metadata → Original album metadata. The separate organizer is available in Settings → Organize existing music. The feature sends title and artist to MusicBrainz and uses release-specific Cover Art Archive artwork.

The project is currently in development: synthetic core checks and an Android 15 emulator test with synthetic MP3 and cover artwork passed; live-service and physical-device validation remain pending. Android 8/API 26+ is required for discography and organizer features. Debug signing from CI is for testing only and may differ between runs.

## Build
JDK 21 and Android SDK 35 are required.
```sh
./gradlew :app:assembleGenericDebug
```
See [standalone metadata core](musicflow-core/README.md) and [GNU GPL v3](LICENSE). Upstream source baseline: 5a4f5fb920e668424b4ffffa321d36f269c2e019. The upstream README is preserved in the upstream history. All original upstream contributor notices remain applicable.

## v0.0.8 artwork
Original release (1200 then 500), same album release group, other official editions of that group, independently verified public-domain/CC0 Wikimedia Commons cover, then an official single for the exact recording. A bounded in-memory cache avoids repeat successful lookups. The original album tags remain unchanged even if a single cover is used. If no trusted cover is found, the existing thumbnail is retained. The selected JPEG is stream-copied and its embedded bytes are verified before finalization. No paid AI API is used; no invented artwork. Wikimedia coverage is limited to confirmed cover categories and public-domain/CC0 images. Use only artwork and audio you are authorized to use.

## v0.0.9 local AI (optional)
Settings → Format → Original album metadata → Local AI artwork ranking. MiniLM is executed on the device via ONNX Runtime, with no inference API or credentials. The build downloads the pinned 23 MB quantized model and its vocabulary from Hugging Face; checksum verification is mandatory. The model ranks eligible releases/singles and can check a tightly constrained alternate album group (exact recording and artist, compatible date, exact album title or edition suffix). It does not create pictures, infer recording identity, or query a search engine. If disabled or unavailable, use the v0.0.8 deterministic lookup. Model: sentence-transformers/all-MiniLM-L6-v2, revision 826711e54e001c83835913827a843d8dd0a1def9, Apache-2.0 (license in APK). Model is primarily English; ranking is not proof of correct cover. A larger APK is expected. To build locally use JDK21, SDK35, bash, curl and Python3 with network access to Hugging Face and Maven Central. No paid AI infrastructure.
