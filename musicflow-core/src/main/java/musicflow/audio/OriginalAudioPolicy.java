// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.audio;

import java.util.List;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/** The default download policy never asks the engine to re-encode audio.
 *  The adapter must pass these arguments individually (never through a shell).
 *  A source without an audio-only stream needs an explicit, separately tested
 *  stream-copy fallback, not an implicit lossy conversion.
 */
public final class OriginalAudioPolicy {
    private OriginalAudioPolicy() {}

    public static final String FORMAT = "bestaudio";
    public static final String PATH_MARKER = "MUSICFLOW_FINAL_PATH:";
    public static final String PATH_PRINT = "after_move:" + PATH_MARKER + "%(filepath)j";
    public static final String NORMALIZED_OUTPUT =
            "%(artist)s - %(title)s [%(id)s].%(ext)s";

    /** Normalize only when source title confirms both metadata fields without losing qualifiers. */
    public static boolean canNormalizeName(String artist, String track, String title) {
        if (artist == null || track == null || title == null) return false;
        if (artist.trim().isEmpty() || track.trim().isEmpty() || title.trim().isEmpty()) return false;
        if (!artist.equals(artist.trim()) || !track.equals(track.trim())) return false;
        if ((artist + " - " + track).getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 180)
            return false;
        return title.equals(track);
    }

    public static List<String> downloadArguments(boolean playlist) {
        return Arrays.asList("--format", FORMAT, playlist ? "--yes-playlist" : "--no-playlist",
                "--extract-audio", "--audio-format", "best",
                "--postprocessor-args", "ExtractAudio+ffmpeg_o:-c:a copy",
                "--no-overwrites", "--print", PATH_PRINT, "--no-simulate", "--progress");
    }

    /** Return only a real, nonempty final path underneath the selected root. */
    public static File verifiedOutput(File root, String reportedPath) throws IOException {
        if (reportedPath == null || reportedPath.trim().isEmpty()) throw new IOException("No output reported");
        File input = new File(reportedPath);
        if (!input.isAbsolute()) throw new IOException("Output path not absolute");
        File canonicalRoot = root.getCanonicalFile();
        File target = input.getCanonicalFile();
        if (!target.getPath().startsWith(canonicalRoot.getPath() + File.separator)
                || !target.isFile() || target.length() <= 0)
            throw new IOException("Missing or out-of-directory audio output");
        String name = target.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".webm") || name.endsWith(".part") || name.endsWith(".tmp") || name.endsWith(".ytdl"))
            throw new IOException("Incomplete audio output");
        return target;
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
