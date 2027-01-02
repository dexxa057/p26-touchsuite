package com.zinwa.p26touch;

import android.content.Context;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutionException;
import java.io.IOException;

/** Five preceding tokens and two suffix embeddings. The observed word forms
 * are kept intact. No generated inflection is ever committed by the IME. */
final class WindowModel {
    private static final int WIDTH=40, INPUTS=7, MAX=2048;
    // Six original rows, five PC74 rows and five WB74 rows, plus
    // five literal and four gapped SK74 rows. Every
    // off-network word may be distinct even on a five-token history.
    private static final int EXTRA=6*3+5*2+5*3+9*2;
    private static final double[] MASS=new double[256];
    static {
        for(int i=1;i<256;i++)MASS[i]=Math.pow(2,(i-255)/19.);
    }
    private final ByteBuffer data;
    private final boolean mixed, compact;
    private final NextRanker.Index prior;
    private final ShortlistRanker ranker;
    private FinalRanker second;
    DialogueMemory memory;
    ContextBridge bridge;
    private Context app;
    final SequenceModel sequence;
    final PhraseIndex phrases;
    final PhraseIndex posterior, skip;
    private static final long BEGIN=hash("^"), GAP=hash("*");
    private final int vocab,outputs,embedding,directory,index,stride,checkpoints,votes,offsets,raw;
    // A compact prefix directory narrows the sorted LM74 vocabulary.
    private final short[] idsByPrefix=new short[1025];
    private volatile byte[] fallback;
    private static volatile boolean accelerated=true;
    private static native double logits(ByteBuffer data,int embedding,int vocab,int n,int[] ids,float[] output,ByteBuffer expanded);
    private static native boolean expandWeights(ByteBuffer data,int embedding,int vocab,int n,ByteBuffer expanded);
    private volatile ByteBuffer expanded;
    private static native int selectBest(double[] observed,float[] scores,double[] combined,
            int[] best,int count,int limit,double blend,double factor);

    // Widen once per active model. All signed bytes are exactly representable
    // in FP16. Accumulation and normalization still use float and double.
    private ByteBuffer weights() {
        ByteBuffer ready=expanded;
        if(ready!=null || !data.isDirect())return ready;
        synchronized(this) {
            if(expanded!=null)return expanded;
            ByteBuffer out=ByteBuffer.allocateDirect(2*(160*280+80*160+outputs*80));
            if(expandWeights(data,embedding,vocab,outputs,out))expanded=out.asReadOnlyBuffer();
            return expanded;
        }
    }
    // A word boundary and the first prefix often ask the same neural
    // question. Cache just the last public-vocabulary input on this thread.
    // The scores below outputs are read-only after evaluate. All adaptive
    // votes, contexts and ranks are still recomputed on every call.
    private final Object frameId=new Object();
    static void forgetFrame(){work.remove();}
    static final class State {
        Object owner;
        final int[] previousIds=new int[INPUTS];
        double sum;

        double[][] sources;
        boolean tracking,bridgeActive;
        final String[] original=new String[12];
        final float[][] enhanced=new float[12][FinalRanker.WIDTH];
        String last,previous,context;
        final int[] ids=new int[INPUTS], extra=new int[EXTRA];
        final long[] keys=new long[5], tokens=new long[5];
        final float[] input=new float[280], hidden=new float[160], projection=new float[80], scores=new float[MAX+EXTRA];
        final double[] observed=new double[MAX+EXTRA];
        final ContextBridge.State bridge=new ContextBridge.State();
        int count;
        final int[] best=new int[ResidualModel.LIMIT], rows=new int[6];
        final int[] wordIds=new int[12];
        final int[] meta=new int[6], starts=new int[6], ends=new int[6];
        final double[] combined=new double[MAX+EXTRA];
        final float[][] features=new float[12][ShortlistRanker.WIDTH];
        final SequenceModel.State recurrent=new SequenceModel.State();
        final float[] ranks=new float[12];
    }
    private static final ThreadLocal<State> work=ThreadLocal.withInitial(State::new);

    static WindowModel load(Context c,String lang) {
        return load(c,lang,null);
    }

    // A cold multilingual load queues these independent reads before
    // submitting the primary model. No worker waits for a job behind it.
    // Other loads read synchronously. No data outlives the model snapshot.
    static final class Tables {
        private final Map<String,Future<ByteBuffer>> jobs=new HashMap<>();
        Tables(Context c,String lang,ExecutorService pool) {
            for(String family:new String[]{"predict","phrases","wb","skip"}) {
                String name=family+"_"+lang+".idx";
                jobs.put(name,pool.submit(()->ModelData.open(c,name)));
            }
        }
    }

