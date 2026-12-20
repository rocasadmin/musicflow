// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.audio;

import java.util.List;

public class OriginalAudioPolicyTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        List<String> single = OriginalAudioPolicy.downloadArguments(false);
        List<String> playlist = OriginalAudioPolicy.downloadArguments(true);
        check(single.contains("bestaudio") && single.contains("--no-playlist"), "single audio only");
        check(playlist.contains("--yes-playlist") && !playlist.contains("--no-playlist"), "playlist audio only");
        for (List<String> options : List.of(single, playlist)) {
            check(!options.contains("--extract-audio") && !options.contains("--audio-format")
                    && !options.contains("--recode-video") && !options.contains("--audio-quality"), "no forced conversion");
            check(options.contains("--no-simulate") && options.contains("after_move:filepath"), "actual output");
            check(options.contains("--no-overwrites"), "no overwrite");
        }
        check(OriginalAudioPolicy.codecFidelity("opus") == OriginalAudioPolicy.Fidelity.LOSSY_CODEC, "opus lossy");
        check(OriginalAudioPolicy.codecFidelity("mp4a.40.2") == OriginalAudioPolicy.Fidelity.LOSSY_CODEC, "AAC lossy");
        check(OriginalAudioPolicy.codecFidelity("FLAC") == OriginalAudioPolicy.Fidelity.LOSSLESS_CODEC, "FLAC lossless codec");
        check(!OriginalAudioPolicy.canLabelSourceLossless("flac", false), "no unverified lossless claim");
        check(!OriginalAudioPolicy.canLabelSourceLossless("opus", true), "no lossy lossless claim");
        check(OriginalAudioPolicy.canLabelSourceLossless("flac", true), "verified lossless provenance");
        check(OriginalAudioPolicy.codecFidelity(null) == OriginalAudioPolicy.Fidelity.UNKNOWN, "unknown codec");
        System.out.println("OriginalAudioPolicyTest PASS");
    }
}
