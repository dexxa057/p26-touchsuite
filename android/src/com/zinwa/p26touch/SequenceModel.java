package com.zinwa.p26touch;

import android.content.Context;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.nio.charset.StandardCharsets;

/** GR74: one recurrent cell for all languages, independent output heads.
 * The hidden state is rebuilt from the current input on every query. */
final class SequenceModel {
    static final int STEPS=8;
    private static final int LANGS=9,V=1536,D=32,H=48,G=3*H,WORDS=LANGS*V;
    private static final int BUCKETS=4096, PAD=WORDS+BUCKETS;
    private static final int INPUT=32+6*LANGS*(V-1)+2;
    private static final int OUTPUT=INPUT+PAD*(4+D);
    private static final int BIAS=OUTPUT+WORDS*(4+D);
    private static final int CORE=BIAS+4*WORDS, HH=G*(D+1), REDUCE=HH+G*(H+1);
    private static final int SIZE=CORE+4*(REDUCE+D*(H+1));
    private static volatile SequenceModel shared;
    private static volatile boolean accelerated=true;
    private final ByteBuffer data;
    private final Forms forms;
    private final Bias bias;

    // GO74 only supplies spellings. A class must point back to its exact
    // GR74 input id before it can enter the keyboard's prediction list.
    static final class Forms {
        private static final int RAW=16+3*(WORDS+1);
        private final ByteBuffer b;
        Forms(ByteBuffer source) {
            b=source.slice().order(ByteOrder.LITTLE_ENDIAN);
            if(b.limit()<RAW || b.getInt(0)!=0x34374f47 || b.getInt(4)!=LANGS ||
                    b.getInt(8)!=V || b.getInt(12)!=b.limit()-RAW || at(0)!=0 ||
                    at(WORDS)!=b.limit()-RAW)throw new IllegalArgumentException("Invalid GO74");
        }
        private int at(int i) {
            int p=16+3*i;
            return (b.getShort(p)&65535)|((b.get(p+2)&255)<<16);
        }
        String read(int i) {
            int a=at(i),end=at(i+1);
            if(a>=end || end-a>128 || end>b.limit()-RAW)return null;
            byte[] bytes=new byte[end-a];
            b.duplicate().position(RAW+a).get(bytes);
            return new String(bytes,StandardCharsets.UTF_8);
        }
    }

    // Sparse output bias conditioned on the last one to five words.
    // The high 12 bits address the directory. All offsets are relative
    // to this language, so a bad entry cannot select a foreign class.
    static final class Bias {
        private static final int PREFIX=4097*4;
        private final ByteBuffer b;
        Bias(ByteBuffer source) {
            b=source.slice().order(ByteOrder.LITTLE_ENDIAN);
            if(b.limit()<48 || b.getInt(0)!=0x3437424f || b.getInt(4)!=LANGS ||
                    b.getInt(8)!=48 || b.getInt(44)!=b.limit())throw new IllegalArgumentException("Invalid OB74");
            for(int i=0;i<LANGS;i++) {
                int start=b.getInt(8+i*4),end=b.getInt(12+i*4);
                if(start<48 || end>b.limit() || end-start<PREFIX || (end-start-PREFIX)%5!=0 ||
                        b.getInt(start)!=0 || b.getInt(start+PREFIX-4)!=(end-start-PREFIX)/5)
                    throw new IllegalArgumentException("Invalid OB74 directory");
            }
        }

        void collect(State w,int lang,long[] keys,int count) {
            int dir=b.getInt(8+4*lang),base=dir+PREFIX,max=b.getInt(dir+PREFIX-4);
            for(int k=count-1;k>=0;k--) {
                int key=(int)keys[k],wanted=key&0xfffff;
                int p=dir+4*(key>>>20),lo=b.getInt(p),end=b.getInt(p+4),hi=end;
                if(lo<0 || end>max || lo>=end)continue;
                while(lo<hi) {
                    int m=(lo+hi)>>>1;
                    if((b.getInt(base+5*m)&0xfffff)<wanted)lo=m+1;
                    else hi=m;
                }
                for(int i=lo;i<end && i<lo+3;i++) {
                    int pos=base+5*i;
                    if((b.getInt(pos)&0xfffff)!=wanted)break;
                    int bits=(b.get(pos+4)&255)<<12 | (b.getInt(pos)>>>20);
                    int id=bits&2047;
                    if(id>0 && id<V)w.votes[w.used++]=(k+1)<<16 | bits;
                }
            }
        }
    }

    private static Forms loadForms(Context c) {
        try { return new Forms(ModelData.open(c,"outputs.idx")); }
        catch(Exception unavailable) { return null; }
    }

