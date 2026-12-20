# MusicFlow Independent — v0.1.0 product contract
Approved by Enrique Reyes, 2026-12-20, Mazatlán.
**La filosofía de MusicFlow será tener la mejor colección musical posible, no simplemente descargar canciones.**

## Scope and constraints
- Work only in rocasadmin/musicflow, branch musicflow/independent; preserve the v0.0.10 development lineage as a fallback. Never modify ROCAS 2.0 or upstream repositories.
- Build an original, music-first Android interface using Kotlin/Compose and a narrow engine adapter for yt-dlp, Python, FFmpeg and a supported JavaScript runtime (evaluate QuickJS + yt-dlp-ejs, validate on target ABIs before claiming support). Keep the engine independently updateable with version pinning, integrity verification, rollback and user-visible diagnostics. No paid services or extra charges; use free CI within existing allowances and prioritize ROCAS 2.0 quota. Maintain GPL-3.0 and all third-party notices for reused code.
- Supported downloads must be authorized by the user and source; no DRM bypass or claims that all platforms permit downloads. No credentials in repository or logs.

## Audio quality: non-negotiable
- Default to the best available original audio stream. Do not force MP3, downsample, normalize destructively or transcode by default. Compare source formats using codec, bitrate, sample rate, source provenance and channel information; when uncertain expose available formats rather than invent quality rankings. A lossy source converted to FLAC does NOT become lossless.
- True lossless FLAC when verifiable; retain original Opus/AAC or other supported stream when optimal. Optional compatibility conversions require explicit selection. Support embedded artist/title/album/year/track/cover in Opus/FLAC and AAC as applicable. Use lossless container/tag operations; verify unchanged audio essence (decoded PCM or packet identity as appropriate), playback and cover replacement.
- Recognize original recording by MusicBrainz and local MiniLM, prefer original album artwork then official single, cache results. Do not fabricate covers or metadata. If enrichment fails publish untouched source audio with a visible warning, never strand it in staging.
- Offer better quality candidate search only across authorized sources and distinguish studio/live/remaster/cover, label confidence, preserve original if not confident. Do not misrepresent bitrate as objective fidelity.

## Five functional screens
1. Inicio/Descargas: paste or share a URL; show queue, real progress, final location, actionable errors, retries, cancellation.
2. Playlists: preview, select all or tracks, ordered filenames, deduplication; persist task state.
3. Biblioteca: read authorized folders with Android permissions, view metadata/cover/codec, share/open audio.
4. Optimización: suggest improved versions and safely enrich existing local files after preview and explicit approval of replacements.
5. Configuración: quality policy, download directory, network, engine diagnostic/update, about/licenses; hide sponsor and unrelated Seal UI. Keep attribution, no upstream auto-update or link that installs Seal.

## Delivery gates
- Unit and Android instrumentation tests for menu navigation, real single and playlist downloads of permitted test material, output existence and playback, retry/error and cancellation, persistence across app restart, audio identity before/after tagging for Opus/FLAC/AAC, verified cover and fallback, duplicate protection, ABI-specific JS engine diagnostic.
- Test at least an authorized publicly available fixture and document explicit limitations if external service blocks access. Synthetic tests alone do not establish live service compatibility. Verify debug APK package/version, signature fingerprint and SHA-256; use a stable signing strategy without exposing signing keys, disclose reinstall risk when applicable.
- Publish source and checkpoints, CI links and actual measured evidence. Do not mark production-ready until gates pass. Email only the verified installable APK link (Library or verified free artifact) to enrique.iotech@gmail.com, with version, SHA256, supported ABI, known limitations, and upgrade/signature instructions; confirm Sent. Stop delivery automation after successful delivery, not before.
