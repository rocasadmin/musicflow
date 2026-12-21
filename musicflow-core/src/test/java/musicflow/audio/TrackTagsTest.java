// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.audio;
public class TrackTagsTest {
    private static void eq(Object expected,Object actual) {
        if (!java.util.Objects.equals(expected,actual)) throw new AssertionError("Expected "+expected+" got "+actual);
    }
    public static void main(String[] args) {
        var a = TrackTags.from("Dirty Vegas - Days Go By (Official Video)",null,null,"Channel",null,null,null,null,null);
        eq("Dirty Vegas - Days Go By",a.fileStem()); eq("Days Go By",a.values().get("title")); eq(null,a.album());
        var b = TrackTags.from("Enola Gay (Remastered 2019)",null,"Enola Gay","Orchestral Manoeuvres in the Dark - Topic",null,null,null,null,null);
        eq("Orchestral Manoeuvres in the Dark - Enola Gay (Remastered 2019)",b.fileStem());
        var c = TrackTags.from("Artist - Song (Live) (Official Video)","Artist","Song",null,"Album",null,"19990101","2","Rock");
        eq("Artist - Song (Live)",c.fileStem()); eq("1999",c.year()); eq("2",c.track()); eq("Rock",c.genre());
        var d = TrackTags.from("Some video",null,null,"Random uploader",null,null,null,null,null);
        eq(null,d.artist()); eq(null,d.fileStem()); eq("Some video",d.title());
        var e = TrackTags.from("Artist - Song", "Artist", "Song",null,null,null,null,null,null);
        eq("Artist - Song",e.fileStem());
        var f = TrackTags.from("Artist: Foo - Song/Bar",null,null,null,null,null,null,null,null);
        eq("Artist_ Foo - Song_Bar",f.fileStem());
        System.out.println("TrackTagsTest PASS");
    }
}
