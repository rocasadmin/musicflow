// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Dependency-free core for MusicFlow. The provider layer must supply MusicBrainz
 * recording/release IDs and trustworthy durations in milliseconds. Never edits files.
 */
public final class RecordingMatcher {
    private RecordingMatcher() {}

    public record Input(String title, String artist, long durationMs) {}
    public record Candidate(String recordingId, String releaseId, String title,
                            String artist, long durationMs, String album,
                            int year, int track, boolean official, boolean compilation) {}
    public enum Status { MATCHED, AMBIGUOUS, NO_MATCH }
    public record Result(Status status, Candidate candidate, String reason) {}

    private static final Pattern NOISE = Pattern.compile(
        "(?i)\\s*[\\[(]\\s*(?:official (?:music )?video|official audio|lyrics?|lyric video|hd|4k|visualizer)\\s*[\\])]\\s*");
    private static final Pattern TRAILER = Pattern.compile(
        "(?i)\\s*[-–—|]\\s*(?:official (?:music )?video|official audio|lyrics?|lyric video|hd|4k|visualizer)\\s*$");
    private static final Pattern DIACRITIC = Pattern.compile("\\p{M}+");
    private static final Pattern PUNCT = Pattern.compile("[^\\p{L}\\p{N}]+");

    public static String titleKey(String title) {
        if (title == null) return "";
        return normalize(TRAILER.matcher(NOISE.matcher(title).replaceAll(" ")).replaceAll(""));
    }
    public static String artistKey(String artist) {
        if (artist == null) return "";
        return normalize(artist.replaceAll("(?i)\\s*-\\s*topic\\s*$", "")
                .replaceAll("(?i)VEVO$", ""));
    }
    private static String normalize(String v) {
        String normalized = DIACRITIC.matcher(Normalizer.normalize(v, Normalizer.Form.NFKD)).replaceAll("");
        normalized = normalized.toLowerCase(Locale.ROOT).replace("’", "'").replace("'", "");
        return PUNCT.matcher(normalized).replaceAll(" ").trim();
    }

    private static Set<String> variants(String key) {
        Set<String> result = new HashSet<>();
        for (String variant : Arrays.asList("live", "acoustic", "remaster", "remastered", "remix",
                                     "instrumental", "demo", "radio edit", "alternate", "cover",
                                     "karaoke", "extended", "mono", "stereo", "session")) {
            if ((" " + key + " ").contains(" " + variant + " ")) {
                result.add(variant.equals("remastered") ? "remaster" : variant);
            }
        }
        return result;
    }
    private static boolean nonblank(String value) { return value != null && !value.trim().isEmpty(); }

    public static Result match(Input input, Collection<Candidate> candidates) {
        Objects.requireNonNull(input);
        Objects.requireNonNull(candidates);
        String title = titleKey(input.title());
        String artist = artistKey(input.artist());
        if (title.isEmpty() || artist.isEmpty() || input.durationMs() <= 0)
            return new Result(Status.NO_MATCH, null, "Missing reliable title, artist or duration");
        Map<String,List<Candidate>> matches = new HashMap<>();
        for (Candidate c : candidates) {
            if (c == null || !nonblank(c.recordingId()) || !nonblank(c.releaseId())
                    || !nonblank(c.album()) || c.durationMs() <= 0 || c.year() < 1000
                    || !c.official() || c.track() < 1) continue;
            String candidateTitle = titleKey(c.title());
            if (!artist.equals(artistKey(c.artist())) || !title.equals(candidateTitle)) continue;
            if (!variants(title).equals(variants(candidateTitle))) continue;
            long delta = Math.abs(input.durationMs() - c.durationMs());
            // Music videos may include intros/outros; conservative by design.
            if (delta > Math.max(3000, Math.min(8000, input.durationMs() / 50))) continue;
            matches.computeIfAbsent(c.recordingId(), key -> new ArrayList<>()).add(c);
        }
        if (matches.isEmpty()) return new Result(Status.NO_MATCH, null, "No exact, verified recording");
        if (matches.size() != 1)
            return new Result(Status.AMBIGUOUS, null, "Several recordings fit; do not retag automatically");

        List<Candidate> releases = matches.values().iterator().next();
        Comparator<Candidate> preference = Comparator.comparing(Candidate::compilation)
              .thenComparingInt(Candidate::year);
        Candidate best = releases.stream().min(preference).orElseThrow(IllegalStateException::new);
        boolean releaseTie = releases.stream().anyMatch(c -> preference.compare(c,best) == 0
            && !c.releaseId().equals(best.releaseId()));
        if (releaseTie) return new Result(Status.AMBIGUOUS, null, "Several equally plausible original releases");
        if (best.compilation()) return new Result(Status.NO_MATCH, null, "No non-compilation official release");
        return new Result(Status.MATCHED, best, "Exact title and artist, compatible duration, unique earliest release");
    }

    /** Safe display/file component, not a filesystem path or automatic rename. */
    public static String safeComponent(String input) {
        if (input == null) return "Unknown";
        String safe = input.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_")
                .trim().replaceAll("[. ]+$", "");
        if (safe.trim().isEmpty() || safe.equals(".") || safe.equals("..")) return "Unknown";
        if (safe.matches("(?i)^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\\..*)?$")) safe = "_" + safe;
        int codePoints = safe.codePointCount(0, safe.length());
        if (codePoints > 100) safe = safe.substring(0, safe.offsetByCodePoints(0, 100));
        return safe;
    }
}
