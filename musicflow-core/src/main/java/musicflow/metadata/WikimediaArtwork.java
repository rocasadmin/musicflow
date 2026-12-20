// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;
import java.io.*;
import java.net.*;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Independent, conservative source: exact MusicBrainz group ID -> Wikidata -> Commons
 * cover image marked as public domain or CC0. Never uses arbitrary web image search. */
public final class WikimediaArtwork {
    @FunctionalInterface interface JsonSource { String get(String url)throws IOException,InterruptedException; }
    private final JsonSource json;
    private final CoverArtClient client;
    public WikimediaArtwork(CoverArtClient client){this(client,WikimediaArtwork::https);}
    WikimediaArtwork(CoverArtClient client,JsonSource json){this.client=client;this.json=json;}
    public CoverArtClient.Cover cover(String group)throws IOException,InterruptedException{
        if(group==null||!group.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))return null;
        String sparql="SELECT DISTINCT ?image WHERE { ?item wdt:P436 \""+group+"\" ; wdt:P18 ?image . } LIMIT 2";
        Map<?,?> root=obj(BoundedJson.parse(json.get("https://query.wikidata.org/sparql?format=json&query="+enc(sparql))));
        Object raw=obj(root.get("results")).get("bindings");
        if(!(raw instanceof List<?> rows)||rows.size()!=1)return null;
        String value=str(obj(obj(rows.get(0)).get("image")).get("value"));
        URI uri=URI.create(value);
        String prefix="/wiki/Special:FilePath/";
        if(!("http".equals(uri.getScheme())||"https".equals(uri.getScheme()))||!"commons.wikimedia.org".equals(uri.getHost())||uri.getUserInfo()!=null||uri.getPort()!=-1||!uri.getPath().startsWith(prefix))return null;
        String name=uri.getPath().substring(prefix.length());
        if(name.isBlank()||name.length()>300||name.contains("/")||name.chars().anyMatch(Character::isISOControl))return null;
        String url="https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2&maxlag=5&prop=imageinfo&iiprop=url%7Cmime%7Cextmetadata&iiurlwidth=1200&titles="+enc("File:"+name);
        root=obj(BoundedJson.parse(json.get(url)));
        Object pages=obj(root.get("query")).get("pages");
        if(!(pages instanceof List<?> list)||list.size()!=1)return null;
        Object infos=obj(list.get(0)).get("imageinfo");
        if(!(infos instanceof List<?> images)||images.size()!=1)return null;
        Map<?,?> info=obj(images.get(0)),meta=obj(info.get("extmetadata"));
        String license=meta(meta,"LicenseShortName").toLowerCase(Locale.ROOT);
        String categories=meta(meta,"Categories").toLowerCase(Locale.ROOT);
        String attribution=meta(meta,"AttributionRequired");
        if(!(license.equals("public domain")||license.equals("cc0")||license.equals("cc0 1.0"))||"true".equalsIgnoreCase(attribution))return null;
        if(!(categories.contains("album cover")||categories.contains("single cover")||categories.contains("record cover")))return null;
        if(!Set.of("image/jpeg","image/png").contains(str(info.get("mime"))))return null;
        String image=str(info.get("thumburl")); if(image.isEmpty())image=str(info.get("url"));
        return image.isEmpty()?null:client.commons(image);
    }
    private static String meta(Map<?,?> m,String key){return m.get(key) instanceof Map<?,?> v?str(v.get("value")):"";}
    private static String str(Object x){return x instanceof String s?s:"";}
    private static Map<?,?> obj(Object x)throws IOException{if(x instanceof Map<?,?> m)return m;throw new IOException("Invalid Wikimedia metadata");}
    private static String enc(String s)throws UnsupportedEncodingException{return URLEncoder.encode(s,"UTF-8");}
    private static String https(String url)throws IOException,InterruptedException{
        if(Thread.currentThread().isInterrupted())throw new InterruptedException();
        URI uri=URI.create(url);
        if(!"https".equals(uri.getScheme())||uri.getPort()!=-1||uri.getUserInfo()!=null||
                !(("query.wikidata.org".equals(uri.getHost())&&"/sparql".equals(uri.getPath()))||
                ("commons.wikimedia.org".equals(uri.getHost())&&"/w/api.php".equals(uri.getPath()))))throw new IOException("Unsupported Wikimedia endpoint");
        HttpsURLConnection c=(HttpsURLConnection)uri.toURL().openConnection();
        try{
            c.setConnectTimeout(5000);c.setReadTimeout(5000);c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent","MusicFlow/0.0.8 (https://github.com/rocasadmin/musicflow)");
            c.setRequestProperty("Accept","application/json,application/sparql-results+json");
            if(c.getResponseCode()!=200)throw new IOException("Wikimedia unavailable");
            String mime=c.getContentType();if(mime==null||!mime.toLowerCase(Locale.ROOT).contains("json"))throw new IOException("Invalid Wikimedia response");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];int n;long deadline=System.nanoTime()+10_000_000_000L;
                while((n=in.read(b))!=-1){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                    if(out.size()+n>512*1024||System.nanoTime()>deadline)throw new IOException("Wikimedia response limit");
                    out.write(b,0,n);
                }
                return out.toString("UTF-8");
            }
        }finally{c.disconnect();}
    }
}
