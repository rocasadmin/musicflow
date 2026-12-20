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
    private record Edition(String id,String group,String type,String title,String date,String artist) {}
    @FunctionalInterface public interface SemanticRanker { double score(String query,String title) throws InterruptedException; }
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
    public Found resolve(Candidate match)throws InterruptedException{return resolve(match,null);}
    public synchronized Found resolve(Candidate match,SemanticRanker ranker)throws InterruptedException{
        String release=id(match.releaseId()),recording=id(match.recordingId());
        if(release==null||recording==null||!match.official()||match.compilation())return null;
        String albumKey="album:"+release, singleKey="single:"+release+":"+recording+(ranker==null?":standard":":ai");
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
        // The model may only rank albums already linked to the identical recording,
        // with exact artist, title (or documented edition suffix) and original-era date.
        // It never establishes identity by semantic similarity alone.
        if(ranker!=null){
            List<Edition> candidates=new ArrayList<>();
            for(Edition e:editions)if(e.type.equals("Album")&&!e.id.equals(release)&&
                    (original==null||!e.group.equals(original.group))&&artistKey(e.artist).equals(artistKey(match.artist()))&&
                    closeAlbum(match.album(),e.title)&&Math.abs(Integer.parseInt(e.date.substring(0,4))-match.year())<=1){
                double score=ranker.score(match.album(),e.title);
                if(Double.isFinite(score)&&score>=0.80)candidates.add(e);
            }
            Set<String> tried=new HashSet<>();int count=0;
            for(Edition e:semanticOrder(candidates,match.album(),ranker,12)){
                if(!tried.add(e.group)||count++>=3)continue;
                found=attempt(e.id,false,"ai-ranked-original-album");
                if(found==null)found=attempt(e.group,true,"ai-ranked-album-group");
                if(found==null)found=alternative(e.group);
                // Do not cache this cross-group fallback for unrelated recordings.
                if(found!=null){cache.put(singleKey,found);return found;}
            }
        }
        // Exact recording relation, official single, no compilation/live/remix releases.
        // Prefer chronologically earliest single. Keep metadata of the original album unchanged.
        Set<String> groups=new HashSet<>();int tested=0;
        List<Edition> singles=new ArrayList<>();for(Edition e:editions)if(e.type.equals("Single"))singles.add(e);
        for(Edition e:semanticOrder(singles,match.title(),ranker,12)){
            if(!groups.add(e.group)||tested++>=3)continue;
            found=attempt(e.id,false,"official-single");
            if(found==null)found=attempt(e.group,true,"official-single-group");
            if(found==null)found=alternative(e.group);
            if(found!=null){cache.put(singleKey,found);return found;}
        }
        return null;
    }
    private static boolean closeAlbum(String expected,String actual){
        String a=titleKey(expected),b=titleKey(actual);
        if(a.isEmpty()||b.isEmpty())return false;
        if(a.equals(b))return true;
        // Restrict variation to ordinary edition descriptors, not arbitrary nearby album names.
        if(!b.startsWith(a+" "))return false;
        return b.substring(a.length()+1).matches("(deluxe|expanded|remastered|remaster|anniversary|special|edition|version|reissue|[0-9]{4})( (deluxe|expanded|remastered|remaster|anniversary|special|edition|version|reissue|[0-9]{4}))*");
    }
    private record Scored(Edition edition,double score,int index){}
    private static List<Edition> semanticOrder(List<Edition> candidates,String query,SemanticRanker ranker,int max)throws InterruptedException{
        if(ranker==null||candidates.size()<2)return candidates;
        List<Scored> ranked=new ArrayList<>();int n=Math.min(max,candidates.size());
        for(int i=0;i<n;i++){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            Edition e=candidates.get(i);
            double score=ranker.score(query,e.title);
            // NaN means disabled/unavailable; preserve original chronological ordering.
            if(!Double.isFinite(score))return candidates;
            ranked.add(new Scored(e,score,i));
        }
        ranked.sort(Comparator.comparingDouble(Scored::score).reversed().thenComparingInt(Scored::index));
        List<Edition> result=new ArrayList<>();for(Scored x:ranked)result.add(x.edition);
        result.addAll(candidates.subList(n,candidates.size()));return result;
    }
    private static String credit(Object x){
        if(!(x instanceof List<?> list))return "";
        StringBuilder b=new StringBuilder();
        for(Object v:list){
            if(!(v instanceof Map<?,?> m))return "";
            String name=str(m.get("name"));if(name.isEmpty()&&m.get("artist") instanceof Map<?,?> a)name=str(a.get("name"));
            if(name.isEmpty())return "";b.append(name).append(str(m.get("joinphrase")));
        }
        return b.toString();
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
                result.add(new Edition(rid,gid,type,str(r.get("title")),date,credit(r.get("artist-credit"))));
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
