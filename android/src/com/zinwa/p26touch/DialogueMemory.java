package com.zinwa.p26touch;

import android.content.Context;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** DL80. Sorted suffixes of up to ten tokens, with and without a physical
 * initial. Each hypothesis stores its frequency and a calibrated, quantized
 * probability computed by the language's neural network at training time. */
final class DialogueMemory {
    private static final long SEED=0xcbf29ce484222325L, PRIME=1099511628211L;
    private static final int HEADER=16, STRIDE=24;
    private final ByteBuffer data;
    private final int language, rows, pool;

    static DialogueMemory load(Context context,String code) {
        try {
            int lang=java.util.Arrays.asList(Prefs.LANG_CODES).indexOf(code);
            return new DialogueMemory(ModelData.open(context,"dialogue_"+code+".idx"),lang);
        } catch(java.io.IOException | RuntimeException missing) {
            return null; // Existing keyboard remains useful with the previous asset set.
        }
    }

    DialogueMemory(ByteBuffer source,int lang) {
        data=source.slice().asReadOnlyBuffer().order(ByteOrder.BIG_ENDIAN);
        if(data.remaining()<HEADER || data.getInt(0)!=0x444c3830 || lang<0 || lang>=9 || data.getInt(12)!=lang)
            throw new IllegalArgumentException("DL80 header");
        language=lang;
        rows=data.getInt(4);
        pool=HEADER+rows*STRIDE;
        if(rows<1 || rows>200000 || data.getInt(8)<2 || data.getInt(8)!=data.limit()-pool)
            throw new IllegalArgumentException("DL80 size");
        heads=new int[Integer.highestOneBit(rows+rows/2)<<1];
        int mask=heads.length-1;
        for(int p=HEADER;p<pool;p+=STRIDE) {
            int at=slot(data.getLong(p),mask);
            while(heads[at]!=0)at=(at+1)&mask;
            heads[at]=p;
        }
    }

    // First-level buckets contain row indexes into the immutable public
    // table. A fingerprint miss still requires a full 64-bit comparison.
    private final int[] heads;
    private static int slot(long key,int mask) {
        return (int)(key^(key>>>32))&mask;
    }
    private int row(long key) {
        int mask=heads.length-1, at=slot(key,mask);
        for(int p=heads[at];p!=0;p=heads[at]) {
            if(data.getLong(p)==key)return p;
            at=(at+1)&mask;
        }
        return -1;
    }

    static final class Match {
        final String word;
        final int confidence,count,depth;
        Match(String word,int confidence,int count,int depth) {
            this.word=word;this.confidence=confidence;this.count=count;this.depth=depth;
        }
    }

    Match best(String history,String ascii) {
        if(history==null || history.isEmpty())return null;
        String text=history.trim().toLowerCase(Locale.ROOT).replace('’',(char)39);
        byte[] utf8=text.getBytes(StandardCharsets.UTF_8);
        int end=utf8.length;
        boolean characters=language==6 || language==8;
        boolean typing=!ascii.isEmpty();
        long hash=SEED;
        Match best=null;
        for(int depth=1;depth<=(typing?6:10) && end>0;depth++) {
            int start=end;
            if(characters) {
                start--;
                while(start>0 && (utf8[start]&192)==128)start--;
            } else while(start>0 && utf8[start-1]!=32)start--;
            if(end==start)break;
            for(int j=start;j<end;j++)hash=(hash^(utf8[j]&255))*PRIME;
            hash*=PRIME;
            end=characters?start:start-1;
            long key=hash&Long.MAX_VALUE;
            if(typing)key=((key^ascii.charAt(0))*PRIME)|Long.MIN_VALUE;
            int at=row(key);
            if(at<0)continue;
            for(int i=0;i<2;i++) {
                int p=data.getInt(at+12+4*i), score=p>>>24,off=pool+(p&0xffffff);
                if(score<12 || off<=pool || off>=data.limit())continue;
                int count=data.getShort(at+20+2*i)&65535;
                if(count<2 || data.getInt(at+8)<count)continue;
                if(best!=null && score+5*depth<best.confidence+5*best.depth)continue;
                int len=data.get(off)&255;
                if(len<1 || len>64 || off+1+len>data.limit())continue;
                byte[] raw=new byte[len];
                for(int n=0;n<len;n++)raw[n]=data.get(off+1+n);
                String word=new String(raw,StandardCharsets.UTF_8);
                if(typing) {
                    String normalized=PassportLayout.stripToAsciiLetters(word);
                    if(normalized.length()<=ascii.length() || !normalized.startsWith(ascii))continue;
                }
                best=new Match(word,score,count,depth);
                break;
            }
        }
        return best;
    }
}
