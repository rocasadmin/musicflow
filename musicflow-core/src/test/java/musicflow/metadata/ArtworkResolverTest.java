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
        System.out.println(passed+" artwork resolver checks passed");
    }
}