    private static ByteBuffer table(Context c,String name,Tables prepared) throws IOException {
        if(prepared==null)return ModelData.open(c,name);
        Future<ByteBuffer> job=prepared.jobs.get(name);
        if(job==null)throw new IOException("Wrong language or missing model table");
        try { return job.get(); }
        catch(InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException(interrupted);
        } catch(ExecutionException failed) { throw new IOException(failed.getCause()); }
    }

    static WindowModel load(Context c,String lang,NextRanker.Index prior) {
        return load(c,lang,prior,null);
    }

    static WindowModel load(Context c,String lang,NextRanker.Index prior,Tables prepared) {
        try {
            ByteBuffer data=table(c,"predict_"+lang+".idx",prepared);
            PhraseIndex extra=null;
            try {
                extra=new PhraseIndex(table(c,"phrases_"+lang+".idx",prepared),
                    data.duplicate().order(ByteOrder.LITTLE_ENDIAN).getInt(20));
            } catch(Exception missing) { /* Original LM74/LQ74 without extra phrases. */ }
            PhraseIndex wb=null;
            if(extra!=null)try {
                wb=new PhraseIndex(table(c,"wb_"+lang+".idx",prepared),extra.words,true);
            } catch(Exception missing) { /* Optional on earlier builds. */ }
            PhraseIndex sk=null;
            if(wb!=null)try {
                sk=new PhraseIndex(table(c,"skip_"+lang+".idx",prepared),wb.words,0x34374b53);
            } catch(Exception missing) { /* WB74 remains usable without the gapped model. */ }
            WindowModel model=new WindowModel(data,prior,ShortlistRanker.load(c),extra,wb,sk,SequenceModel.load(c));
            model.app=c.getApplicationContext();
            model.second=FinalRanker.load(c,lang);
            model.memory=DialogueMemory.load(c,lang);
            model.bridge=ContextBridge.load(c,lang);
            return model;
        }
        catch(Exception unavailable) { return null; }
    }

    WindowModel(ByteBuffer buf) {
        this(buf,null,null);
    }

    WindowModel(ByteBuffer buf,NextRanker.Index prior,ShortlistRanker ranker) {
        this(buf,prior,ranker,null);
    }

    WindowModel(ByteBuffer buf,NextRanker.Index prior,ShortlistRanker ranker,PhraseIndex phrases) {
        this(buf,prior,ranker,phrases,null);
    }

    WindowModel(ByteBuffer buf,NextRanker.Index prior,ShortlistRanker ranker,PhraseIndex phrases,PhraseIndex wb) {
        this(buf,prior,ranker,phrases,wb,null);
    }

    WindowModel(ByteBuffer buf,NextRanker.Index prior,ShortlistRanker ranker,
                PhraseIndex phrases,PhraseIndex wb,PhraseIndex sk) {
        this(buf,prior,ranker,phrases,wb,sk,null);
    }

    private WindowModel(ByteBuffer buf,NextRanker.Index prior,ShortlistRanker ranker,
                        PhraseIndex phrases,PhraseIndex wb,PhraseIndex sk,SequenceModel sequence) {
        this.sequence=sequence;
        this.skip=sk;
        this.posterior=wb;
        this.phrases=phrases;
        this.prior=prior;
        this.ranker=ranker;
        data=buf.order(ByteOrder.LITTLE_ENDIAN);
        vocab=data.getInt(4);
        outputs=data.getInt(8);
        int n=data.getInt(12),edges=data.getInt(16),words=data.getInt(20);
        mixed=data.getInt(0)==0x3437514c;
        if((!mixed && data.getInt(0)!=0x34374d4c) || vocab<3 || vocab>16000 || outputs>MAX || outputs<16
                || outputs>vocab || n<1 || n>300000 || edges<n || edges>4*n || words<outputs || words>65535)
            throw new IllegalArgumentException();
        embedding=32+((vocab*10+3)&~3);
        directory=embedding+vocab*24+160*288+80*168+outputs*88;
        index=directory+4097*4;
        compact=data.getInt(24)<0;
        stride=compact?6:8;
        checkpoints=index+stride*n;
        votes=checkpoints+(compact?3*((n+15)/16)+4:8);
        offsets=votes+3*edges;
        raw=offsets+3*(words+1);
        if(directory!=32+(data.getInt(24)&Integer.MAX_VALUE) || data.getInt(index-4)!=n || data.getInt(votes-4)!=edges
                || data.limit()-raw!=data.getInt(28) || u24(raw-3)!=data.limit()-raw)
            throw new IllegalArgumentException();
        int next=0;
        for(int i=0;i<vocab;i++) {
            int bin=(int)(data.getLong(32+i*10)>>>53);
            if(bin>=1024)throw new IllegalArgumentException("Invalid LM74 word key");
            while(next<=bin)idsByPrefix[next++]=(short)i;
        }
        while(next<idsByPrefix.length)idsByPrefix[next++]=(short)vocab;
    }

