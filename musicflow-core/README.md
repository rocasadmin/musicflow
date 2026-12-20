# MusicFlow metadata core — v0.0.3

Independent, standalone Java prototype for authorized audio organization, derived project from [Seal](https://github.com/JunkFood02/Seal). The fork preserves the upstream GPL-3.0 license and attribution; source additions carry GPL-compatible licensing. Do not distribute under the Seal brand.

Baseline source commit: `5a4f5fb920e668424b4ffffa321d36f269c2e019`.
Imported source checkpoint SHA-256: `f4cae40429e6d4407925f31cda654a5a75796eb99393d4f63283d0bbb769977d`.
The six Java files and historical evidence have been imported under this dedicated directory. The original private planning document is not published.

## Current scope

- RecordingMatcher: conservative title, artist, duration and release matching; rejects competing recordings and equal-ranked editions.
- MusicBrainzQuery: URL construction, escaped search phrases and validated release IDs.
- MetadataTransport: HTTPS transport prototype with bounded response size, spacing, cache and retry behavior.
- Historical synthetic checks: 14 + 9 + 9 = 32, as recorded in evidence. These are not Android or live-service validation.
- No Android integration, downloadable APK, live API test, or automatic file editing yet.

## Build and test (standalone Java 17+)

From this directory:

```sh
mkdir -p /tmp/musicflow-core-classes
javac --release 17 -d /tmp/musicflow-core-classes $(find src -name '*.java')
for name in RecordingMatcherTest MusicBrainzQueryTest MetadataTransportTest; do
  java -cp /tmp/musicflow-core-classes musicflow.metadata.$name || exit 1
done
```

## Continuation

Implement fixture-based MusicBrainz JSON response mapping; preserve incomplete/ambiguous result handling and validate data before automatic matching. Do not infer an original release from a partial result. Where release track positions are missing, fetch release details before accepting a candidate. Then cover art transport, Android integration and secure tag writing. Address transport cancellation, total deadlines, safe caching, and Android compatibility before operational use. Historical access blockers in prior notes are superseded by this fork and development branch. No inherited release workflows should run without review. Use only authorized content, standard free resources, and an original application identity.