    private static Bias loadBias(Context c) {
        try { return new Bias(ModelData.open(c,"output_bias.idx")); }
        catch(Exception unavailable) { return null; }
    }

    boolean canGenerate() { return forms!=null; }
    String word(int lang,int index) {
        if(forms==null || index<=0 || index>=V)return null;
        String s=forms.read(lang*V+index);
        return s!=null && id(lang,s)==index?s:null;
    }
    private volatile float[] fallback;
    private static native boolean evaluate(ByteBuffer data,int[] ids,int count,float[] scores);

    static SequenceModel load(Context c) {
        SequenceModel local=shared;
        if(local!=null)return local;
        synchronized(SequenceModel.class) {
            if(shared!=null)return shared;
            try { shared=new SequenceModel(ModelData.open(c,"sequence.idx"),loadForms(c),loadBias(c)); }
            catch(Exception unavailable) { return null; }
            return shared;
        }
    }

    SequenceModel(ByteBuffer input) { this(input,null,null); }

    SequenceModel(ByteBuffer input,Forms forms,Bias bias) {
        this.bias=bias;
        this.forms=forms;
        data=input.slice().order(ByteOrder.LITTLE_ENDIAN);
        if(data.limit()!=SIZE || data.getInt(0)!=0x34375247 || data.getInt(4)!=LANGS ||
                data.getInt(8)!=V || data.getInt(12)!=D || data.getInt(16)!=H ||
                data.getInt(20)!=STEPS || data.getInt(24)!=BUCKETS || data.getInt(28)!=PAD)
            throw new IllegalArgumentException("Invalid GR74");
        indexWords();
    }

    static final class State {
        final int[] ids=new int[STEPS*4+12];
        final float[] scores=new float[12];
        final int[] order=new int[12];
        final float[] head=new float[V];
        final int[] winners=new int[13];
        final int[] votes=new int[15];
        int length,used;
        int projected=-1;
        boolean haveBias;
    }

    private static int hash(String text,int start,int end) {
        int h=0x811c9dc5;
        for(int i=start;i<end;i++)h=(h^text.charAt(i))*16777619;
        return h^(h>>>16);
    }

    // GR74 dictionary only. No user spelling or lookup result is cached.
    // 1,535 entries per language, with a separate occupancy sentinel.
    private static final int SLOTS=4096;
    private final int[] fingerprints=new int[LANGS*SLOTS];
    private final short[] classes=new short[LANGS*SLOTS];

    private void indexWords() {
        for(int lang=0;lang<LANGS;lang++) {
            int begin=32+6*lang*(V-1),base=lang*SLOTS;
            for(int i=0;i<V-1;i++) {
                int h=data.getInt(begin+6*i);
                int value=data.getShort(begin+6*i+4)&65535;
                int pos=h&(SLOTS-1);
                while(classes[base+pos]!=0)pos=(pos+1)&(SLOTS-1);
                fingerprints[base+pos]=h;
                classes[base+pos]=(short)(1+(value<V?value:0));
            }
        }
    }

    private int id(int lang,String word) {
        int h=hash(word,0,word.length()),base=lang*SLOTS;
        int pos=h&(SLOTS-1);
        while(classes[base+pos]!=0) {
            if(fingerprints[base+pos]==h)return classes[base+pos]-1;
            pos=(pos+1)&(SLOTS-1);
        }
        return 0;
    }

    // Encoded from most recent to oldest. Suffix features are available
    // even if the full surface form is outside the input vocabulary.
    void push(State w,int lang,String word) {
        w.projected=-1;
        w.haveBias=false;
        int p=4*w.length++;
        w.ids[p]=lang*V+id(lang,word);
        w.ids[p+1]=w.ids[p+2]=w.ids[p+3]=PAD;
        if(lang!=2 && lang!=7)return;
        int n=word.length(),offset=WORDS+(lang==7?2048:0);
        int letters=word.codePointCount(0,n);
        int head=word.offsetByCodePoints(0,Math.min(letters,lang==7?2:3));
        w.ids[p+1]=offset+(hash(word,0,head)&1023);
        w.ids[p+2]=offset+1024+(hash(word,word.offsetByCodePoints(n,-1),n)&255);
        if(letters>1)w.ids[p+3]=offset+1280+Integer.remainderUnsigned(
                hash(word,word.offsetByCodePoints(n,-2),n),768);
    }

    private static float sigmoid(float x) { return (float)(1./(1.+Math.exp(-x))); }