    private int u24(int p) { return data.getInt(p)&0xffffff; }
    private static long hash(String w) {
        long h=0xcbf29ce484222325L;
        for(byte v:w.getBytes(StandardCharsets.UTF_8))h=(h^(v&255))*0x100000001b3L;
        return h^(h>>>32);
    }
    private int id(long key) {
        key&=Long.MAX_VALUE;
        int bin=(int)(key>>>53);
        int lo=idsByPrefix[bin],hi=idsByPrefix[bin+1]-1;
        while(lo<=hi) {
            int m=(lo+hi)>>>1;
            long h=data.getLong(32+m*10);
            if(h==key)return data.getShort(40+m*10)&65535;
            if(h<key)lo=m+1;
            else hi=m-1;
        }
        return 0;
    }
    private int row(long key) {
        int p=directory+4*((int)(key>>>32)&4095);
        int lo=data.getInt(p),hi=data.getInt(p+4)-1;
        while(lo<=hi) {
            int m=(lo+hi)>>>1;
            int order=Integer.compareUnsigned(data.getInt(index+stride*m),(int)key);
            if(order==0)return index+stride*m+4;
            if(order<0)lo=m+1;
            else hi=m-1;
        }
        return -1;
    }

    // Keep every key and every vote. Reconstruct the start from the nearest
    // checkpoint and at most 15 lengths. Cache both ends for feature reuse.
    private int metadata(int r) {
        return compact?data.getShort(r)<<20:data.getInt(r);
    }
    private int first(int r) {
        if(!compact)return data.getInt(r)&0xfffff;
        int m=(r-index-4)/6;
        int pos=u24(checkpoints+3*(m>>>4));
        for(int i=m&~15;i<m;i++)pos+=1+((data.get(index+6*i+5)>>>4)&3);
        return pos;
    }
    private int after(int r,int first) {
        return compact?first+1+((data.get(r+1)>>>4)&3):data.getInt(r+8)&0xfffff;
    }

    // Same affine layers on hosts without ARM64. Only the fallback copies
    // weights. Avoid per-byte ByteBuffer bounds and address checks there.
    private int layer(byte[] weights,int pos,float[] src,float[] dest,int n,boolean relu) {
        int k=pos+8*n;
        for(int i=0;i<n;i++) {
            float sum=0;
            for(float x:src)sum+=x*weights[k++];
            float v=data.getFloat(pos+4*i)+sum*data.getFloat(pos+4*(n+i));
            dest[i]=relu?Math.max(0,v):v;
        }
        return k;
    }
    private double evaluate(State w) {
        if(accelerated) {
            try {
                double sum=logits(data,embedding,vocab,outputs,w.ids,w.scores,weights());
                if(sum>0)return sum;
            } catch(UnsatisfiedLinkError absent) { accelerated=false; }
        }
        byte[] bytes=fallback;
        if(bytes==null) {
            bytes=new byte[directory];
            data.duplicate().get(bytes);
            fallback=bytes;
        }
        int j=0;
        for(int id:w.ids) {
            float scale=data.getFloat(embedding+id*4);
            int k=embedding+vocab*4+id*WIDTH/2;
            for(int i=0;i<WIDTH/2;i++) {
                int value=bytes[k+i]&255;
                w.input[j++]=scale*((value&15)-7);
                w.input[j++]=scale*((value>>>4)-7);
            }
        }
        int k=layer(bytes,embedding+24*vocab,w.input,w.hidden,160,true);
        k=layer(bytes,k,w.hidden,w.projection,80,false);
        layer(bytes,k,w.projection,w.scores,outputs,false);
        double max=-Double.MAX_VALUE,sum=0;
        for(int i=0;i<outputs;i++)max=Math.max(max,w.scores[i]);
        for(int i=0;i<outputs;i++) {
            w.scores[i]=(float)Math.exp((w.scores[i]-max)*.92);
            sum+=w.scores[i];
        }
        return sum;
    }

