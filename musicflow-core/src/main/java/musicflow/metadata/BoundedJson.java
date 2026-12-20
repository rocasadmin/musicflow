// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;

import java.io.IOException;
import java.util.*;
import java.math.BigDecimal;

/** Strict, bounded JSON decoder for the standalone metadata prototype. */
final class BoundedJson {
    private final String s;
    private int i, nodes;
    private BoundedJson(String s) { this.s=s; }
    static Object parse(String s) throws IOException {
        if(s==null || s.length()>2*1024*1024) throw new IOException("Invalid JSON size");
        BoundedJson p=new BoundedJson(s);
        Object value=p.value(0);
        p.space();
        if(p.i!=s.length()) throw p.invalid();
        return value;
    }
    private IOException invalid(){return new IOException("Malformed metadata JSON at offset "+i);}
    private void space(){while(i<s.length() && " \t\r\n".indexOf(s.charAt(i))>=0)i++;}
    private boolean take(char c){space();if(i<s.length() && s.charAt(i)==c){i++;return true;}return false;}
    private void expect(char c)throws IOException{if(!take(c))throw invalid();}
    private Object value(int depth)throws IOException {
        if(depth>48 || ++nodes>150000) throw new IOException("Metadata JSON complexity limit");
        space(); if(i>=s.length())throw invalid();
        char c=s.charAt(i);
        if(c=='{'){
            i++; Map<String,Object> m=new LinkedHashMap<>();
            if(take('}'))return m;
            do {space();String key=string();expect(':');if(m.containsKey(key))throw invalid();m.put(key,value(depth+1));}while(take(','));
            expect('}');return m;
        }
        if(c=='['){
            i++;List<Object> a=new ArrayList<>();
            if(take(']'))return a;
            do{a.add(value(depth+1));}while(take(','));
            expect(']');return a;
        }
        if(c=='"')return string();
        if(s.startsWith("true",i)){i+=4;return Boolean.TRUE;}
        if(s.startsWith("false",i)){i+=5;return Boolean.FALSE;}
        if(s.startsWith("null",i)){i+=4;return null;}
        int start=i;
        if(c=='-')i++;
        if(i>=s.length())throw invalid();
        if(s.charAt(i)=='0')i++;
        else {if(s.charAt(i)<'1'||s.charAt(i)>'9')throw invalid();digits();}
        if(i<s.length()&&s.charAt(i)=='.'){i++;if(!digits())throw invalid();}
        if(i<s.length()&&(s.charAt(i)=='e'||s.charAt(i)=='E')){
            i++;if(i<s.length()&&(s.charAt(i)=='+'||s.charAt(i)=='-'))i++;
            if(!digits())throw invalid();
        }
        if(i-start>64)throw invalid();
        try{return new BigDecimal(s.substring(start,i));}catch(NumberFormatException e){throw invalid();}
    }
    private boolean digits(){int start=i;while(i<s.length()&&s.charAt(i)>='0'&&s.charAt(i)<='9')i++;return i>start;}
    private String string()throws IOException{
        if(i>=s.length()||s.charAt(i++)!='"')throw invalid();
        StringBuilder b=new StringBuilder();
        while(i<s.length()){
            char c=s.charAt(i++);
            if(c=='"'){String str=b.toString();for(int k=0;k<str.length();k++){char x=str.charAt(k);if(Character.isHighSurrogate(x)){if(++k>=str.length()||!Character.isLowSurrogate(str.charAt(k)))throw invalid();}else if(Character.isLowSurrogate(x))throw invalid();}return str;}
            if(c<32)throw invalid();
            if(c!='\\'){b.append(c);continue;}
            if(i==s.length())throw invalid();
            switch(s.charAt(i++)){
                case '"':b.append('"');break;case '\\':b.append('\\');break;case '/':b.append('/');break;
                case 'b':b.append('\b');break;case 'f':b.append('\f');break;case 'n':b.append('\n');break;case 'r':b.append('\r');break;case 't':b.append('\t');break;
                case 'u':
                    if(i+4>s.length())throw invalid();
                    int n=0;for(int k=0;k<4;k++){char h=s.charAt(i++);int d=Character.digit(h,16);if(d<0||h>127)throw invalid();n=n*16+d;}b.append((char)n);break;
                default:throw invalid();
            }
        }
        throw invalid();
    }
}
