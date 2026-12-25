package com.zinwa.p26touch;

import android.content.Context;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Short utterances and inflection backoff. No editor content is persisted here. */
final class Dialogue {
    static final int FEATURES=31;
    private static final String[][] ENDINGS={
        "aient ions ment aux ées és ent ez er é s".split(" "),
        "n't 're 've 'll 's ing ies ed ly s".split(" "),
        "iyorum ıyorum uyorum üyorum iyor ıyor uyor üyor ler lar den dan de da ye ya mi mı mu mü".split(" "),
        "ungen ung chen lich en st er es em e".split(" "),
        "ando iendo mente ado ada os as ar ir er".split(" "),
        "ando endo mente ato ata are ere ire di lo la".split(" "),
        {},
        "습니다 습니까 에서 으로 하고 지만 에게 은 는 이 가 을 를 와 과 도 에 의 로 요 다".split(" "),
        {}
    };
    static String form(int l,String word) {
        for(String suffix:ENDINGS[l])if(word.length()>suffix.length()+(l==7?0:1) && word.endsWith(suffix))return suffix;
        return "";
    }

    private final ByteBuffer data;
    private final int entries,edges,offsets,pool;
    private final AtomicReferenceArray<String> vocabulary;
    final Network network;
    private Dialogue(ByteBuffer b,Network network) {
        this.network=network;
        data=b;
        entries=b.getInt(4);
        int n=b.getInt(8),words=b.getInt(12);
        if(b.getInt(0)!=0x44473733 || entries<=0 || entries>65535 || n<entries || n>65535 ||
                words<1 || words>65535)throw new IllegalArgumentException();
        edges=16+11*entries;
        offsets=edges+3*n;
        pool=offsets+3*(words+1);
        if(offset(words)!=b.limit())throw new IllegalArgumentException();
        vocabulary=new AtomicReferenceArray<>(words);
    }
    static Dialogue load(Context ctx,String lang) {
        try {
            Network net=null;
            try { net=new Network(ModelData.open(ctx,"net_"+lang+".idx")); }
            catch(Exception missing) { /* statistics-only mode */ }
            return new Dialogue(ModelData.open(ctx,"dialog_"+lang+".idx"),net);
        } catch(Exception e) { return null; }
    }
    private int offset(int id) { return pool+(data.getInt(offsets+id*3)>>>8); }
    private String word(int id) {
        String found=vocabulary.get(id);
        if(found==null) {
            int p=offset(id);
            byte[] raw=new byte[offset(id+1)-p];
            data.duplicate().position(p).get(raw);
            found=new String(raw,StandardCharsets.UTF_8);
            vocabulary.set(id,found);
        }
        return found;
    }
    private void add(NextRanker ranker,String key,int feature,double weight) {
        long h=ContextualLanguageModel.hash64(key);
        int lo=0,hi=entries-1;
        while(lo<=hi) {
            int mid=(lo+hi)>>>1,p=16+mid*11;
            int cmp=Long.compareUnsigned(data.getLong(p),h);
            if(cmp<0)lo=mid+1;
            else if(cmp>0)hi=mid-1;
            else {
                int pos=edges+3*(data.getShort(p+8)&65535),n=data.get(p+10)&255;
                for(int i=0;i<n;i++,pos+=3) {
                    double[] f=ranker.slot(word(data.getShort(pos)&65535));
                    if(f==null)continue;
                    f[feature]=Math.max(f[feature],weight*(data.get(pos+2)&255)/255.);
                    if(feature==21 || feature==23)f[feature+1]=Math.max(f[feature+1],weight/(i+1));
                }
                return;
            }
        }
    }
    void vote(NextRanker r,int lang,String a,String b,String history,double weight) {
        if(b.isEmpty())return;
        if(!a.isEmpty()) {
            int end=history.length()-a.length()-b.length()-2;
            if(end>0 && history.endsWith(" "+a+" "+b))
                add(r,"l"+history.substring(history.lastIndexOf(' ',end-1)+1),27,weight);
            add(r,"t"+a+" "+b,23,weight);
        } else add(r,"s"+b,26,weight);
        String tag=form(lang,b);
        if(!tag.isEmpty())add(r,"m"+tag,25,weight);
        add(r,"w"+b,21,weight);
    }

    /** One hidden ReLU layer, signed int8 matrices with independent scales. */
    static final class Network {
        final float mix,margin;
        final float[] hidden,output;
        final int width;
        Network(ByteBuffer b) {
            if(b.getInt()!=0x4e4e3733 || b.getInt()!=FEATURES)throw new IllegalArgumentException();
            width=b.getInt();
            mix=b.getFloat(); margin=b.getFloat();
            if(width<1 || width>64 || mix<0 || mix>1)throw new IllegalArgumentException();
            hidden=matrix(b,width*(FEATURES+1));
            output=matrix(b,width+1);
            if(b.hasRemaining())throw new IllegalArgumentException();
        }
        static float[] matrix(ByteBuffer b,int n) {
            float scale=b.getFloat();
            float[] values=new float[n];
            for(int i=0;i<n;i++)values[i]=b.get()*scale;
            return values;
        }
        double score(double[] f) {
            int pos=0;
            double sum=output[width];
            for(int i=0;i<width;i++) {
                double acc=0;
                for(int j=0;j<FEATURES;j++)acc+=f[j]*hidden[pos++];
                sum+=Math.max(0,acc+hidden[pos++])*output[i];
            }
            return sum;
        }
    }
}