    int contextEvidence(String p2,String p1) {
        if(p1.isEmpty())return 0;
        long key=hash(p1)*0x9e3779b97f4a7c15L;
        key^=key>>>29;
        int pos=row(key);
        int score=pos<0?0:((metadata(pos)>>>20)&15);
        if(!p2.isEmpty()) {
            key=(key^hash(p2))*0x9e3779b97f4a7c15L;
            pos=row(key^(key>>>29));
            if(pos>=0)score+=16+4*((metadata(pos)>>>20)&15);
        }
        return score;
    }

    static final class PhraseIndex {
        private static final int DIRECTORY=16, START=DIRECTORY+4097*4;
        private static final double[] MASS=new double[32], PROB=new double[32];
        static {
            for(int i=0;i<32;i++) {
                MASS[i]=Math.pow(2.,(i-31)/5.);
                PROB[i]=Math.pow(2.,(i-31)/4.);
            }
        }
        final ByteBuffer b;
        final int base,rows,offsets,raw,words;
        final boolean smoothed;
        PhraseIndex(ByteBuffer input,int expected) {
            this(input,expected,false);
        }
        PhraseIndex(ByteBuffer input,int expected,boolean wb) {
            this(input,expected,wb?0x34374257:0x34374350);
        }
        PhraseIndex(ByteBuffer input,int expected,int magic) {
            smoothed=magic==0x34374257;
            b=input.duplicate().order(ByteOrder.LITTLE_ENDIAN);
            base=b.getInt(4);
            rows=b.getInt(8);
            words=b.getInt(12);
            if(b.getInt(0)!=magic || base!=expected || rows<=0 || rows>500000 ||
                    words<base || words>65535 || b.getInt(DIRECTORY)!=0 || b.getInt(START-4)!=rows)
                throw new IllegalArgumentException("Invalid phrase index");
            offsets=START+6*rows;
            raw=offsets+3*(words-base+1);
            if(raw>b.limit() || offset(0)!=0 || offset(words-base)!=b.limit()-raw)
                throw new IllegalArgumentException("Invalid phrase strings");
        }
        private int offset(int i) {
            int p=offsets+3*i;
            return (b.getShort(p)&65535)|((b.get(p+2)&255)<<16);
        }
        String word(int id) {
            int start=offset(id-base), end=offset(id-base+1);
            byte[] buf=new byte[end-start];
            b.duplicate().position(raw+start).get(buf);
            return new String(buf,StandardCharsets.UTF_8);
        }
        // Literal suffixes and single-gap patterns compete with the same
        // softmax. Do not feed gapped guesses into physical-prefix completion.
        private static final double[] LITERAL={.1,.35,.8,1,1.1};
        private static final int[] MASKS={19,20,28,11};
        // Same order as Prefs.LANG_CODES. A masked context never carries
        // more weight than a literal one of equal span and support.
        private static final double[] EXACT_WEIGHT={2,1,1.5,1,.5,2,1,.5,1};
        private static final double[] GAP_WEIGHT={.5,.5,.5,.5,.1,.5,.08,.1,.25};

        int complete(State w,int outputs,int n,int count,int lang) {
            boolean novel=lang==1 || lang==2 || lang==4 || lang>=6;
            int longest=0;
            for(int j=count;j>0;j--)if(w.rows[j]>=0) {longest=j; break;}
            // Frequent Chinese character pairs already have substantial
            // direct evidence. Reserve the backoff for sparser histories.
            if(lang==6 && longest>0 && ((w.meta[longest]>>>20)&15)>=5)return n;
            for(int j=count;j>=1 && j>=longest;j--) {
                n=add(w,outputs,n,w.keys[j-1],EXACT_WEIGHT[lang]*LITERAL[j-1],novel);
            }
            if(count>=3)for(int layout:MASKS) {
                int span=layout&7,mask=layout>>>3;
                if(count<span || longest>=span)continue;
                long key=0;
                for(int j=0;j<span;j++) {
                    key=(key^(j+1==mask?GAP:w.tokens[j]))*0x9e3779b97f4a7c15L;
                    key^=key>>>29;
                }
                n=add(w,outputs,n,key,GAP_WEIGHT[lang]*(mask==1?.25:span==3?.6:1),novel);
            }
            return n;
        }

