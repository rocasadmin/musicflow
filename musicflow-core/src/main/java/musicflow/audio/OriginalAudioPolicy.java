// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.audio;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The default download policy never asks the engine to re-encode audio.
 *  The adapter must pass these arguments individually (never through a shell).
 *  A source without an audio-only stream needs an explicit, separately tested
 *  stream-copy fallback, not an implicit lossy conversion.
 */
public final class OriginalAudioPolicy {
    private OriginalAudioPolicy() {}

    public static List<String> downloadArguments(boolean playlist) {
        return List.of("--format", "bestaudio", playlist ? "--yes-playlist" : "--no-playlist",
                "--no-overwrites", "--print", "after_move:filepath", "--no-simulate");
    }

    public enum Fidelity { LOSSLESS_CODEC, LOSSY_CODEC, UNKNOWN }

    public static Fidelity codecFidelity(String codec) {
        if (codec == null) return Fidelity.UNKNOWN;
        String normalized = codec.trim().toLowerCase(Locale.ROOT);
        if (Set.of("flac", "alac", "wavpack", "ape", "tta").contains(normalized)
                || normalized.startsWith("pcm_")) return Fidelity.LOSSLESS_CODEC;
        if (Set.of("opus", "vorbis", "aac", "mp3", "ac3", "eac3").contains(normalized)
                || normalized.startsWith("mp4a.")) return Fidelity.LOSSY_CODEC;
        return Fidelity.UNKNOWN;
    }

    /** Lossless codec alone does NOT establish that the original master was lossless. */
    public static boolean canLabelSourceLossless(String codec, boolean verifiedLosslessProvenance) {
        return verifiedLosslessProvenance && codecFidelity(codec) == Fidelity.LOSSLESS_CODEC;
    }
}
