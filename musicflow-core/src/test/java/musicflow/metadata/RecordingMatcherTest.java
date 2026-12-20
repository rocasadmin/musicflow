// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;
import java.util.List;
import static musicflow.metadata.RecordingMatcher.*;

public class RecordingMatcherTest {
    static int count;
    static void check(boolean valid, String name) {
        if (!valid) throw new AssertionError(name);
        System.out.println("PASS " + name); count++;
    }
    static Candidate c(String rid, String release, String title, String artist, long duration,
                         int year, boolean official, boolean compilation) {
        return new Candidate(rid,release,title,artist,duration,"Example Album",year,9,official,compilation);
    }
    public static void main(String[] args) {
        Input in = new Input("Sweet Child O' Mine (Official Music Video)", "Guns N’ Roses - Topic", 356000);
        Candidate original = c("r1","a1","Sweet Child O' Mine","Guns N' Roses",356000,1987,true,false);
        Candidate reissue = c("r1","a2","Sweet Child O' Mine","Guns N' Roses",356001,2018,true,false);
        Candidate comp = c("r1","a3","Sweet Child O' Mine","Guns N' Roses",356000,1986,true,true);
        check(match(in,List.of(original)).status()==Status.MATCHED,"strip decoration and normalize apostrophes");
        check(match(in,List.of(reissue,original,comp)).candidate().releaseId().equals("a1"),"prefer non-compilation earliest release");
        check(match(in,List.of(c("r2","b","Sweet Child O' Mine (Live)","Guns N' Roses",356000,1988,true,false))).status()==Status.NO_MATCH,"do not mislabel live recording");
        check(match(in,List.of(c("r2","b","Sweet Child O' Mine","Tribute Band",356000,1988,true,false))).status()==Status.NO_MATCH,"reject wrong artist");
        check(match(in,List.of(c("r2","b","Sweet Child O' Mine","Guns N' Roses",280000,1988,true,false))).status()==Status.NO_MATCH,"reject incompatible duration");
        check(match(in,List.of(original,c("r2","b","Sweet Child O' Mine","Guns N' Roses",356500,1991,true,false))).status()==Status.AMBIGUOUS,"don't silently choose competing recordings");
        check(match(in,List.of(original,c("r1","b","Sweet Child O' Mine","Guns N' Roses",356000,1987,true,false))).status()==Status.AMBIGUOUS,"reject equal-ranked releases");
        check(match(in,List.of(comp)).status()==Status.NO_MATCH,"reject compilation-only match");
        check(match(in,List.of(c("r1","b","Sweet Child O' Mine","Guns N' Roses",356000,1987,false,false))).status()==Status.NO_MATCH,"reject unofficial release");
        check(match(new Input("Song","Artist",0),List.of(original)).status()==Status.NO_MATCH,"require known duration");
        check(safeComponent("../x/y").equals(".._x_y"),"remove path separators");
        check(safeComponent("..").equals("Unknown"),"reject parent-directory component");
        check(safeComponent("CON").equals("_CON"),"avoid reserved filenames");
        check(titleKey("Close to Me (Acoustic)").contains("acoustic"),"preserve version qualifier");
        System.out.println(count + " tests passed");
    }
}