        private int add(State w,int outputs,int n,long key,double weight,boolean novel) {
            int dir=DIRECTORY+4*((int)(key>>>24)&4095);
            int lo=b.getInt(dir),end=b.getInt(dir+4),hi=end;
            int wanted=(int)key&0xffffff;
            while(lo<hi) {
                int m=(lo+hi)>>>1;
                if((b.getInt(START+6*m)&0xffffff)<wanted)lo=m+1;
                else hi=m;
            }
            for(int i=lo;i<end && i<lo+2;i++) {
                int p=START+6*i;
                if((b.getInt(p)&0xffffff)!=wanted)break;
                int id=b.getShort(p+3)&65535,vote=b.get(p+5)&255,level=vote>>>5;
                if(id<2 || id>=words)continue;
                int slot=id;
                if(id>=outputs) {
                    slot=outputs;
                    while(slot<n && w.extra[slot-outputs]!=id)slot++;
                    if(slot==n) {w.extra[n-outputs]=id; w.scores[n++]=0;}
                }
                if(novel && w.observed[slot]>0)continue;
                double amount=weight*PROB[vote&31]*(level==0?.24:.44+.08*level);
                w.observed[slot]+=amount;
                if(w.tracking)w.sources[2][slot]+=amount;
            }
            return n;
        }

        // Back off across different token units. Korean uses whole blocks
        // and has very few repeated continuations. Chinese character pairs
        // often conflict with the more general context model.
        private static final double[] GENERAL={0,.28,.8,1,1};
        private static final double[] CHINESE={0,0,.4,.6,.8};
        // In the two smaller word corpora, allow single-word contexts but
        // cap their contribution to avoid displacing a stronger first choice.
        private static final double[] SPARSE={.25,.6,1,1.3,1.5};
        private static final double[] WB={.1,.28,.8,1,1};
        private static final double[] WB_GUARDED={.08,.22,.7,.9,1};
        private static final double[] WB_SPARSE={.03,.16,.44,.7,.9};
        private static final double[] WB_SOFT={.04,.16,.34,.56,.7};

        int collect(State w,int outputs,int n,int count,int lang,double sum,boolean partial) {
            double[] depth;
            if(smoothed)depth=lang==4?WB_GUARDED:lang==5?WB_SOFT:(lang==2 || lang==7)?WB_SPARSE:WB;
            else depth=lang==6?CHINESE:(lang==4 || lang==7)?SPARSE:GENERAL;
            boolean novel=smoothed && (lang==2 || lang==4 || lang==6);
            for(int j=count-1;j>=0 && depth[j]>0;j--) {
                int r=w.rows[j+1];
                // Once a physical prefix is available, keep a well-supported
                // primary continuation ahead of weaker contextual evidence.
                if(smoothed && partial && r>=0 && ((w.meta[j+1]>>>20)&15)>=3)continue;
                // In guarded languages do not reinforce the same word twice
                // or override a more specific row of the primary model.
                if(novel && w.rows[Math.min(j+2,5)]>=0)continue;
                if(!smoothed && lang!=7 && r>=0 && ((w.meta[j+1]>>>20)&15)>=(lang==4?4:3))continue;
                long key=w.keys[j];
                int dir=DIRECTORY+4*((int)(key>>>24)&4095);
                int lo=b.getInt(dir), end=b.getInt(dir+4),hi=end-1;
                int wanted=(int)key&0xffffff;
                while(lo<=hi) {
                    int m=(lo+hi)>>>1;
                    if((b.getInt(START+6*m)&0xffffff)<wanted)lo=m+1;
                    else hi=m-1;
                }
                for(int i=lo;i<end && i<lo+(smoothed?3:2);i++) {
                    int p=START+6*i;
                    if((b.getInt(p)&0xffffff)!=wanted)break;
                    int id=b.getShort(p+3)&65535,vote=b.get(p+5)&255;
                    if(id<2 || id>=words)continue;
                    int level=vote>>>5;
                    if(!smoothed && lang==4 && (level==0 || (level==1 &&
                            ((vote&31)<26 || id>=outputs || w.scores[id]<.01*sum))))continue;
                    int slot=id;
                    if(id>=outputs) {
                        slot=outputs;
                        while(slot<n && w.extra[slot-outputs]!=id)slot++;
                        if(slot==n) {w.extra[n-outputs]=id; w.scores[n++]=0;}
                    }
                    if(smoothed) {
                        if(novel && w.observed[slot]>0)continue;
                        double weight=depth[j]*(.45+.08*level);
                        double amount=PROB[vote&31]*weight;
                        w.observed[slot]+=amount;
                        if(w.tracking)w.sources[1][slot]+=amount;
                    } else {
                        double weight=depth[j]*(.52+.08*level);
                        double amount=MASS[vote&31]*weight;
                        w.observed[slot]+=amount;
                        if(w.tracking)w.sources[0][slot]+=amount;
                    }
                }
            }
            return n;
        }
    }

