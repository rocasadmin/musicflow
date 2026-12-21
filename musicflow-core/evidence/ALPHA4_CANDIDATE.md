# Alpha.4 candidate — 20 December 2026, Mazatlán

Base: 2c6622680bdd70a387e5a1cdcc9374c9320aabbf, alpha.3, reported by Enrique to download and play Opus correctly in AIMP on Android 15 ARM64. Enrique observed the reported 403 may have been caused by the pasted link; this is not proof all 403 errors are resolved.

Scope: retain unchanged yt-dlp/QuickJS and stream-copy extraction. Capture per-item metadata after_move (including playlist items), normalize title and artist without deleting rendition qualifiers, preserve unknown fields, optional existing MusicBrainz lookup with no AI, write fields with FFmpeg stream copy, compare compressed packet SHA-256 and read actual tags with FFprobe before publishing. Collision suffixes and fallback to original on processing failure. Existing files not bulk-modified; original album art for Opus not yet introduced. Metadata from a title convention is an inference, not a verified catalog match. Source artwork is retained when supported; no fabricated covers.
 
Local tests: TrackTagsTest passed using Java; synthetic Opus stream-copy remux on host FFmpeg preserved compressed packet SHA-256 71c8b87ba0ce2adcc59ed73af73cf89392d427a0b722cf9fca1d51028e5ed73f and FFprobe showed title, artist, album, date, track. Android CI/emulator and user acceptance pending.
