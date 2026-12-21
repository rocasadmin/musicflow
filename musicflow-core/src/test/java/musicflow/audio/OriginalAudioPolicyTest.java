// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.audio;

import java.util.List;

public class OriginalAudioPolicyTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        List<String> single = OriginalAudioPolicy.downloadArguments(false);
        List<String> playlist = OriginalAudioPolicy.downloadArguments(true);
        check(single.contains("bestaudio") && single.contains("--no-playlist"), "single audio only");
        check(playlist.contains("--yes-playlist") && !playlist.contains("--no-playlist"), "playlist audio only");
        for (List<String> options : List.of(single, playlist)) {
            check(options.contains("--extract-audio") && options.contains("best") && options.contains("ExtractAudio+ffmpeg_o:-c:a copy")
                    && !options.contains("--recode-video") && !options.contains("--audio-quality"), "stream-copy extraction only");
            check(options.contains("--no-simulate") && options.contains(OriginalAudioPolicy.PATH_PRINT), "actual output");
            check(options.contains("--no-overwrites"), "no overwrite");
        }
        check(OriginalAudioPolicy.codecFidelity("opus") == OriginalAudioPolicy.Fidelity.LOSSY_CODEC, "opus lossy");
        check(OriginalAudioPolicy.codecFidelity("mp4a.40.2") == OriginalAudioPolicy.Fidelity.LOSSY_CODEC, "AAC lossy");
        check(OriginalAudioPolicy.codecFidelity("FLAC") == OriginalAudioPolicy.Fidelity.LOSSLESS_CODEC, "FLAC lossless codec");
        check(!OriginalAudioPolicy.canLabelSourceLossless("flac", false), "no unverified lossless claim");
        check(!OriginalAudioPolicy.canLabelSourceLossless("opus", true), "no lossy lossless claim");
        check(OriginalAudioPolicy.canLabelSourceLossless("flac", true), "verified lossless provenance");
        check(OriginalAudioPolicy.codecFidelity(null) == OriginalAudioPolicy.Fidelity.UNKNOWN, "unknown codec");
        check(OriginalAudioPolicy.canNormalizeName("Artist", "Song (Live Remix)", "Song (Live Remix)"), "preserve version");
        check(!OriginalAudioPolicy.canNormalizeName("Artist", "Song", "Artist - Song"), "do not duplicate artist");
        check(!OriginalAudioPolicy.canNormalizeName("Artist", "Song", "Song (Live)"), "do not lose qualifier");
        check(!OriginalAudioPolicy.canNormalizeName(null, "Song", "Song"), "missing artist");
        check(!OriginalAudioPolicy.canNormalizeName("Artist", "", "Song"), "missing track");
        check(!OriginalAudioPolicy.canNormalizeName(" Artist ", "Song", "Song"), "ambiguous artist");
        check(!OriginalAudioPolicy.canNormalizeName("Artist", "x".repeat(181), "x".repeat(181)), "long name");
        java.nio.file.Path root = java.nio.file.Files.createTempDirectory("musicflow-audio");
        java.io.File audio = root.resolve("source.opus").toFile();
        java.nio.file.Files.write(audio.toPath(), new byte[] {1, 2, 3});
        check(OriginalAudioPolicy.verifiedOutput(root.toFile(), audio.getAbsolutePath()).equals(audio.getCanonicalFile()), "actual final output");
        java.io.File missing = root.resolve("missing.opus").toFile();
        try { OriginalAudioPolicy.verifiedOutput(root.toFile(), missing.getAbsolutePath()); throw new AssertionError("missing output accepted"); }
        catch (java.io.IOException expected) {}
        java.io.File outside = java.nio.file.Files.createTempFile("outside-audio", ".opus").toFile();
        java.nio.file.Files.write(outside.toPath(), new byte[] {1});
        try { OriginalAudioPolicy.verifiedOutput(root.toFile(), outside.getAbsolutePath()); throw new AssertionError("outside path accepted"); }
        catch (java.io.IOException expected) {}
        outside.delete(); audio.delete(); root.toFile().delete();
        System.out.println("OriginalAudioPolicyTest PASS");
    }
}
