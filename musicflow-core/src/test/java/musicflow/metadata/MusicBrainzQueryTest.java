package musicflow.metadata;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
public class MusicBrainzQueryTest {
    static int passed;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); passed++; }
    static void rejects(Runnable r) { try { r.run(); } catch (IllegalArgumentException e) { passed++; return; } throw new AssertionError(); }
    public static void main(String[] args) {
        String u = MusicBrainzQuery.recordingSearch("A & B", "Björk");
        check(u.startsWith("https://musicbrainz.org/ws/2/recording?fmt=json&limit=100&query="));
        check(URLDecoder.decode(u, StandardCharsets.UTF_8).endsWith("recording:\"A & B\" AND artist:\"Björk\""));
        check(URLDecoder.decode(MusicBrainzQuery.recordingSearch("x\" OR *", "a\\b"), StandardCharsets.UTF_8).endsWith("recording:\"x\\\" OR *\" AND artist:\"a\\\\b\""));
        rejects(() -> MusicBrainzQuery.recordingSearch("", "a"));
        rejects(() -> MusicBrainzQuery.recordingSearch("a\n", "b"));
        rejects(() -> MusicBrainzQuery.frontCover("../../x"));
        rejects(() -> MusicBrainzQuery.releaseLookup("1-1-1-1-1"));
        String id="76df3287-6cda-33eb-8e9a-044b5e15ffdd";
        check(MusicBrainzQuery.frontCover(id).equals("https://coverartarchive.org/release/"+id+"/front-500"));
        check(MusicBrainzQuery.releaseLookup(id).contains(id+"?fmt=json&inc=recordings+artist-credits+release-groups"));
        System.out.println(passed+" new tests passed");
    }
}
