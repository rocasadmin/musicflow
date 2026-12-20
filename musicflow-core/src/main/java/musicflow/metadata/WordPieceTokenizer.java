// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;
import java.util.*;
import java.text.Normalizer;

/** BERT uncased WordPiece tokenizer for the pinned all-MiniLM-L6-v2 vocabulary. */
public final class WordPieceTokenizer {
    private final Map<String,Integer> vocab=new HashMap<>();
    private final int unk,cls,sep;
    public WordPieceTokenizer(List<String> words){
        for(int i=0;i<words.size();i++)if(vocab.put(words.get(i),i)!=null)throw new IllegalArgumentException("Duplicate vocabulary");
        unk=required("[UNK]");cls=required("[CLS]");sep=required("[SEP]");
    }
    private int required(String s){Integer i=vocab.get(s);if(i==null)throw new IllegalArgumentException("Missing special token");return i;}
    public long[] encode(String text,int max){
        if(max<3||max>256)throw new IllegalArgumentException("Token limit");
        List<Long> ids=new ArrayList<>();ids.add((long)cls);
        String normalized=Normalizer.normalize(text==null?"":text.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("\\p{M}+","");
        StringBuilder word=new StringBuilder();List<String> words=new ArrayList<>();
        for(int i=0;i<normalized.length();){
            int c=normalized.codePointAt(i);i+=Character.charCount(c);
            if(Character.isWhitespace(c)||Character.isSpaceChar(c)||Character.isISOControl(c)){flush(word,words);continue;}
            int type=Character.getType(c);
            boolean punctuation=(c>=33&&c<=47)||(c>=58&&c<=64)||(c>=91&&c<=96)||(c>=123&&c<=126)||
                type==Character.CONNECTOR_PUNCTUATION||type==Character.DASH_PUNCTUATION||type==Character.START_PUNCTUATION||
                type==Character.END_PUNCTUATION||type==Character.INITIAL_QUOTE_PUNCTUATION||type==Character.FINAL_QUOTE_PUNCTUATION||
                type==Character.OTHER_PUNCTUATION||Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN;
            if(punctuation){flush(word,words);words.add(new String(Character.toChars(c)));}else word.appendCodePoint(c);
            if(words.size()>=max*2)break;
        }
        flush(word,words);
        for(String token:words){
            if(ids.size()>=max-1)break;
            List<Integer> pieces=split(token);
            for(int piece:pieces){if(ids.size()>=max-1)break;ids.add((long)piece);}
        }
        ids.add((long)sep);long[] result=new long[ids.size()];for(int i=0;i<ids.size();i++)result[i]=ids.get(i);return result;
    }
    private List<Integer> split(String token){
        if(token.length()>100)return List.of(unk);
        List<Integer> out=new ArrayList<>();int start=0;
        while(start<token.length()){
            int end=token.length();Integer value=null;
            while(end>start){
                value=vocab.get((start==0?"":"##")+token.substring(start,end));if(value!=null)break;end--;
            }
            if(value==null)return List.of(unk);
            out.add(value);start=end;
        }
        return out;
    }
    private static void flush(StringBuilder b,List<String> words){if(b.length()>0){words.add(b.toString());b.setLength(0);}}
}
