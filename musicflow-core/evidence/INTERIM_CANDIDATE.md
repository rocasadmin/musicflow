# Interim candidate — not validated for release

Baseline: `c17db38985d2ac842735035f2c5737e1555f6cc0` (alpha.1).
The separate local investigation is at `4fa7ded111f06f03d010d1f34713225460b64fd0`.
This candidate intentionally starts before the 0.18.1 engine pin; merging it
without reconciling the branch would revert that pin from `musicflow/independent`.

The ordinary original-audio path keeps `bestaudio`, no transcoding and
`--no-overwrites`. When the source's artist and track are present and its
original title exactly matches the track, the default filename becomes
`artist - title [id].ext`. Other titles, including titles with additional live,
remix or version information, keep the configured original template.
Existing custom templates are unchanged. Metadata is not invented or written
into the audio by this path. Optional conversions remain separate and retain
their alpha.1 behavior; their overwrite and audio-identity properties have not
been established here. Renaming changes the path used for new downloads:
deduplication against files saved by earlier versions is not verified.

The AI model is no longer downloaded or packaged, and the discography/AI
controls and organizer entry are hidden; the ordinary download path no longer
invokes discography enrichment, even if an old preference was enabled.
Legacy code and its ONNX dependency remain in the source/build; no claim is
made that the package is free of unused AI libraries.

## Evidence and remaining gates

- The standalone Java core suite, including naming edge cases and original
  audio policy checks, passed locally with `javac --release 17`.
- An Android test for the pinned
  [MDN audio example](https://github.com/mdn/webaudio-examples/blob/5582dbc39f241117c27c516b21243b041dc69fcb/audio-param/viper.ogg)
  checks the downloaded bytes and Android-reported duration. The repository
  publishes it under [CC0](https://github.com/mdn/webaudio-examples/blob/5582dbc39f241117c27c516b21243b041dc69fcb/LICENSE).
  This test has **not** been run on Android and does not exercise the app queue.
- This environment had no Android SDK, adb, emulator or FFmpeg. No candidate
  APK, debug signature, package identity, SHA-256, playback, device download
  or queue/retry/restart regression has been verified. CI allowance and overage
  could not be inspected with the session's permissions; no new CI was run.
- Some individual downloads reportedly return HTTP 403. No cause or fix has
  been confirmed, and this candidate must not bypass access restrictions.
- The alpha.1 baseline was reported partially verified on Android by the user;
  that report does not validate these changes. Neither this branch nor an
  existing alpha.1 APK should be represented as a verified interim release.

## Reproduce after provisioning a suitable Android environment

```sh
mkdir -p /tmp/musicflow-core
javac --release 17 -d /tmp/musicflow-core $(find musicflow-core/src -name '*.java')
java -cp /tmp/musicflow-core musicflow.audio.OriginalAudioPolicyTest
./gradlew --no-daemon :app:connectedGenericDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.junkfood.seal.MusicFlowDeviceTest
./gradlew --no-daemon :app:assembleGenericDebug
```

Before delivery, verify the ARM64 APK's identity, debug signing fingerprint and
SHA-256, source-byte preservation, real playback, authorized download,
no-overwrite behavior, and persistent queue/retry behavior on Android 15 ARM64.
Debug signatures may differ from existing installations and prevent upgrades.