    // Dictionary-only direct mapped cache. Entries are immutable, so
    // concurrent prediction workers can safely replace the same slot.
    private static final class Spelling {
        final int id;
        final String value;
        Spelling(int i,String v){id=i;value=v;}
    }
    private final Spelling[] spellings=new Spelling[1024];

    private String word(int id) {
        int pos=id&1023;
        Spelling hit=spellings[pos];
        if(hit!=null && hit.id==id)return hit.value;
        String value=decodeWord(id);
        spellings[pos]=new Spelling(id,value);
        return value;
    }

    private String decodeWord(int id) {
        if(skip!=null && id>=skip.base)return skip.word(id);
        if(posterior!=null && id>=posterior.base)return posterior.word(id);
        if(phrases!=null && id>=phrases.base)return phrases.word(id);
        int a=u24(offsets+3*id),b=u24(offsets+3*id+3);
        byte[] utf=new byte[b-a];
        data.duplicate().position(raw+a).get(utf);
        return new String(utf,StandardCharsets.UTF_8);
    }

    private static final String[] KO="에게서 에서는 으로는 에게는 에서 으로 하고 보다 까지 부터 에게 은 는 이 가 을 를 와 과 도 에 의 로 만".split(" ");
    private static final String[] TR="lardan lerden ların lerin ları leri lar ler iyorum ıyorum uyorum üyorum iyor ıyor uyor üyor daki deki tan ten dan den nın nin nun nün yı yi yu yü ın in un ün ya ye da de ta te".split(" ");

    private int stemRow(int lang,String w) {
        if(lang!=2 && lang!=7)return -1;
        for(String suffix:lang==7?KO:TR) {
            int length=w.length()-suffix.length();
            if(length>=(lang==7?2:3) && w.endsWith(suffix)) {
                long key=hash("~"+w.substring(0,length))*0x9e3779b97f4a7c15L;
                return row(key^(key>>>29));
            }
        }
        return -1;
    }

    // Decode the tail only after reranking has left a credible vote
    // outside the first three. Its original position is still in best[].
    int position(State w,String candidate) {
        int wanted=id(hash(candidate));
        for(int i=12;i<w.count;i++) {
            int k=w.best[i];
            if(k<outputs ? k==wanted : candidate.equals(word(w.extra[k-outputs])))return i;
        }
        return ResidualModel.LIMIT;
    }

    void expand(State w) {
        for(int j=12;j<Math.min(ContextBridge.LIMIT,w.count);j++) {
            int slot=w.best[j];
            w.bridge.raw[j]=word(slot<outputs?slot:w.extra[slot-outputs]);
        }
    }

    List<String> predict(int lang,String p2,String p1,String history,int limit) {
        return predict(lang,p2,p1,history,limit,false);
    }

    List<String> predict(int lang,String p2,String p1,String history,int limit,boolean partial) {
        if(limit<1 || limit>12)throw new IllegalArgumentException("Invalid prediction count");
        State w=work.get();
        w.count=0;
        List<String> options=generate(lang,p2,p1,history,w.features,partial);
        String context=w.context;
        w.context=null;
        boolean finalPass=!partial && second!=null && w.tracking && ranker!=null
                && sequence!=null && sequence.canGenerate() && options.size()==12 && w.recurrent.length>0;
        if(finalPass)options.toArray(w.original);
        if(ranker!=null && options.size()==12)ranker.order(options,w.features,w.ranks,w.recurrent.order);
        if(!partial && ranker!=null && sequence!=null && options.size()==12) {
            sequence.prepare(w.recurrent,lang,w.features,w.keys);
            sequence.refine(w.recurrent,lang,options,w.ranks,w.features);
        }
        if(!partial && ranker!=null && sequence!=null && options.size()==12)
            sequence.propose(w.recurrent,lang,options,w.ranks,w.features,w.keys);
        if(finalPass) {
            FinalRanker.features(lang,options,w,sequence,w.enhanced);
            second.order(options,w.enhanced,w.ranks);
        }
        if(!partial && bridge!=null && w.bridgeActive && w.count>=ContextBridge.LIMIT)
            bridge.rank(w,options,context,this);
        if(!partial && bridge!=null && w.count>=12){
            bridge.finish(w.bridge,options);
            bridge.recover(this,w,options);
        }
        if(options.size()>limit)options.subList(limit,options.size()).clear();
        return options;
    }

