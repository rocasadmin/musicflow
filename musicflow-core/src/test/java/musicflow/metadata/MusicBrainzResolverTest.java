// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;

import java.io.IOException;
import java.util.*;
import static musicflow.metadata.RecordingMatcher.Input;
import static musicflow.metadata.MusicBrainzResolver.Status;

public class MusicBrainzResolverTest {
    static final String R="00000000-0000-4000-8000-000000000001", A="00000000-0000-4000-8000-000000000002", B="00000000-0000-4000-8000-000000000003";
    static final Input INPUT=new Input("Example Song (Official Video)","Example Artist - Topic",180000);
    static int passed;
    static String rec(String id,String length){
        return "{\"id\":\""+id+"\",\"title\":\"Example Song\",\"length\":"+length+",\"artist-credit\":[{\"name\":\"Example Artist\",\"joinphrase\":\"\"}]}";
    }
    static String search(int count,int offset,String entries){
        return "{\"count\":"+count+",\"offset\":"+offset+",\"recordings\":["+entries+"]}";
    }
    static String album(String id,String date,String secondary,String trackCount,String recording){
        return "{\"id\":\""+id+"\",\"title\":\"Example Album\",\"status\":\"Official\",\"date\":\""+date+"\",\"release-group\":{\"primary-type\":\"Album\",\"secondary-types\":["+secondary+"]},\"media\":[{\"track-count\":"+trackCount+",\"tracks\":[{\"position\":1,\"recording\":{\"id\":\""+recording+"\"}}]}]}";
    }
    static String releases(int count,int offset,String entries){
        return "{\"release-count\":"+count+",\"release-offset\":"+offset+",\"releases\":["+entries+"]}";
    }
    static MusicBrainzResolver.Resolution resolve(String... responses)throws Exception{
        Queue<String> queue=new ArrayDeque<>(List.of(responses));
        return new MusicBrainzResolver((MusicBrainzResolver.JsonSource)url->{if(queue.isEmpty())throw new AssertionError("Unexpected request");if(!url.startsWith("https://musicbrainz.org/ws/2/"))throw new AssertionError();return queue.remove();}).resolve(INPUT);
    }
    static void check(boolean value,String name){if(!value)throw new AssertionError(name);passed++;System.out.println("PASS "+name);}
    static void bad(String json)throws Exception{try{BoundedJson.parse(json);throw new AssertionError(json);}catch(IOException expected){passed++;}}
    public static void main(String[] args)throws Exception{
        String s=search(1,0,rec(R,"180000")),a=album(A,"1987-05-04","","1",R);
        var match=resolve(s,releases(1,0,a));
        check(match.status()==Status.MATCHED&&match.candidate().releaseId().equals(A)&&match.candidate().track()==1,"maps recording, album, year and track");
        check(resolve(s,releases(2,0,album(B,"1985","\"Compilation\"","1",R)+","+a)).candidate().releaseId().equals(A),"exclude compilation");
        check(resolve(search(2,0,rec(R,"180000")),search(2,1,rec(B,"180000"))).status()==Status.REVIEW,"competing recordings across pages");
        check(resolve(search(2,0,rec(R,"180000")),search(2,1,rec(R,"180000"))).status()==Status.REVIEW,"duplicate recording across pages");
        check(resolve(search(301,0,rec(R,"180000"))).status()==Status.REVIEW,"bounded search");
        check(resolve(search(1,0,rec(R,"null"))).status()==Status.REVIEW,"unknown duration");
        check(resolve(search(0,0,"")).status()==Status.NO_MATCH,"empty result");
        check(resolve(s,releases(2,0,a),releases(2,1,"")).status()==Status.REVIEW,"incomplete release pagination");
        check(resolve(s,releases(1,0,album(A,"1987","","2",R))).status()==Status.REVIEW,"truncated release track list");
        check(resolve(s,releases(1,0,album(A,"1987","","1",B))).status()==Status.REVIEW,"wrong recording track");
        check(resolve(s,releases(1,0,album(A,"1987-02-30","","1",R))).status()==Status.REVIEW,"invalid date");
        check(resolve(s,releases(2,0,a+","+album(B,"1987","","1",R))).status()==Status.REVIEW,"competing releases in same year");
        check(resolve(s,releases(2,0,album(B,"1990","","1",R)),releases(2,1,a)).candidate().releaseId().equals(A),"complete release pagination and oldest album");
        check(BoundedJson.parse("{\"x\":\"Björk \\uD83D\\uDE00\"}") instanceof Map,"Unicode");
        bad("{\"x\":1,\"x\":2}");bad("[1,]");bad("01");bad("\"\\uD800\"");bad("{} garbage");bad("[".repeat(60)+"0"+"]".repeat(60));
        System.out.println(passed+" new checks passed");
    }
}
