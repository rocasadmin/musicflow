// SPDX-License-Identifier: GPL-3.0-or-later
package musicflow.metadata;
import java.util.*;
public final class WordPieceTokenizerTest {
    public static void main(String[] args){
        var t=new WordPieceTokenizer(List.of("[UNK]","[CLS]","[SEP]","rock","##s","!","cafe"));
        check(Arrays.equals(t.encode("ROCKS!",12),new long[]{1,3,4,5,2}));
        check(Arrays.equals(t.encode("Café",12),new long[]{1,6,2}));
        check(Arrays.equals(t.encode("unknown",12),new long[]{1,0,2}));
        check(Arrays.equals(t.encode("rocks rocks rocks",4),new long[]{1,3,4,2}));
        check(Arrays.equals(t.encode("",12),new long[]{1,2}));
        System.out.println("5 tokenizer checks passed");
    }
    private static void check(boolean v){if(!v)throw new AssertionError("WordPiece tokenizer");}
}