package com.rocasadmin.musicflow.m01;
import java.util.Locale;
import java.text.Normalizer;
import java.net.URI;

final class Quality {
    private Quality() {}
    static String extension(String filename) {
        String n = filename.toLowerCase(Locale.ROOT);
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1);
    }
    static String codec(String e) {
        switch(e.toLowerCase(Locale.ROOT)) {
            case "flac": return "FLAC";
            case "wav": case "wave": return "WAV";
            case "aiff": case "aif": return "AIFF";
            case "mp3": return "MP3";
            case "ogg": case "oga": return "Ogg (códec sin verificar)";
            case "opus": return "Opus";
            case "m4a": return "M4A (códec sin verificar)";
            case "aac": return "AAC";
            default: return "";
        }
    }
    static boolean supported(String e) {return !codec(e).isEmpty();}
    static boolean losslessContainer(String e) {
        return e.equals("flac") || e.equals("wav") || e.equals("wave") || e.equals("aiff") || e.equals("aif");
    }
    static boolean openLicense(String url) {
        try {
            URI u = URI.create(url.trim());
            String host = u.getHost(), path = u.getPath();
            return ("https".equals(u.getScheme()) || "http".equals(u.getScheme()))
                && ("creativecommons.org".equalsIgnoreCase(host) || "www.creativecommons.org".equalsIgnoreCase(host))
                && (path.matches("/licenses/(by|by-sa|by-nc|by-nc-sa|by-nd|by-nc-nd)/[0-9.]+(/.*)?")
                    || path.matches("/publicdomain/(zero|mark)/[0-9.]+(/.*)?"));
        } catch(Exception e) {return false;}
    }
    static String norm(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+","")
            .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
    }
    static boolean matches(String query, String candidate) {
        String q=norm(query), c=norm(candidate);
        if(q.isEmpty()) return false;
        for(String token:q.split(" ")) if(!(" "+c+" ").contains(" "+token+" ")) return false;
        return true;
    }
    static long estimatedKbps(long bytes, double seconds) {
        return bytes>0 && seconds>0 ? Math.round(bytes*8.0/seconds/1000.0) : 0;
    }
    static String safeName(String title, String ext) {
        String s=title.replaceAll("[\\p{Cntrl}\\\\/:*?\"<>|]+","_").replaceAll("^\\.+","").trim();
        if(s.isEmpty()) s="Audio";
        if(s.length()>96) s=s.substring(0,96).trim();
        return s+"."+ext;
    }
    static String formatSize(long b) {
        return b>0 ? String.format(Locale.US,"%.1f MB",b/1000000.0):"tamaño no informado";
    }
}
