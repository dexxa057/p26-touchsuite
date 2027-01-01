package com.zinwa.p26touch;

import android.content.Context;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/** Shared immutable tree ensemble. Each leaf holds a log-odds increment.
 * Children are forward-only offsets in one validated preorder traversal. */
final class ShortlistRanker {
    static final int WIDTH=64;
    private static volatile ShortlistRanker shared;
    private final int[] roots, right;
    private final byte[] feature;
    private final float[] value;
    private final ByteBuffer packed;
    private static volatile boolean accelerated=true;
    private static native boolean evaluateTrees(ByteBuffer trees,float[][] rows,int first,float[] scores);

    static ShortlistRanker load(Context context) {
        ShortlistRanker local=shared;
        if(local!=null)return local;
        synchronized(ShortlistRanker.class) {
            if(shared!=null)return shared;
            try { shared=new ShortlistRanker(ModelData.open(context,"shortlist.idx")); }
            catch(Exception unavailable) { return null; }
            return shared;
        }
    }

    ShortlistRanker(ByteBuffer data) { this(data,WIDTH); }
    ShortlistRanker(ByteBuffer data,int expected) {
        data=data.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int magic=data.getInt(), width=data.getInt(), count=data.getInt(), n=data.getInt();
        if(magic!=0x34375253 || width!=expected || width>127 || count<=0 || count>256 || n<count ||
                n>count*127 || data.remaining()!=count+6*n)throw new IllegalArgumentException();
        packed=data.isDirect()?data.duplicate().position(0).slice().asReadOnlyBuffer():null;
        roots=new int[count];
        feature=new byte[n];
        right=new int[n];
        value=new float[n];
        int i=0;
        for(int t=0;t<count;t++) {
            roots[t]=i;
            int length=data.get()&255, end=i+length;
            if(length<1 || length>127 || end>n)throw new IllegalArgumentException();
            for(;i<end;i++) {
                int column=data.get()&255, offset=data.get()&255;
                if(column==255 ? offset!=0 : (column>=width || offset<2 || offset>=end-i))
                    throw new IllegalArgumentException();
                feature[i]=(byte)column;
                right[i]=i+offset;
                value[i]=data.getFloat();
                if(!Float.isFinite(value[i]))throw new IllegalArgumentException();
            }
        }
        if(i!=n)throw new IllegalArgumentException();
    }

    float score(float[] x) {
        float sum=0;
        for(int r:roots) {
            int i=r;
            while(feature[i]>=0)i=x[feature[i]]>value[i]?right[i]:i+1;
            sum+=value[i];
        }
        return sum;
    }

    // The insertion sort moves only the already scored prefix. The tail
    // of scores therefore remains in input order until that row is used.
    boolean batch(float[][] rows,int first,float[] scores) {
        if(!accelerated || packed==null || rows.length!=12 || scores.length!=12)return false;
        try { return evaluateTrees(packed,rows,first,scores); }
        catch(UnsatisfiedLinkError absent){accelerated=false;return false;}
    }

    void order(List<String> words,float[][] rows,float[] scores,int[] order) {
        boolean ready=words.size()==12 && batch(rows,0,scores);
        // Stable ties retain the original neural and n-gram ordering.
        for(int i=0;i<words.size();i++) {
            String word=words.get(i);
            float s=ready?scores[i]:score(rows[i]);
            // Narrow training streams have little evidence for evicting
            // a visible completion. Require a twofold odds gain there.
            if(rows[i][19]==0 && i<3)s+=.6931472f;
            int j=i;
            while(j>0 && scores[j-1]<s) {
                words.set(j,words.get(j-1));
                scores[j]=scores[j-1];
                order[j]=order[j-1];
                --j;
            }
            scores[j]=s;
            order[j]=i;
            words.set(j,word);
        }
    }
}
