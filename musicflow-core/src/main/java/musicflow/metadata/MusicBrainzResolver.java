// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import static musicflow.metadata.RecordingMatcher.*;

/** Conservative resolver. Uses exhaustive bounded search + release browse or returns REVIEW. */
public final class MusicBrainzResolver {
    @FunctionalInterface public interface JsonSource { String get(String url) throws IOException,InterruptedException; }
    public enum Status { MATCHED, REVIEW, NO_MATCH }
    public record Resolution(Status status,Candidate candidate,String reason) {}
    private record Recording(String id,String title,String artist,long length) {}
    private static final int LIMIT=100, MAX_SEARCH=300, MAX_RELEASES=300, MAX_PAGES=4;
    private final JsonSource source;
    public MusicBrainzResolver(JsonSource source){this.source=Objects.requireNonNull(source);}
    public MusicBrainzResolver(MetadataTransport transport){this(transport::getJson);}
    public Resolution resolve(Input input)throws IOException,InterruptedException{
        Objects.requireNonNull(input);
        String title=titleKey(input.title()),artist=artistKey(input.artist());
        if(title.isEmpty()||artist.isEmpty()||input.durationMs()<=0)return review("Missing reliable input");
        String search=MusicBrainzQuery.recordingSearch(title,artist);
        List<Recording> hits=new ArrayList<>();Set<String> ids=new HashSet<>();
        int offset=0,total=-1,pages=0;
        do{
            if(++pages>MAX_PAGES)return review("Recording page budget exceeded");
            Map<?,?> page=obj(BoundedJson.parse(source.get(search+"&offset="+offset)));
            int count=integer(page.get("count")),actual=integer(page.get("offset"));
            List<?> entries=array(page.get("recordings"));
            if(count<0||count>MAX_SEARCH||actual!=offset||(total!=-1&&total!=count)||entries.size()>LIMIT||offset+entries.size()>count||(entries.isEmpty()&&offset<count))return review("Incomplete or inconsistent recording search");
            total=count;
            for(Object value:entries){
                Map<?,?> entry=obj(value);String id=mbid(entry.get("id"));
                if(!ids.add(id))return review("Duplicate recording across pages");
                String t=str(entry.get("title")),a=credit(entry.get("artist-credit"));
                if(t.isEmpty()||a.isEmpty())return review("Recording metadata incomplete");
                if(!title.equals(titleKey(t))||!artist.equals(artistKey(a)))continue;
                long length=number(entry.get("length"));
                if(length<=0)return review("Potential recording lacks duration");
                if(Math.abs(input.durationMs()-length)<=Math.max(3000,Math.min(8000,input.durationMs()/50)))hits.add(new Recording(id,t,a,length));
            }
            offset+=entries.size();
        }while(offset<total);
        if(hits.isEmpty())return new Resolution(Status.NO_MATCH,null,"No exact recording");
        // Distinct matching recording IDs cannot safely be disambiguated by album availability.
        if(hits.size()!=1)return review("Several recordings fit");
        Recording rec=hits.get(0);
        List<Candidate> candidates=new ArrayList<>();Set<String> releases=new HashSet<>();
        offset=0;total=-1;pages=0;
        do{
            if(++pages>MAX_PAGES)return review("Release page budget exceeded");
            String url="https://musicbrainz.org/ws/2/release?recording="+rec.id()+"&fmt=json&inc=recordings+artist-credits+release-groups+media&limit="+LIMIT+"&offset="+offset;
            Map<?,?> page=obj(BoundedJson.parse(source.get(url)));
            int count=integer(page.get("release-count")),actual=integer(page.get("release-offset"));
            List<?> entries=array(page.get("releases"));
            if(count<0||count>MAX_RELEASES||actual!=offset||(total!=-1&&total!=count)||entries.size()>LIMIT||offset+entries.size()>count||(entries.isEmpty()&&offset<count))return review("Incomplete or inconsistent release browse");
            total=count;
            for(Object value:entries){
                Map<?,?> release=obj(value);String id=mbid(release.get("id"));
                if(!releases.add(id))return review("Duplicate release across pages");
                String status=str(release.get("status"));
                if(status.isEmpty())return review("Unknown release status");
                if(!"Official".equals(status))continue;
                Map<?,?> group=obj(release.get("release-group"));
                String type=str(group.get("primary-type"));
                List<?> secondary=array(group.get("secondary-types"));
                if(type.isEmpty())return review("Unknown release type");
                if(!"Album".equals(type)||secondary.contains("Compilation")||secondary.contains("Live")||secondary.contains("Remix")||secondary.contains("DJ-mix")||secondary.contains("Mixtape/Street"))continue;
                String date=str(release.get("date")),album=str(release.get("title"));
                int year=year(date);
                if(year<1000||album.isEmpty())return review("Official album lacks release date or title");
                int position=trackPosition(release,rec.id());
                // Missing and duplicate recording occurrences require manual verification.
                if(position<=0)return review("Album track information incomplete or ambiguous");
                candidates.add(new Candidate(rec.id(),id,rec.title(),rec.artist(),rec.length(),album,year,position,true,false));
            }
            offset+=entries.size();
        }while(offset<total);
        Result match=RecordingMatcher.match(input,candidates);
        if(match.status()==RecordingMatcher.Status.MATCHED)return new Resolution(Status.MATCHED,match.candidate(),match.reason());
        return review(match.reason());
    }
    private static Resolution review(String reason){return new Resolution(Status.REVIEW,null,reason);}
    private static int trackPosition(Map<?,?> release,String recording)throws IOException{
        int found=0;
        List<?> media=array(release.get("media"));
        if(media.isEmpty())return -1;
        if(media.size()!=1)return -1; // Candidate presently lacks disc number.
        for(Object m:media){
            Map<?,?> medium=obj(m);
            List<?> tracks=array(medium.get("tracks"));
            int count=integer(medium.get("track-count"));
            if(count<0||tracks.size()!=count|| (medium.containsKey("track-offset")&&integer(medium.get("track-offset"))!=0))return -1;
            for(Object t:tracks){
                Map<?,?> track=obj(t);Map<?,?> rec=obj(track.get("recording"));
                if(!recording.equals(mbid(rec.get("id"))))continue;
                int p=integer(track.get("position"));
                if(found!=0||p<=0)return -1;found=p;
            }
        }
        return found;
    }
    private static String credit(Object value)throws IOException{
        StringBuilder out=new StringBuilder();
        for(Object x:array(value)){
            Map<?,?> credit=obj(x);String name=str(credit.get("name"));
            if(name.isEmpty()&&credit.get("artist") instanceof Map<?,?> artist)name=str(artist.get("name"));
            if(name.isEmpty())return "";
            out.append(name).append(str(credit.get("joinphrase")));
        }
        return out.toString();
    }
    private static int year(String date){
        if(!date.matches("[0-9]{4}(-[0-9]{2}(-[0-9]{2})?)?"))return -1;
        int y=Integer.parseInt(date.substring(0,4));
        try {if(date.length()==7)java.time.YearMonth.parse(date);if(date.length()==10)java.time.LocalDate.parse(date);}catch(java.time.DateTimeException e){return -1;}
        return y;
    }
    private static String mbid(Object value)throws IOException{String id=str(value);if(!id.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))throw new IOException("Invalid metadata identifier");return id.toLowerCase(Locale.ROOT);}
    private static String str(Object v){return v instanceof String s?s:"";}
    private static long number(Object v){try{return v instanceof BigDecimal n?n.longValueExact():-1;}catch(ArithmeticException e){return -1;}}
    private static int integer(Object v){long n=number(v);return n>=0&&n<=Integer.MAX_VALUE?(int)n:-1;}
    private static Map<?,?> obj(Object v)throws IOException{if(v instanceof Map<?,?> m)return m;throw new IOException("Expected metadata JSON object");}
    private static List<?> array(Object v)throws IOException{if(v instanceof List<?> a)return a;throw new IOException("Expected metadata JSON array");}
}
