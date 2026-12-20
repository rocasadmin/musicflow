// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;
import java.io.*;
import java.net.*;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** One shared instance per app process; invoke on a background thread. */
public final class MetadataTransport {
    interface Clock { long now(); void sleep(long ms) throws InterruptedException; }
    interface Backend { Reply get(String url, String agent) throws IOException; }
    static final class Reply {
        final int status; final String body; final long retrySeconds;
        Reply(int status,String body,long retrySeconds) {this.status=status;this.body=body;this.retrySeconds=retrySeconds;}
    }
    private static final int MAX_BYTES=2*1024*1024;
    private final Clock clock; private final Backend backend; private final String agent;
    private long next=Long.MIN_VALUE;
    private final Map<String,Entry> cache=new LinkedHashMap<String,Entry>(16,.75f,true) {
        protected boolean removeEldestEntry(Map.Entry<String,MetadataTransport.Entry> e){return size()>32;}
    };
    private static final class Entry { final String body; final long time; Entry(String b,long t){body=b;time=t;} }
    public MetadataTransport(String agent) { this(agent,new Clock(){public long now(){return System.nanoTime()/1000000;} public void sleep(long ms)throws InterruptedException{Thread.sleep(ms);}},MetadataTransport::https); }
    MetadataTransport(String agent,Clock clock,Backend backend){
        if(agent==null || !agent.startsWith("MusicFlow/") || !agent.contains("https://") || agent.chars().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("Maintainer contact required");
        this.agent=agent;this.clock=clock;this.backend=backend;
    }
    public synchronized String getJson(String url)throws IOException,InterruptedException {
        URI u=URI.create(url);
        if(!"https".equals(u.getScheme()) || !"musicbrainz.org".equals(u.getHost()) || u.getUserInfo()!=null || u.getPort()!=-1 || u.getFragment()!=null || !u.getPath().startsWith("/ws/2/")) throw new IllegalArgumentException("Unsupported endpoint");
        Entry e=cache.get(url); if(e!=null && clock.now()-e.time<3600000) return e.body;
        for(int i=0;i<3;i++) {
            if(Thread.currentThread().isInterrupted()) throw new InterruptedException();
            long now=clock.now(); if(next>now) clock.sleep(next-now);
            next=clock.now()+1100;
            Reply r=backend.get(url,agent);
            if(r.status==200){BoundedJson.parse(r.body);cache.put(url,new Entry(r.body,clock.now()));return r.body;}
            if(r.status!=429 && r.status!=503) throw new IOException("Metadata HTTP "+r.status);
            long delay=Math.max(2000L<<i,Math.min(r.retrySeconds,86400)*1000);
            next=Math.max(next,clock.now()+delay);
            if(delay>30000 || i==2) throw new IOException("Metadata temporarily unavailable");
        }
        throw new IOException("Metadata unavailable");
    }
    private static Reply https(String url,String agent)throws IOException {
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
        try {
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent",agent);c.setRequestProperty("Accept","application/json");
            int status=c.getResponseCode();long retry=0;
            try{retry=Long.parseLong(c.getHeaderField("Retry-After"));}catch(NumberFormatException ignored){}
            if(status!=200)return new Reply(status,null,retry);
            String type=c.getContentType();if(type==null || !type.toLowerCase(Locale.ROOT).startsWith("application/json"))throw new IOException("Unexpected content type");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>MAX_BYTES)throw new IOException("Response too large");out.write(buf,0,n);}return new Reply(status,out.toString("UTF-8"),0);
            }
        }finally{c.disconnect();}
    }
}
