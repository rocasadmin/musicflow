// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;
import java.io.IOException;
import java.net.URI;
import java.util.*;
public class CoverArtClientTest {
    static final String ID="00000000-0000-4000-8000-000000000001";
    static final byte[] JPG={(byte)255,(byte)216,(byte)255,0,0,0,0,0,0,0,0,0};
    static int passed;
    static CoverArtClient.Reply reply(int status,String loc,String mime,byte[] bytes){return new CoverArtClient.Reply(status,loc,mime,bytes);}
    static void check(boolean v){if(!v)throw new AssertionError();passed++;}
    static void reject(CoverArtClient.Backend backend)throws Exception{try{new CoverArtClient(backend).front(ID);throw new AssertionError();}catch(IOException expected){passed++;}}
    public static void main(String[] args)throws Exception{
        List<URI> seen=new ArrayList<>();
        var client=new CoverArtClient(u->{seen.add(u);return seen.size()==1?reply(307,"http://archive.org/download/mbid-"+ID+"/front.jpg",null,null):reply(200,null,"image/jpeg",JPG);});
        var img=client.front(ID);
        check(img.mime().equals("image/jpeg")&&img.bytes().length==12);
        check(seen.get(0).toString().equals("https://coverartarchive.org/release/"+ID+"/front-500"));
        check(seen.get(1).getScheme().equals("https"));
        img.bytes()[0]=0;check(img.bytes()[0]==(byte)255);
        check(new CoverArtClient(u->reply(404,null,null,null)).front(ID)==null);
        reject(u->reply(307,"https://archive.org.evil.test/a",null,null));
        reject(u->reply(307,"https://name@archive.org/a",null,null));
        reject(u->reply(307,"http://evil.test/a",null,null));
        reject(u->reply(307,"https://archive.org:81/a",null,null));
        reject(u->reply(307,"https://archive.org/a",null,null));
        reject(u->reply(200,null,"text/html",JPG));
        reject(u->reply(200,null,"image/png",JPG));
        reject(u->reply(200,null,"image/jpeg",new byte[2097153]));
        reject(u->reply(503,null,null,null));
        check(new CoverArtClient(u->reply(200,null,"application/octet-stream",JPG)).front(ID).mime().equals("image/jpeg"));
        check(new CoverArtClient(u->{check(u.getPath().equals("/release-group/"+ID+"/front-1200"));return reply(200,null,"image/jpeg",JPG);}).group(ID,true)!=null);
        System.out.println(passed+" new cover checks passed");
    }
}
