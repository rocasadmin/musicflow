package com.rocasadmin.musicflow.m01;

import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Sources {
    static final String UA="MusicFlow-M01/0.1 (Android music acquisition experiment)";
    static final class Candidate {
        final String source,title,artist,ext,declared,page,url,license,sourceId;
        final long bytes;
        final double duration;
        final long kbps;
        Candidate(String source,String title,String artist,String ext,String declared,String page,String url,String license,String id,long bytes,double duration,long kbps){
            this.source=source;this.title=title;this.artist=artist;this.ext=ext;this.declared=declared;this.page=page;this.url=url;this.license=license;this.sourceId=id;this.bytes=bytes;this.duration=duration;this.kbps=kbps;
        }
        String label(){
            String codec=Quality.codec(ext);
            return (codec.isEmpty()?"Formato no informado":codec)
                +(declared.isEmpty()?"":" · "+declared)
                +(kbps>0?" · "+kbps+" kb/s aprox.":" · bitrate no verificado");
        }
        boolean downloadable(){return !url.isEmpty()&&Quality.supported(ext);}
    }
    static String enc(String s) {try{return URLEncoder.encode(s,"UTF-8").replace("+","%20");}catch(Exception e){throw new AssertionError(e);}}
    static String filePath(String name){
        StringBuilder b=new StringBuilder();
        for(String p:name.split("/",-1)) {
            if(p.isEmpty()||p.equals(".")||p.equals("..")) throw new IllegalArgumentException("Ruta inválida");
            if(b.length()>0)b.append('/');
            b.append(enc(p));
        }
        return b.toString();
    }
    static HttpURLConnection get(String url) throws IOException {
        URL target=new URL(url);
        for(int i=0;i<7;i++){
            if(!"https".equalsIgnoreCase(target.getProtocol()))throw new IOException("Sólo se admite HTTPS");
            HttpURLConnection c=(HttpURLConnection)target.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000);c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent",UA);
            c.setRequestProperty("Accept","*/*");
            int code=c.getResponseCode();
            if(code>=300&&code<400){
                String to=c.getHeaderField("Location");c.disconnect();
                if(to==null)throw new IOException("Redirección sin destino");
                target=new URL(target,to);continue;
            }
            if(code!=200){c.disconnect();throw new IOException("HTTP "+code);}
            return c;
        }
        throw new IOException("Demasiadas redirecciones");
    }
    static JSONObject json(String url) throws Exception {
        HttpURLConnection c=get(url);
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[16384];int n;
            while((n=in.read(b))!=-1){
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                if(out.size()+n>12*1024*1024)throw new IOException("Respuesta demasiado grande");
                out.write(b,0,n);
            }
            return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
        }finally{c.disconnect();}
    }
    static String field(JSONObject j,String key){
        Object v=j.opt(key);
        if(v==null||v==JSONObject.NULL)return "";
        if(v instanceof JSONArray){JSONArray a=(JSONArray)v;return a.length()>0?a.optString(0,""):"";}
        return String.valueOf(v);
    }
    static double seconds(String s){
        try{return Double.parseDouble(s);}catch(Exception ignored){}
        try{double t=0;for(String p:s.split(":"))t=t*60+Double.parseDouble(p);return t;}catch(Exception ignored){return 0;}
    }
    static long number(String s){try{return Long.parseLong(s);}catch(Exception ignored){return -1;}}
    static String text(String html){return android.text.Html.fromHtml(html,android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim();}
    static String safeHttps(String url){
        try{URI u=URI.create(url);return "https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null?url:"";}catch(Exception e){return "";}
    }
    static String nameWithoutExt(String n){int i=n.lastIndexOf('.'); if(i>0)n=n.substring(0,i);return n.replace('_',' ').replaceAll("^.*/","");}
    static List<Candidate> archive(String q) throws Exception{
        // Search only audio items. Restrict direct offers to explicit open license metadata.
        String cleaned=q.replaceAll("[^\\p{L}\\p{N} ]"," ").trim();
        if(cleaned.isEmpty())return Collections.emptyList();
        String query="mediatype:audio AND ("+String.join(" AND ", cleaned.split("\\s+"))+")";
        String endpoint="https://archive.org/advancedsearch.php?q="+enc(query)+"&fl%5B%5D=identifier&fl%5B%5D=title&rows=10&page=1&output=json";
        JSONArray docs=json(endpoint).getJSONObject("response").getJSONArray("docs");
        List<Candidate> out=new ArrayList<>();
        int failures=0;
        for(int i=0;i<docs.length()&&out.size()<26;i++){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            JSONObject doc=docs.getJSONObject(i);
            String id=doc.optString("identifier");
            if(!id.matches("[A-Za-z0-9._-]+"))continue;
            JSONObject item;
            try{item=json("https://archive.org/metadata/"+enc(id));}catch(Exception e){failures++;continue;}
            JSONObject m=item.optJSONObject("metadata");
            JSONArray files=item.optJSONArray("files");
            if(m==null||files==null||"true".equalsIgnoreCase(field(m,"access-restricted-item")))continue;
            String license=field(m,"licenseurl");
            if(!Quality.openLicense(license))continue;
            String title=field(m,"title"), artist=field(m,"creator");
            for(int k=0;k<files.length()&&out.size()<26;k++){
                JSONObject f=files.getJSONObject(k);
                if("true".equalsIgnoreCase(field(f,"private")))continue;
                String n=field(f,"name"), ext=Quality.extension(n);
                if(!Quality.supported(ext))continue;
                String track=field(f,"title");if(track.isEmpty())track=nameWithoutExt(n);
                String performer=field(f,"artist");if(performer.isEmpty())performer=artist;
                if(!Quality.matches(q,track+" "+performer)&&!Quality.matches(q,title+" "+performer))continue;
                String path;
                try{path=filePath(n);}catch(Exception e){continue;}
                long bytes=number(field(f,"size"));double dur=seconds(field(f,"length"));
                if(bytes<=0)continue;
                String format=field(f,"format");
                String flags=(Quality.losslessContainer(ext)?"contenedor sin pérdida; máster no verificado":"formato declarado");
                if(!format.isEmpty())flags=format+" · "+flags;
                out.add(new Candidate("Internet Archive",track,performer,ext,flags,
                    "https://archive.org/details/"+enc(id),"https://archive.org/download/"+enc(id)+"/"+path,
                    license,id+"/"+n,bytes,dur,Quality.estimatedKbps(bytes,dur)));
            }
        }
        if(out.isEmpty()&&failures>0)throw new IOException("Algunos metadatos no respondieron ("+failures+")");
        return out;
    }
    static String meta(JSONObject ext,String key){
        if(ext==null)return "";
        JSONObject o=ext.optJSONObject(key);
        return o==null?"":text(o.optString("value"));
    }
    static List<Candidate> commons(String q) throws Exception{
        String url="https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrlimit=25&gsrsearch="+enc("filetype:audio "+q)
            +"&prop=imageinfo&iiprop=url%7Csize%7Cmime%7Cextmetadata&format=json&formatversion=2";
        JSONObject r=json(url);List<Candidate> out=new ArrayList<>();
        JSONObject result=r.optJSONObject("query");
        JSONArray pages=result==null?null:result.optJSONArray("pages");
        if(pages==null)return out;
        for(int i=0;i<pages.length();i++){
            JSONObject page=pages.getJSONObject(i);
            JSONArray infos=page.optJSONArray("imageinfo");
            if(infos==null||infos.length()==0)continue;
            JSONObject info=infos.getJSONObject(0), ext=info.optJSONObject("extmetadata");
            String mime=info.optString("mime"); if(!mime.startsWith("audio/")&&!mime.equals("application/ogg"))continue;
            String title=page.optString("title").replaceFirst("^File:","");
            String e=Quality.extension(title);if(!Quality.supported(e))continue;
            String license=meta(ext,"LicenseUrl"), shortLicense=meta(ext,"LicenseShortName");
            if(license.startsWith("//creativecommons.org/"))license="https:"+license;
            if(!Quality.openLicense(license)&&!shortLicense.equalsIgnoreCase("Public domain")&&!shortLicense.equalsIgnoreCase("CC0"))continue;
            String download=safeHttps(info.optString("url"));if(download.isEmpty())continue;
            String artist=meta(ext,"Artist");if(artist.length()>160)artist=artist.substring(0,160);
            long bytes=info.optLong("size",-1);
            out.add(new Candidate("Wikimedia Commons",nameWithoutExt(title),artist,e,
                Quality.losslessContainer(e)?"contenedor sin pérdida; máster no verificado":"formato declarado",
                "https://commons.wikimedia.org/wiki/File:"+enc(title),download,
                license.isEmpty()?shortLicense:license,"commons:"+page.optLong("pageid"),bytes,0,0));
        }
        return out;
    }
    static List<Candidate> jamendo(String q,String client) throws Exception{
        if(!client.matches("[A-Za-z0-9_-]{3,100}"))throw new IOException("Client ID no válido");
        List<Candidate> out=new ArrayList<>();
        String base="https://api.jamendo.com/v3.0/tracks/?client_id="+enc(client)+"&format=json&limit=15&type=single%20albumtrack&search="+enc(q);
        // Each result is specifically requested in this download format.
        String[] fmt={"flac","mp32","ogg"};
        String[] ext={"flac","mp3","ogg"};
        for(int k=0;k<fmt.length;k++){
            JSONObject r=json(base+"&audiodlformat="+fmt[k]);
            JSONObject hdr=r.optJSONObject("headers");
            if(hdr!=null&&!"success".equalsIgnoreCase(hdr.optString("status")))throw new IOException("Jamendo rechazó la consulta. Revisa Client ID.");
            JSONArray a=r.optJSONArray("results");if(a==null)continue;
            for(int i=0;i<a.length();i++){
                JSONObject t=a.getJSONObject(i);
                String title=t.optString("name"), artist=t.optString("artist_name"), id=t.optString("id");
                if(!t.optBoolean("audiodownload_allowed",false)||!Quality.matches(q,title+" "+artist)||!id.matches("[0-9]+"))continue;
                String allowed=safeHttps(t.optString("audiodownload"));if(allowed.isEmpty())continue;
                String link="https://api.jamendo.com/v3.0/tracks/file/?client_id="+enc(client)+"&id="+id+"&audioformat="+fmt[k]+"&action=download";
                String desc=fmt[k].equals("flac")?"FLAC solicitado; máster no verificado":fmt[k].equals("mp32")?"MP3 VBR solicitado":"Ogg solicitado";
                out.add(new Candidate("Jamendo",title,artist,ext[k],desc,
                    "https://www.jamendo.com/track/"+id,link,"Descarga habilitada por artista; revisar licencia en ficha","jamendo:"+id,-1,t.optDouble("duration",0),0));
            }
        }
        return out;
    }
    static List<Candidate> audius(String q) throws Exception {
        JSONObject r=json("https://api.audius.co/v1/tracks/search?query="+enc(q)+"&limit=12&app_name=MusicFlowM01");
        JSONArray a=r.optJSONArray("data");
        List<Candidate> out=new ArrayList<>();if(a==null)return out;
        for(int i=0;i<a.length();i++){
            JSONObject t=a.getJSONObject(i),u=t.optJSONObject("user");
            String title=t.optString("title"), artist=u==null?"":u.optString("name");
            String permalink=t.optString("permalink");if(!permalink.startsWith("/")||permalink.startsWith("//"))continue;
            if(!Quality.matches(q,title+" "+artist))continue;
            // Advertise an official download only if permission and absence of gating are explicit.
            String id=t.optString("id"), e=Quality.extension(t.optString("orig_filename"));
            boolean free=t.optBoolean("is_downloadable",false)&&t.has("is_download_gated")&&!t.optBoolean("is_download_gated",true);
            boolean original=t.optBoolean("is_original_available",false)&&Quality.supported(e);
            if(free&&original&&id.matches("[A-Za-z0-9]+")){
                out.add(new Candidate("Audius",title,artist,e,"Original indicado por el catálogo; calidad sin verificar",
                    "https://audius.co"+permalink,"https://api.audius.co/v1/tracks/"+enc(id)+"/download?app_name=MusicFlowM01",
                    "Descarga habilitada y sin bloqueo declarado; consultar ficha","audius:"+id,-1,t.optDouble("duration",0),0));
            }else{
                out.add(new Candidate("Audius",title,artist,"","Ficha del artista",
                    "https://audius.co"+permalink,"","Disponibilidad de descarga: consultar ficha","audius:"+id,-1,t.optDouble("duration",0),0));
            }
        }
        return out;
    }
}
