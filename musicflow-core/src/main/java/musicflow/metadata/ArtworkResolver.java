// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import static musicflow.metadata.RecordingMatcher.*;

/** Release identity is fixed by the verified recording. Only official linked releases are considered. */
public final class ArtworkResolver {
    @FunctionalInterface public interface ArtSource { CoverArtClient.Cover get(String id, boolean group, boolean large) throws IOException, InterruptedException; }
    @FunctionalInterface public interface ImageCheck { boolean valid(CoverArtClient.Cover image); }
    public record Found(CoverArtClient.Cover cover, String source) {}
    private record Edition(String id,String group,String type,String title,String date) {}
    private final MusicBrainzResolver.JsonSource metadata;
    private final ArtSource art;
    private final ImageCheck check;
    @FunctionalInterface public interface Alternative { CoverArtClient.Cover get(String group) throws IOException,InterruptedException; }
    private final Alternative alternative;
    private final Map<String,Found> cache=new LinkedHashMap<String,Found>(16,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<String,Found> e){return size()>16;}
    };
    public ArtworkResolver(MetadataTransport transport,CoverArtClient client,ImageCheck check){
        this(transport::getJson,(id,group,large)->group?client.group(id,large):large?client.frontLarge(id):client.front(id),check,new WikimediaArtwork(client)::cover);
    }
    public ArtworkResolver(MusicBrainzResolver.JsonSource metadata,ArtSource art,ImageCheck check){
        this(metadata,art,check,group->null);
    }
    public ArtworkResolver(MusicBrainzResolver.JsonSource metadata,ArtSource art,ImageCheck check,Alternative alternative){
        this.metadata=Objects.requireNonNull(metadata);this.art=Objects.requireNonNull(art);this.check=Objects.requireNonNull(check);this.alternative=Objects.requireNonNull(alternative);
    }
    public synchronized Found resolve(Candidate match)throws InterruptedException{
        String release=id(match.releaseId()),recording=id(match.recordingId());
        if(release==null||recording==null||!match.official()||match.compilation())return null;
        String albumKey="album:"+release, singleKey="single:"+release+":"+recording;
        Found found=cache.get(albumKey);if(found!=null)return found;
        found=cache.get(singleKey);if(found!=null)return found;
        found=attempt(release,false,"original-release");
        if(found!=null){cache.put(albumKey,found);return found;}
        List<Edition> editions;
        try{editions=editions(recording);}catch(IOException|IllegalArgumentException e){return null;}
        Edition original=null;
        for(Edition e:editions)if(e.id.equals(release)&&e.type.equals("Album")&&titleKey(e.title).equals(titleKey(match.album())))original=e;
        if(original!=null){
            found=attempt(original.group,true,"original-album-group");
            if(found!=null){cache.put(albumKey,found);return found;}
            int tested=0;
            for(Edition e:editions){
                if(!e.id.equals(release)&&e.group.equals(original.group)&&e.type.equals("Album")&&tested++<3){
                    found=attempt(e.id,false,"alternate-album-edition");
                    if(found!=null){cache.put(albumKey,found);return found;}
                }
            }
            found=alternative(original.group);
            if(found!=null){cache.put(albumKey,found);return found;}
        }
        // Exact recording relation, official single, no compilation/live/remix releases.
        // Prefer chronologically earliest single. Keep metadata of the original album unchanged.
        Set<String> groups=new HashSet<>();int tested=0;
        for(Edition e:editions){
            if(!e.type.equals("Single")||!groups.add(e.group)||tested++>=3)continue;
            found=attempt(e.id,false,"official-single");
            if(found==null)found=attempt(e.group,true,"official-single-group");
            if(found==null)found=alternative(e.group);
            if(found!=null){cache.put(singleKey,found);return found;}
        }
        return null;
    }
    private Found alternative(String group)throws InterruptedException{
        try{CoverArtClient.Cover image=alternative.get(group);if(image!=null&&check.valid(image))return new Found(image,"wikimedia-verified-cover");}
        catch(IOException|IllegalArgumentException ignored){}
        return null;
    }
    private Found attempt(String id,boolean group,String source)throws InterruptedException{
        for(boolean large:new boolean[]{true,false}){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            try{
                CoverArtClient.Cover c=art.get(id,group,large);
                if(c!=null&&check.valid(c))return new Found(c,source);
            }catch(IOException|IllegalArgumentException ignored){}
        }
        return null;
    }
    private List<Edition> editions(String recording)throws IOException,InterruptedException{
        List<Edition> result=new ArrayList<>();Set<String> seen=new HashSet<>();
        int offset=0,total=-1;
        do{
            // Same URL as main resolver: shares its transport cache and rate limiter.
            String url="https://musicbrainz.org/ws/2/release?recording="+recording+"&fmt=json&inc=recordings+artist-credits+release-groups+media&limit=100&offset="+offset;
            Map<?,?> page=obj(BoundedJson.parse(metadata.get(url)));
            int count=num(page.get("release-count")),actual=num(page.get("release-offset"));
            Object value=page.get("releases");if(!(value instanceof List<?> list))throw new IOException("Invalid releases");
            if(count<0||count>300||actual!=offset||(total!=-1&&total!=count)||list.size()>100||offset+list.size()>count||(list.isEmpty()&&offset<count))throw new IOException("Incomplete releases");
            total=count;
            for(Object entry:list){
                Map<?,?> r=obj(entry);String rid=id(str(r.get("id")));
                if(rid==null||!seen.add(rid))throw new IOException("Invalid or duplicate release");
                if(!"Official".equals(r.get("status")))continue;
                Map<?,?> g=obj(r.get("release-group"));
                String gid=id(str(g.get("id"))),type=str(g.get("primary-type"));
                if(gid==null||!Set.of("Album","Single").contains(type))continue;
                if(!(g.get("secondary-types") instanceof List<?> secondary)||!secondary.isEmpty())continue;
                // Verify the recording actually appears on this release.
                if(!containsRecording(r,recording))continue;
                String date=str(r.get("date"));if(!date.matches("[0-9]{4}(-[0-9]{2}(-[0-9]{2})?)?"))continue;
                result.add(new Edition(rid,gid,type,str(r.get("title")),date));
            }
            offset+=list.size();
        }while(offset<total);
        result.sort(Comparator.comparing(Edition::date).thenComparing(Edition::id));
        return result;
    }
    private static boolean containsRecording(Map<?,?> release,String id){
        if(!(release.get("media") instanceof List<?> media))return false;
        for(Object x:media)if(x instanceof Map<?,?> m&&m.get("tracks") instanceof List<?> tracks)
            for(Object y:tracks)if(y instanceof Map<?,?> t&&t.get("recording") instanceof Map<?,?> rec&&id.equals(rec.get("id")))return true;
        return false;
    }
    private static String id(String s){return s!=null&&s.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")?s.toLowerCase(Locale.ROOT):null;}
    private static String str(Object s){return s instanceof String t?t:"";}
    private static Map<?,?> obj(Object x)throws IOException{if(x instanceof Map<?,?> m)return m;throw new IOException("Invalid metadata object");}
    private static int num(Object x){try{return x instanceof BigDecimal b?b.intValueExact():-1;}catch(ArithmeticException e){return -1;}}
}