    private static void linear(float[] a,int pos,int rows,float[] input,float[] output) {
        int bias=pos+rows*input.length;
        for(int i=0;i<rows;i++) {
            float sum=a[bias+i];
            for(float v:input)sum+=v*a[pos++];
            output[i]=sum;
        }
    }

    // The host and non-ARM fallback use exactly the quantized APK weights.
    void infer(State w) { infer(w,w.scores); }
    void project(State w,int lang) {
        w.ids[4*STEPS]=lang*V;
        infer(w,w.head);
        w.projected=lang;
    }
    private void infer(State w,float[] output) {
        if(accelerated && data.isDirect())try {
            if(evaluate(data,w.ids,w.length,output))return;
        } catch(UnsatisfiedLinkError absent) { accelerated=false; }
        float[] a=fallback;
        if(a==null) {
            a=new float[(SIZE-CORE)/4];
            data.duplicate().order(ByteOrder.LITTLE_ENDIAN).position(CORE).asFloatBuffer().get(a);
            fallback=a;
        }
        float[] h=new float[H],x=new float[D],g=new float[G],r=new float[G];
        for(int t=w.length-1;t>=0;t--) {
            for(int j=0;j<4;j++) {
                int id=w.ids[t*4+j];
                if(id==PAD)continue;
                int start=INPUT+4*PAD+id*D;
                float scale=data.getFloat(INPUT+4*id)*(j==0?1f:.5f);
                for(int k=0;k<D;k++)x[k]=(j==0?0:x[k])+scale*data.get(start+k);
            }
            linear(a,0,G,x,g);
            linear(a,HH,G,h,r);
            for(int k=0;k<H;k++) {
                float reset=sigmoid(g[k]+r[k]),z=sigmoid(g[H+k]+r[H+k]);
                float value=(float)Math.tanh(g[2*H+k]+reset*r[2*H+k]);
                h[k]=value+z*(h[k]-value);
            }
        }
        linear(a,REDUCE,D,h,x);
        for(int j=0;j<output.length;j++) {
            int id=output.length==V?w.ids[4*STEPS]+j:w.ids[4*STEPS+j];
            float dot=0;
            int offset=OUTPUT+4*WORDS+id*D;
            for(int k=0;k<D;k++)dot+=x[k]*data.get(offset+k);
            output[j]=data.getFloat(BIAS+id*4)+data.getFloat(OUTPUT+id*4)*dot;
        }
    }

    void score(State w,int lang,List<String> options) {
        for(int i=0;i<12;i++)w.ids[4*STEPS+i]=lang*V+id(lang,options.get(i));
        if(w.projected==lang){
            for(int i=0;i<12;i++)w.scores[i]=w.head[w.ids[4*STEPS+i]%V];
        } else infer(w);
    }

    // Support, depth, probability of an unknown continuation and input
    // vocabulary ids are measured BEFORE ranking. Do not mix the two
    // predictors on well-covered contexts in the low-resource streams.
    static boolean accepts(int lang,float[] row) {
        float support=row[7],depth=row[8];
        switch(lang) {
            case 0: case 4: return row[13]==0 || row[14]==0;
            case 1: case 7: return support<4 && depth<3;
            case 2: return row[13]==0;
            case 3: return row[5]>=.24f;
            case 5: return support<2 && depth>=3;
            case 6: case 8: return support<4;
            default: return false;
        }
    }

    void encode(State w,int lang,String s,boolean characters) {
        w.length=0;
        w.projected=-1;
        w.haveBias=false;
        int end=s.length();
        while(end>0 && w.length<STEPS) {
            int start=characters?s.offsetByCodePoints(end,-1):s.lastIndexOf(' ',end-1)+1;
            if(start<end)push(w,lang,s.substring(start,end));
            end=characters?start:start-1;
        }
    }

    private static final float[] WEIGHT={.12f,.04f,.25f,.04f,.04f,.25f,.12f,.12f,.04f};

    // Substitute a bounded share of the word network's log odds, keeping
    // the same observed counts and the first suggestion. Unknown heads
    // represent an entire class and cannot stand for a particular spelling.
    void refine(State w,int lang,List<String> words,float[] ranks,float[][] features) {
        if(w.length==0)return;
        if(!accepts(lang,features[0]))return;
        score(w,lang,words);
        int anchor=-1;
        float offset=0;
        for(int i=0;i<12;i++) {
            float prior=features[w.order[i]][0];
            if(w.ids[4*STEPS+i]%V==0 || prior<1e-6f)continue;
            float residual=w.scores[i]-(float)Math.log(prior);
            if(anchor<0) {
                anchor=i;
                offset=residual;
            } else {
                ranks[i]+=WEIGHT[lang]*Math.max(-3f,Math.min(3f,residual-offset));
            }
        }
        // The middle HUD slot is locked. Stop before it even on a large gain.
        for(int i=2;i<12;i++) {
            int index=w.order[i];
            String word=words.get(i);
            float s=ranks[i];
            int j=i;
            while(j>1 && ranks[j-1]<s) {
                words.set(j,words.get(j-1));
                w.order[j]=w.order[j-1];
                ranks[j]=ranks[j-1];
                --j;
            }
            ranks[j]=s;
            w.order[j]=index;
            words.set(j,word);
        }
    }

