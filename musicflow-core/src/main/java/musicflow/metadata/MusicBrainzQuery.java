// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Pure request construction; no network, credentials or private playlist URLs. */
public final class MusicBrainzQuery {
    private MusicBrainzQuery() {}
    private static String phrase(String value) {
        if (value == null || value.trim().isEmpty() || value.length() > 300 || value.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid search phrase");
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
    public static String recordingSearch(String title, String artist) {
        String query = "recording:" + phrase(title) + " AND artist:" + phrase(artist);
        return "https://musicbrainz.org/ws/2/recording?fmt=json&limit=100&query=" + encode(query);
    }
    private static String encode(String s) { try { return URLEncoder.encode(s, StandardCharsets.UTF_8.name()); } catch(java.io.UnsupportedEncodingException e) { throw new AssertionError(e); } }
    private static String mbid(String id) {
        if (id == null || !id.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) throw new IllegalArgumentException("Invalid MBID");
        return UUID.fromString(id).toString();
    }
    public static String releaseLookup(String id) {
        return "https://musicbrainz.org/ws/2/release/" + mbid(id) + "?fmt=json&inc=recordings+artist-credits+release-groups";
    }
    public static String frontCover(String id) {
        return "https://coverartarchive.org/release/" + mbid(id) + "/front-500";
    }
}
