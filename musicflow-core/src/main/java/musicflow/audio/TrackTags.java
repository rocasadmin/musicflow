// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.audio;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import musicflow.metadata.RecordingMatcher;

/** Deterministic per-track metadata. Missing values are not invented. */
public final class TrackTags {
    private TrackTags() {}
    private static final Pattern NOISE = Pattern.compile(
        "(?i)\\s*(?:[\\[(]\\s*(?:official (?:music )?video|official audio|music video|lyrics?|lyric video|hd|4k|visualizer)\\s*[\\])]|[-–—|]\\s*(?:official (?:music )?video|official audio|lyrics?|lyric video|hd|4k|visualizer))\\s*$");
    private static final Pattern SPLIT = Pattern.compile("\\s+[-–—]\\s+");
    private static final Pattern VERSION = Pattern.compile("(?i)\\b(live|acoustic|remaster(?:ed)?|remix|instrumental|demo|radio edit|alternate|cover|karaoke|extended|mono|stereo|session|version|edit)\\b");

    public record Tags(String artist, String title, String album, String year, String track, String genre) {
        public Map<String,String> values() {
            Map<String,String> out = new LinkedHashMap<>();
            out.put("title", title); out.put("artist", artist); out.put("album", album);
            out.put("date", year); out.put("track", track); out.put("genre", genre);
            out.entrySet().removeIf(e -> e.getValue() == null || e.getValue().isBlank());
            return out;
        }
        public String fileStem() {
            return artist == null || title == null ? null : component(artist) + " - " + component(title);
        }
        public Tags withMatch(RecordingMatcher.Candidate match) {
            if (match == null) return this;
            return new Tags(match.artist(), match.title(), match.album(), Integer.toString(match.year()),
                Integer.toString(match.track()), genre);
        }
    }
    private static String clean(String s) {
        if (s == null || s.isBlank() || s.length() > 512 || s.chars().anyMatch(Character::isISOControl)) return null;
        s = s.trim();
        return s.equalsIgnoreCase("NA") || s.equalsIgnoreCase("null") ? null : s;
    }
    public static String stripNoise(String s) {
        s = clean(s);
        if (s == null) return null;
        String previous;
        do { previous = s; s = NOISE.matcher(s).replaceFirst("").trim(); }
        while (!previous.equals(s));
        return clean(s);
    }
    public static Tags from(String videoTitle, String artist, String track, String uploader,
                            String album, String year, String releaseDate, String trackNumber, String genre) {
        String title = stripNoise(videoTitle), original = title;
        artist = clean(artist); track = stripNoise(track); uploader = clean(uploader);
        if (artist == null && uploader != null && uploader.toLowerCase(Locale.ROOT).endsWith(" - topic"))
            artist = clean(uploader.substring(0, uploader.length() - 8));
        if (title != null) {
            String[] split = SPLIT.split(title, 2);
            if (split.length == 2) {
                String prefix = clean(split[0]), suffix = clean(split[1]);
                if (artist == null && prefix != null && suffix != null) artist = prefix;
                if (artist != null && prefix != null && RecordingMatcher.artistKey(prefix).equals(RecordingMatcher.artistKey(artist)))
                    title = suffix;
            }
        }
        if (track != null) {
            // Structured track data can omit a meaningful live/remix/remaster qualifier.
            if (title == null || !VERSION.matcher(title).find() || RecordingMatcher.titleKey(title).equals(RecordingMatcher.titleKey(track)))
                title = track;
        }
        if (title == null) title = original;
        year = clean(year); releaseDate = clean(releaseDate); trackNumber = clean(trackNumber);
        if (year == null && releaseDate != null && releaseDate.matches("[0-9]{8}")) year = releaseDate.substring(0,4);
        if (year != null && !year.matches("[12][0-9]{3}")) year = null;
        if (trackNumber != null && !trackNumber.matches("[1-9][0-9]{0,3}")) trackNumber = null;
        return new Tags(artist, title, clean(album), year, trackNumber, clean(genre));
    }
    private static String component(String s) {
        String result = RecordingMatcher.safeComponent(s);
        while (result.getBytes(StandardCharsets.UTF_8).length > 100)
            result = result.substring(0, result.offsetByCodePoints(result.length(), -1));
        return result;
    }
}
