package com.rocasadmin.musicflow.m01;
import android.content.*;
import android.database.Cursor;
import android.media.*;
import android.net.Uri;
import android.os.Environment;
import android.provider.*;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.UUID;

final class Acquisition {
    static final long MAX=512L*1024*1024;
    interface Progress {void update(long bytes,long total);}
    static final class Result {
        final Uri uri,manifest;
        final String name,codec,hash;
        final long bytes,durationMs;
        final int sampleRate,channels;
        Result(Uri uri,Uri manifest,String name,String codec,String hash,long bytes,long durationMs,int sampleRate,int channels){
            this.uri=uri;this.manifest=manifest;this.name=name;this.codec=codec;this.hash=hash;this.bytes=bytes;this.durationMs=durationMs;this.sampleRate=sampleRate;this.channels=channels;
        }
    }
    static String localName(Context c,Uri uri){
        try(Cursor cursor=c.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(cursor!=null&&cursor.moveToFirst())return cursor.getString(0);
        }catch(Exception ignored){}
        return "Audio";
    }
    static Result download(Context c,Sources.Candidate choice,Progress progress) throws Exception{
        if(!choice.downloadable())throw new IOException("Fuente no habilitada para descarga");
        HttpURLConnection h=Sources.get(choice.url);
        try{
            String content=h.getContentType();
            if(content!=null&&(content.startsWith("text/")||content.contains("json")||content.contains("html")))throw new IOException("La fuente no entregó audio");
            long expected=h.getContentLengthLong();
            if(choice.bytes>0&&expected>0&&choice.bytes!=expected)throw new IOException("El tamaño de servidor difiere del catálogo");
            try(InputStream in=h.getInputStream()){
                return acquire(c,in,choice.title,choice.ext,choice.source,choice.sourceId,choice.page,choice.license,
                    choice.bytes>0?choice.bytes:expected,progress);
            }
        }finally{h.disconnect();}
    }
    static Result importFile(Context c,Uri uri,Progress progress)throws Exception{
        String name=localName(c,uri),ext=Quality.extension(name);
        if(!Quality.supported(ext))throw new IOException("Selecciona un archivo de audio compatible (FLAC, MP3, Ogg, Opus, WAV, M4A, AAC)");
        long size=-1;
        try(Cursor cursor=c.getContentResolver().query(uri,new String[]{OpenableColumns.SIZE},null,null,null)){
            if(cursor!=null&&cursor.moveToFirst()&&!cursor.isNull(0))size=cursor.getLong(0);
        }catch(Exception ignored){}
        try(InputStream in=c.getContentResolver().openInputStream(uri)){
            if(in==null)throw new IOException("No se pudo abrir el archivo");
            return acquire(c,in,Sources.nameWithoutExt(name),ext,"Archivo local","local:"+name,"",
                "Archivo autorizado por el usuario",size,progress);
        }
    }
    static Result acquire(Context context,InputStream in,String title,String ext,String source,String id,String page,String license,long expected,Progress p)throws Exception{
        if(expected>MAX)throw new IOException("Tamaño supera límite temporal de laboratorio (512 MiB)");
        if(!Quality.supported(ext))throw new IOException("Formato no admitido");
        File tmp=File.createTempFile("m01-","."+ext,context.getCacheDir());
        Uri published=null,manifest=null;
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            long count=0,last=0;
            try(FileOutputStream out=new FileOutputStream(tmp)){
                byte[] buffer=new byte[65536];int n;
                while((n=in.read(buffer))!=-1){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Cancelado");
                    count+=n;
                    if(count>MAX)throw new IOException("Tamaño supera 512 MiB");
                    out.write(buffer,0,n);md.update(buffer,0,n);
                    if(count-last>=262144){p.update(count,expected);last=count;}
                }
                out.getFD().sync();
            }
            if(count==0||(expected>0&&count!=expected))throw new IOException("Archivo incompleto o vacío");
            p.update(count,expected);
            StringBuilder hb=new StringBuilder();
            for(byte b:md.digest())hb.append(String.format(Locale.US,"%02x",b&255));
            String hash=hb.toString();
            // Validate the audio container has a readable audio track and packets.
            // This is not a full decoding or acoustic fidelity certification.
            String codec="";long duration=0;int rate=0,channels=0;
            MediaExtractor ex=new MediaExtractor();
            try{
                ex.setDataSource(tmp.getAbsolutePath());
                for(int i=0;i<ex.getTrackCount();i++){
                    MediaFormat f=ex.getTrackFormat(i);
                    String mime=f.getString(MediaFormat.KEY_MIME);
                    if(mime==null||!mime.startsWith("audio/"))continue;
                    codec=mime;
                    if(f.containsKey(MediaFormat.KEY_DURATION))duration=f.getLong(MediaFormat.KEY_DURATION)/1000;
                    if(f.containsKey(MediaFormat.KEY_SAMPLE_RATE))rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if(f.containsKey(MediaFormat.KEY_CHANNEL_COUNT))channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    ex.selectTrack(i);
                    if(ex.readSampleData(ByteBuffer.allocateDirect(1024*1024),0)<=0)throw new IOException("Pista de audio sin muestras legibles");
                    break;
                }
            }finally{ex.release();}
            if(codec.isEmpty())throw new IOException("Android no detecta una pista de audio compatible");
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Cancelado");
            String job=UUID.randomUUID().toString(), stem=title+" ["+hash.substring(0,8)+"]", name=Quality.safeName(stem,ext);
            ContentResolver cr=context.getContentResolver();
            ContentValues values=new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME,name);values.put(MediaStore.Downloads.MIME_TYPE,codec);
            values.put(MediaStore.Downloads.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/MusicFlow M01");
            values.put(MediaStore.Downloads.IS_PENDING,1);
            published=cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
            if(published==null)throw new IOException("No se pudo crear archivo en Descargas");
            try(OutputStream os=cr.openOutputStream(published);InputStream fis=new FileInputStream(tmp)){
                if(os==null)throw new IOException("No se pudo escribir archivo");
                byte[] b=new byte[65536];int n;while((n=fis.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Cancelado");os.write(b,0,n);}
            }
            JSONObject j=new JSONObject();
            j.put("schemaVersion",1).put("contractVersion",1).put("moduleId","M01").put("moduleVersion","0.1.0-m01-lab.1")
                .put("jobId",job).put("trackId",id).put("source",source).put("sourcePage",page).put("license",license)
                .put("mediaUri",published.toString()).put("fileName",name).put("sha256",hash).put("sizeBytes",count)
                .put("codec",codec).put("durationMs",duration>0?duration:JSONObject.NULL).put("sampleRateHz",rate>0?rate:JSONObject.NULL)
                .put("channels",channels>0?channels:JSONObject.NULL).put("containerExtension",ext)
                .put("status","SUCCESS_WITH_WARNINGS").put("warning","Lectura de pista y muestras verificada; no decodificación completa ni fidelidad de máster certificada")
                .put("verification","SHA-256 + tamaño + MediaExtractor audio sample");
            ContentValues v=new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME,name+".m01.json");v.put(MediaStore.Downloads.MIME_TYPE,"application/json");
            v.put(MediaStore.Downloads.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/MusicFlow M01");v.put(MediaStore.Downloads.IS_PENDING,1);
            manifest=cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
            if(manifest==null)throw new IOException("No se pudo crear manifiesto");
            try(OutputStream out=cr.openOutputStream(manifest)){if(out==null)throw new IOException("No se pudo escribir manifiesto");out.write(j.toString(2).getBytes(StandardCharsets.UTF_8));}
            ContentValues ready=new ContentValues();ready.put(MediaStore.Downloads.IS_PENDING,0);
            if(cr.update(published,ready,null,null)!=1||cr.update(manifest,ready,null,null)!=1)throw new IOException("Fallo al publicar archivo");
            return new Result(published,manifest,name,codec,hash,count,duration,rate,channels);
        }catch(Exception e){
            if(published!=null)context.getContentResolver().delete(published,null,null);
            if(manifest!=null)context.getContentResolver().delete(manifest,null,null);
            throw e;
        }finally{tmp.delete();}
    }
}
