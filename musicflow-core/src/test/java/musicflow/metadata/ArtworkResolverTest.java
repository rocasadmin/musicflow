// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;
import java.util.*;
import java.io.IOException;

public class ArtworkResolverTest {
    static String id(int n){return String.format("00000000-0000-4000-8000-%012d",n);}
    static final String REC=id(1), ALBUM=id(2), GROUP=id(3), ALT=id(4), SINGLE=id(5), SG=id(6), WRONG=id(7);
    static final RecordingMatcher.Candidate MATCH=new RecordingMatcher.Candidate(REC,ALBUM,"Track","Artist",180000,"Album",1980,1,true,false);
    static final CoverArtClient.Cover COVER=new CoverArtClient.Cover("image/jpeg",new byte[]{1,2,3});
    static int passed;
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);passed++;System.out.println("PASS "+label);}
    static String edition(String release,String group,String type,String date,String status,String rec){
        return "{\"id\":\""+release+"\",\"status\":\""+status+"\",\"title\":\""+(type.equals("Album")?"Album":"Track")+"\",\"date\":\""+date+"\",\"release-group\":{\"id\":\""+group+"\",\"primary-type\":\""+type+"\",\"secondary-types\":[]},\"media\":[{\"tracks\":[{\"recording\":{\"id\":\""+rec+"\"}}]}]}";
    }
    static String page(String... editions){return "{\"release-count\":"+editions.length+",\"release-offset\":0,\"releases\":["+String.join(",",editions)+"]}";}
    static String album=edition(ALBUM,GROUP,"Album","1980","Official",REC);
    static String alt=edition(ALT,GROUP,"Album","1981","Official",REC);
    static String single=edition(SINGLE,SG,"Single","1979","Official",REC);
    static String other=edition(WRONG,id(8),"Single","1970","Official",id(9));
    public static void main(String[] args)throws Exception{
        List<String> calls=new ArrayList<>();int[] metadata={0};
        ArtworkResolver r=new ArtworkResolver(u->{metadata[0]++;return page(album,alt,single);},(i,g,l)->{calls.add(i+":"+g+":"+l);return i.equals(ALBUM)&&l?COVER:null;},c->true);
        check(r.resolve(MATCH).source().equals("original-release"),"original release first");
        check(metadata[0]==0&&calls.size()==1,"no extra queries on hit");
        check(r.resolve(MATCH)!=null&&calls.size()==1,"album cache hit");
        calls.clear();
        r=new ArtworkResolver(u->page(album,alt,single),(i,g,l)->{calls.add(i+":"+g);return i.equals(GROUP)&&g?COVER:null;},c->true);
        check(r.resolve(MATCH).source().equals("original-album-group"),"same album group fallback");
        check(!calls.contains(SINGLE+":false"),"single not queried before album");
        r=new ArtworkResolver(u->page(album,alt,single),(i,g,l)->i.equals(ALT)?COVER:null,c->true);
        check(r.resolve(MATCH).source().equals("alternate-album-edition"),"alternate exact album edition");
        calls.clear();
        r=new ArtworkResolver(u->page(album,alt,other,single),(i,g,l)->{calls.add(i);return i.equals(SINGLE)?COVER:null;},c->true);
        check(r.resolve(MATCH).source().equals("official-single"),"official exact recording single");
        check(!calls.contains(WRONG),"unrelated recording rejected");
        int length=calls.size();check(r.resolve(MATCH)!=null&&calls.size()==length,"single cached only for recording");
        r=new ArtworkResolver(u->page(album,edition(SINGLE,SG,"Single","1979","Bootleg",REC)),(i,g,l)->i.equals(SINGLE)?COVER:null,c->true);
        check(r.resolve(MATCH)==null,"unofficial single rejected");
        r=new ArtworkResolver(u->page(album,alt,single),(i,g,l)->i.equals(ALBUM)&&!l?COVER:null,c->true);
        check(r.resolve(MATCH).source().equals("original-release"),"500px fallback");
        r=new ArtworkResolver(u->page(album,alt,single),(i,g,l)->{if(i.equals(ALBUM))throw new IOException("HTTP");return i.equals(GROUP)?COVER:null;},c->true);
        check(r.resolve(MATCH).source().equals("original-album-group"),"HTTP failure falls through");
        r=new ArtworkResolver(u->page(album,alt,single),(i,g,l)->COVER,c->false);
        check(r.resolve(MATCH)==null,"invalid decoded image rejected");
        r=new ArtworkResolver(u->"{\"release-count\":10,\"release-offset\":0,\"releases\":[]}",(i,g,l)->i.equals(SINGLE)?COVER:null,c->true);
        check(r.resolve(MATCH)==null,"incomplete metadata avoids guessing");
        r=new ArtworkResolver(u->page(album,alt,single),(i,g,l)->{throw new InterruptedException();},c->true);
        try{r.resolve(MATCH);throw new AssertionError("expected cancel");}catch(InterruptedException e){check(true,"cancellation propagated");}
        r=new ArtworkResolver(u->page(album,alt,single),(i,g,l)->i.equals(SINGLE)?COVER:null,c->true,g->g.equals(GROUP)?COVER:null);
        check(r.resolve(MATCH).source().equals("wikimedia-verified-cover"),"independent album source before single");
        String wd="{\"results\":{\"bindings\":[{\"image\":{\"value\":\"http://commons.wikimedia.org/wiki/Special:FilePath/Example.jpg\"}}]}}";
        String commons="{\"query\":{\"pages\":[{\"imageinfo\":[{\"mime\":\"image/jpeg\",\"thumburl\":\"https://upload.wikimedia.org/wikipedia/commons/a/aa/Example.jpg\",\"extmetadata\":{\"LicenseShortName\":{\"value\":\"Public domain\"},\"Categories\":{\"value\":\"Album covers\"}}}]}]}}";
        byte[] jpg={(byte)255,(byte)216,(byte)255,0,0,0,0,0,0,0,0,0};
        var client=new CoverArtClient(u->new CoverArtClient.Reply(200,null,"image/jpeg",jpg));
        check(new WikimediaArtwork(client,u->u.contains("wikidata")?wd:commons).cover(GROUP)!=null,"Commons exact group and public-domain cover");
        check(new WikimediaArtwork(client,u->u.contains("wikidata")?wd:commons.replace("Public domain","CC BY-SA")).cover(GROUP)==null,"Commons skip license requiring attribution");
        check(new WikimediaArtwork(client,u->u.contains("wikidata")?wd:commons.replace("Album covers","Portraits")).cover(GROUP)==null,"Commons reject non-cover");
        String variant=edition(id(30),id(31),"Album","1981","Official",REC).replace("\"title\":\"Album\"","\"title\":\"Album Deluxe Edition\",\"artist-credit\":[{\"name\":\"Artist\"}]");
        String wrongArtist=variant.replace(id(30),id(32)).replace(id(31),id(33)).replace("\"name\":\"Artist\"","\"name\":\"Other\"");
        String wrongAlbum=variant.replace(id(30),id(34)).replace(id(31),id(35)).replace("Album Deluxe Edition","Different Album");
        List<String> probes=new ArrayList<>();
        r=new ArtworkResolver(u->page(album,variant,wrongArtist,wrongAlbum,single),(i,g,l)->{probes.add(i);return i.equals(id(30))||i.equals(SINGLE)?COVER:null;},c->true);
        check(r.resolve(MATCH,(q,t)->0.95).source().equals("ai-ranked-original-album"),"AI exact linked alternate group precedes single");
        check(!probes.contains(id(32))&&!probes.contains(id(34))&&!probes.contains(SINGLE),"AI cannot widen artist or album identity");
        r=new ArtworkResolver(u->page(album,variant,single),(i,g,l)->i.equals(id(30))||i.equals(SINGLE)?COVER:null,c->true);
        check(r.resolve(MATCH,(q,t)->Double.NaN).source().equals("official-single"),"unavailable model retains deterministic fallback");
        r=new ArtworkResolver(u->page(album,variant,single),(i,g,l)->i.equals(id(30))||i.equals(SINGLE)?COVER:null,c->true);
        check(r.resolve(MATCH,(q,t)->0.20).source().equals("official-single"),"low model confidence does not widen album search");
        String differentSingle=edition(id(40),id(41),"Single","1978","Official",REC).replace("\"title\":\"Track\"","\"title\":\"Other Side\"");
        List<String> rankedProbes=new ArrayList<>();
        r=new ArtworkResolver(u->page(album,differentSingle,single),(i,g,l)->{rankedProbes.add(i);return i.equals(SINGLE)||i.equals(id(40))?COVER:null;},c->true);
        check(r.resolve(MATCH,(q,t)->t.equals("Track")?0.99:0.15)!=null&&rankedProbes.contains(SINGLE)&&!rankedProbes.contains(id(40)),"AI ranks title-matching official single before unrelated single label");
        System.out.println(passed+" artwork resolver checks passed");
    }
}
