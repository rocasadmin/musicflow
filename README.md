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