    // Enumerate the language's full output distribution, excluding the
    // unknown class. Scores are logits, so selection needs no softmax.
    private static native boolean selectHead(float[] scores,int[] indices);
    static void select(State w) {
        if(accelerated) {
            try { if(selectHead(w.head,w.winners))return; }
            catch(UnsatisfiedLinkError absent){accelerated=false;}
        }
        int n=0;
        for(int i=1;i<V;i++) {
            float s=w.head[i];
            if(n==13 && s<=w.head[w.winners[12]])continue;
            int k=Math.min(n,12);
            while(k>0 && s>w.head[w.winners[k-1]]) {
                w.winners[k]=w.winners[k-1];
                --k;
            }
            w.winners[k]=i;
            if(n<13)n++;
        }
    }

    // When the sparse bias guarantees a full projection, score the
    // twelve first-pass proposals by indexing that same distribution.
    void prepare(State w,int lang,float[][] features,long[] keys) {
        if(forms==null || w.length==0)return;
        w.used=0;
        if(bias!=null)bias.collect(w,lang,keys,(int)features[0][8]);
        w.haveBias=true;
        if(w.used>0 && accepts(lang,features[0]))project(w,lang);
    }

    void propose(State w,int lang,List<String> options,float[] ranks,float[][] features,long[] keys) {
        if(forms==null || w.length==0)return;
        if(!w.haveBias)prepare(w,lang,features,keys);
        // Only attempt a free replacement when the final word is weak
        // and unsupported. For character and Korean block predictions
        // the neural vocabulary is too narrow without a matched suffix.
        boolean weak=lang<6 && ranks[11]<-2.3f && features[w.order[11]][1]==0;
        int tail=weak?id(lang,options.get(11)):0;
        if(tail==0 && w.used==0)return;
        if(w.projected!=lang)project(w,lang);
        select(w);
        float peak=w.head[w.winners[0]];
        if(!Float.isFinite(peak))return;
        // A sparse prior acts in logit space. The 2.5 levels per bit
        // in OB74 describe an observed conditional, not a second vote
        // for every class. A small context is less reliable.
        float best=Float.NEGATIVE_INFINITY;
        int winner=0;
        boolean repeated=false;
        for(int k=0;k<w.used;k++) {
            int v=w.votes[k],index=v&2047,depth=v>>>16;
            float delta=w.head[index]-peak;
            if(delta < -10f)continue;
            float logPrior=((v>>>11&15)-15)*.27725887f;
            float score=logPrior+.22f*delta+(depth>=3?.45f:0f);
            if(score>best) { winner=index; best=score; repeated=(v&32768)!=0; }
        }
        if(winner!=0 && best>=-3.5f) {
            String surface=word(lang,winner);
            if(surface==null)return;
            int old=options.indexOf(surface);
            if(old>=0 && old<3)return;
            // Character scores use an absolute threshold. Chinese
            // character pairs have strong short-context support. Preserve
            // the third choice even at relatively low observed mass.
            float threshold=lang==6 ? -2f : lang==8 ? -2.5f :
                    (lang==5 ? -2.5f : -1.75f)+.5f*ranks[2];
            float protectedMass=lang==6 ? .03f : .125f;
            boolean promote=best>=threshold && features[w.order[2]][1]<protectedMass
                    && (lang!=4 || repeated);
            int position=promote?2:11;
            if(old>=0 && old<=position)return;
            options.remove(old<0?11:old);
            options.add(position,surface);
            return;
        }
        // Outside a matched context, the recurrent head may compete only
        // for the last slot of a weak tail. Compare two known classes.
        if(tail==0)return;
        for(int index:w.winners) {
            float s=w.head[index];
            if(s<peak-2.5f || s<=w.head[tail]+3f)return;
            String surface=word(lang,index);
            if(surface==null)return;
            if(!options.contains(surface)) {
                options.set(11,surface);
                return;
            }
        }
    }
}