    private float escape(int meta) {
        return mixed?(meta>>>24&63)/63f:(meta>>>24)/255f;
    }

    /** Generate the same twelve distinct candidates and features for both
     * the offline fitter and the keyboard. No profile or target is read. */
    List<String> generate(int lang,String p2,String p1,String history,float[][] features) {
        return generate(lang,p2,p1,history,features,false);
    }

    private List<String> generate(int lang,String p2,String p1,String history,float[][] features,boolean partial) {

        boolean characters=lang==6 || lang==8;
        String s=history.isEmpty()?(characters || p2.isEmpty()?p1:p2+" "+p1):history;
        s=Normalizer.normalize(s.toLowerCase(Locale.ROOT).replace('’','\'').trim(),Normalizer.Form.NFC);
        if(s.isEmpty())return Collections.emptyList();
        if(characters)s=s.replace(" ","");
        State w=work.get();
        Arrays.fill(w.ids,0,5,1);
        int count=0,end=s.length();
        String last="",penultimate="";
        long key=0;
        w.recurrent.length=0;
        while(end>0 && count<5) {
            int start=characters?s.offsetByCodePoints(end,-1):s.lastIndexOf(' ',end-1)+1;
            String part=s.substring(start,end);
            if(!part.isEmpty()) {
                if(count==0)last=part;
                else if(count==1)penultimate=part;
                long h=w.tokens[count]=hash(part);
                w.ids[4-count]=id(h);
                key=(key^h)*0x9e3779b97f4a7c15L;
                key^=key>>>29;
                w.keys[count++]=key;
            }
            end=characters?start:start-1;
        }
        for(int j=1;j<=2;j++)w.ids[j+4]=last.length()>j?id(hash("~"+last.substring(last.length()-j))):0;
        if(w.owner!=frameId || !Arrays.equals(w.previousIds,w.ids)) {
            w.owner=null;
            w.sum=evaluate(w);
            System.arraycopy(w.ids,0,w.previousIds,0,INPUTS);
            w.owner=frameId;
        }
        double sum=w.sum;
        Arrays.fill(w.observed,0.);
        w.tracking=!partial && second!=null && Prefs.getHybridRanking(app);
        if(w.tracking) {
            if(w.sources==null)w.sources=new double[3][MAX+EXTRA];
            else for(double[] source:w.sources)Arrays.fill(source,0.);
            w.last=last;
            w.previous=penultimate;
        }
        int n=outputs,support=0;
        double scale=1;
        // Walk from specific to general. Backoff weights remain valid even
        // if a redundant row was dropped by the packer.
        int layers=count;
        if(mixed && count>0 && count<5) {
            key=(key^BEGIN)*0x9e3779b97f4a7c15L;
            w.keys[layers++]=key^(key>>>29);
        }
        Arrays.fill(w.rows,-1);
        for(int j=layers-1;j>=-1;j--) {
            int r=j<0?(support<4?stemRow(lang,last):-1):row(w.keys[j]);
            if(r<0)continue;
            w.rows[j+1]=r;
            double weight=j<0?.32:1.;
            int meta=w.meta[j+1]=metadata(r);
            if(support==0)support=(meta>>>20)&15;
            int a=w.starts[j+1]=first(r),b=w.ends[j+1]=after(r,a);
            for(int i=a;i<b;i++) {
                int pos=votes+3*i;
                int id=data.getShort(pos)&65535;
                int slot=id;
                if(id>=outputs) {
                    slot=outputs;
                    while(slot<n && w.extra[slot-outputs]!=id)slot++;
                    if(slot==n) { w.extra[n-outputs]=id; w.scores[n++]=0; }
                }
                w.observed[slot]+=weight*scale*MASS[data.get(pos+2)&255];
            }
            scale*=1-weight*(1-escape(meta));
        }
        if(phrases!=null)n=phrases.collect(w,outputs,n,count,lang,sum,partial);
        if(posterior!=null)n=posterior.collect(w,outputs,n,count,lang,sum,partial);
        if(skip!=null && !partial)n=skip.complete(w,outputs,n,count,lang);
        // Give rare spellings a route into the shortlist even when they
        // fall outside the neural softmax. Strong OOV mass raises their prior.
        double blend;
        if(lang==0 || lang==3 || lang==5)blend=.25+.12*w.scores[0]/sum;
        else if(lang==1 || lang==2 || lang==4)blend=.50;
        else blend=Math.min(.74,.32+.035*Math.min(7,support)+.27*w.scores[0]/sum);
        boolean full=!partial && bridge!=null && features!=null;
        // The free third slot is less reliable for the Spanish hybrid ranker.
        if(full)w.bridge.proposals.expand=lang==1 || (lang==4 && !w.tracking);
        w.bridgeActive=full && bridge.prepare(w.bridge,s,memory,w.tokens,count,last,penultimate);
        final int limit=full && (w.bridge.recovery.extend || w.bridge.proposals.uncertain) ? ResidualModel.LIMIT :
                w.bridgeActive ? ContextBridge.LIMIT : 12;
        double factor=(1-blend+blend*scale)/sum;
        int size=0;
        if(accelerated && data.isDirect()) {
            try {size=selectBest(w.observed,w.scores,w.combined,w.best,n,limit,blend,factor);}
            catch(UnsatisfiedLinkError absent){accelerated=false;}
        }
        if(size==0) {
            for(int i=2;i<n;i++) {
                double score=w.observed[i]*blend+w.scores[i]*factor;
                w.combined[i]=score;
                if(size==limit && score<=w.combined[w.best[size-1]])continue;
                int k=Math.min(size,limit-1);
                while(k>0 && score>w.combined[w.best[k-1]]) { w.best[k]=w.best[k-1]; k--; }
                w.best[k]=i;
                if(size<limit)size++;
            }
        }
        w.count=size;
        if(limit>12)w.context=s;
        size=Math.min(12,size);
        List<String> result=new ArrayList<>(size);
        String two=penultimate.isEmpty()?"":penultimate+" "+last;
        int uni=prior==null?-1:prior.find(last);
        int bi=prior==null || two.isEmpty()?-1:prior.find(two);
        for(int j=0;j<size;j++) {
            int i=w.best[j],wid=i<outputs?i:w.extra[i-outputs];
            w.wordIds[j]=wid;
            String surface=word(wid);
            result.add(surface);
            if(limit>12)w.bridge.raw[j]=surface;
            if(features==null)continue;
            float[] x=features[j];
            Arrays.fill(x,0);
            x[0]=(float)(w.scores[i]/sum);
            x[1]=(float)w.observed[i];
            x[2]=(float)w.combined[i];
            x[3]=j;
            x[4]=i<outputs?i:outputs;
            x[5]=(float)(w.scores[0]/sum);
            x[6]=(float)scale;
            x[7]=support;
            x[8]=count;
            x[9]=(float)w.combined[w.best[0]];
            x[10]=(float)w.combined[w.best[2]];
            x[11]=surface.length();
            x[12]=last.length();
            x[13]=w.ids[4];
            x[14]=w.ids[3];
            x[15]=surface.equals(last)?1:0;
            x[16]=surface.equals(penultimate)?1:0;
            x[19]=mixed?1:0;
            x[20+lang]=1;
            x[59]=x[0]/Math.max(1e-10f,x[9]);
            x[60]=x[1]/Math.max(1e-10f,x[9]);
            x[61]=x[2]/Math.max(1e-10f,x[9]);
            x[62]=x[2]/Math.max(1e-10f,x[10]);
            x[63]=x[0]/Math.max(1e-10f,x[2]);
        }
        if(features!=null) {
            // Each backoff edge is read once for all twelve candidates.
            // Walk in reverse so a duplicate id keeps its first vote.
            for(int depth=0;depth<6;depth++) {
                if(w.rows[depth]<0)continue;
                int meta=w.meta[depth],offset=29+depth*5;
                float backoff=escape(meta);
                for(int j=0;j<size;j++) {
                    float[] x=features[j];
                    x[offset]=(meta>>>20)&15;
                    x[offset+1]=backoff;
                    x[offset+2]=mixed?meta>>>30:0;
                }
                int begin=w.starts[depth];
                for(int pos=w.ends[depth]-1;pos>=begin;pos--) {
                    int address=votes+3*pos;
                    int id=data.getShort(address)&65535;
                    for(int j=0;j<size;j++)if(w.wordIds[j]==id) {
                        features[j][offset+3]=(float)MASS[data.get(address+2)&255];
                        features[j][offset+4]=pos-begin+1;
                    }
                }
            }
            if(uni>=0)prior.fillProbabilities(uni,result,features,17);
            if(bi>=0)prior.fillProbabilities(bi,result,features,18);
        }
        if(!partial && sequence!=null && ranker!=null && features==w.features && size==12
                && (sequence.canGenerate() || SequenceModel.accepts(lang,features[0]))) {
            sequence.encode(w.recurrent,lang,s,characters);
        }
        return result;
    }
}
