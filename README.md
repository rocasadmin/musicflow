# MusicFlow

Independent GPL-3.0 Android fork of [JunkFood02/Seal](https://github.com/JunkFood02/Seal), designed for authorized audio downloads and personal music organization. Original upstream attribution and license remain in the repository. MusicFlow has its own application identity and artwork.

## Candidate features
- Standard authorized audio download and playlist processing inherited from Seal's yt-dlp engine.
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
