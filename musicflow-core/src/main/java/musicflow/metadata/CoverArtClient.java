// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;
import java.io.*;
import java.net.*;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;

/** Downloads only release-specific front artwork from CAA/Internet Archive. */
public final class CoverArtClient {
    public record Cover(String mime,byte[] bytes) {
        public Cover { bytes=bytes.clone(); }
        @Override public byte[] bytes(){return bytes.clone();}
    }
    record Reply(int status,String location,String mime,byte[] bytes) {}
    @FunctionalInterface interface Backend { Reply get(URI uri) throws IOException; }
    private static final int MAX_BYTES=2*1024*1024,MAX_REDIRECTS=4;
    private final Backend backend;
    public CoverArtClient(){this(CoverArtClient::https);}
    CoverArtClient(Backend backend){this.backend=backend;}
    public Cover front(String releaseId)throws IOException,InterruptedException{
        return fetch(URI.create(MusicBrainzQuery.frontCover(releaseId)),false);
    }
    public Cover frontLarge(String releaseId)throws IOException,InterruptedException{
        return fetch(URI.create(MusicBrainzQuery.frontCover(releaseId).replace("/front-500","/front-1200")),false);
    }
    public Cover group(String groupId,boolean large)throws IOException,InterruptedException{
        return fetch(URI.create(MusicBrainzQuery.frontCover(groupId).replace("/release/","/release-group/").replace("/front-500",large?"/front-1200":"/front-500")),false);
    }
    public Cover commons(String url)throws IOException,InterruptedException{
        return fetch(URI.create(url),true);
    }
    private Cover fetch(URI uri,boolean commons)throws IOException,InterruptedException{
        for(int i=0;i<=MAX_REDIRECTS;i++){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            validate(uri,commons);
            Reply r=backend.get(uri);
            if(r.status()==404)return null;
            if(r.status()==301||r.status()==302||r.status()==303||r.status()==307||r.status()==308){
                if(i==MAX_REDIRECTS||r.location()==null)throw new IOException("Artwork redirect limit");
                try{
                    uri=uri.resolve(r.location());
                    // Official CAA responses have historically used http://archive.org.
                    // Upgrade only known Archive hosts; never send plaintext.
                    if("http".equals(uri.getScheme())&&archiveHost(uri.getHost())&&uri.getPort()==-1&&uri.getUserInfo()==null)
                        uri=new URI("https",null,uri.getHost(),-1,uri.getPath(),uri.getQuery(),uri.getFragment());
                }catch(IllegalArgumentException|URISyntaxException e){throw new IOException("Invalid artwork redirect",e);}
                continue;
            }
            if(r.status()!=200)throw new IOException("Artwork HTTP "+r.status());
            byte[] b=r.bytes();
            if(b==null||b.length>MAX_BYTES||b.length<12)throw new IOException("Invalid artwork size");
            String mime=r.mime()==null?"":r.mime().split(";",2)[0].trim().toLowerCase(Locale.ROOT);
            boolean jpg=b[0]==(byte)0xff&&b[1]==(byte)0xd8&&b[2]==(byte)0xff;
            boolean png=b[0]==(byte)0x89&&b[1]==0x50&&b[2]==0x4e&&b[3]==0x47&&b[4]==0x0d&&b[5]==0x0a&&b[6]==0x1a&&b[7]==0x0a;
            if("application/octet-stream".equals(mime)||mime.isEmpty()) mime=jpg?"image/jpeg":png?"image/png":mime;
            if(!((jpg&&"image/jpeg".equals(mime))||(png&&"image/png".equals(mime))))throw new IOException("Unexpected artwork format");
            return new Cover(mime,b);
        }
        throw new IOException("Artwork unavailable");
    }
    private static boolean archiveHost(String host){
        return host!=null&&(host.equals("archive.org")||host.endsWith(".archive.org"));
    }
    private static void validate(URI u,boolean commons)throws IOException{
        String h=u.getHost();
        if(!"https".equals(u.getScheme())||!(commons?("upload.wikimedia.org".equals(h)&&u.getPath().startsWith("/wikipedia/commons/")):("coverartarchive.org".equals(h)||archiveHost(h)))||u.getUserInfo()!=null||u.getPort()!=-1||u.getFragment()!=null)
            throw new IOException("Unsupported artwork endpoint");
    }
    private static Reply https(URI uri)throws IOException{
        HttpsURLConnection c=(HttpsURLConnection)uri.toURL().openConnection();
        try{
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000);c.setReadTimeout(8000);
            c.setRequestProperty("Accept","image/jpeg,image/png");
            c.setRequestProperty("User-Agent","MusicFlow/0.0.8 (https://github.com/rocasadmin/musicflow)");
            int status=c.getResponseCode();
            if(status!=200)return new Reply(status,c.getHeaderField("Location"),null,null);
            if(c.getContentLengthLong()>MAX_BYTES)throw new IOException("Artwork too large");
            long deadline=System.nanoTime()+20_000_000_000L;
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];int n;
                while((n=in.read(buffer))!=-1){
                    if(out.size()+n>MAX_BYTES||System.nanoTime()>deadline||Thread.currentThread().isInterrupted())throw new IOException("Artwork read limit");
                    out.write(buffer,0,n);
                }
                return new Reply(status,null,c.getContentType(),out.toByteArray());
            }
        } finally {c.disconnect();}
    }
}
