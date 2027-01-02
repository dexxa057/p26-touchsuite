package com.zinwa.p26touch;

import android.content.Context;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/** Context-only second pass. Keep the 12 features of the original models intact.
 * The 32 positions here are internal. No personal data is loaded or saved here. */
final class ContextBridge {
    static final int WIDTH=24, HIDDEN=12, LIMIT=32;
    private static final long SEED=0xcbf29ce484222325L, P=1099511628211L;
    private final ByteBuffer data;
    private final int language,rows,start,pool;
    private final String[] suffixes;
    private final long[] suffixKeys;
    private Turns turns;
    private ResidualModel residual;
    SubwordModel subword;
    private final int[] buckets;
    private final float[] weights;
    static final class State {
        final String[] raw=new String[LIMIT], words=new String[LIMIT];
        final long[] history=new long[8];
        final float[][] input=new float[LIMIT][WIDTH];
        final float[] score=new float[LIMIT];
        int size,turn,quality;
        // The small list is independent of the order of the first twelve.
        final SubwordModel.State proposals=new SubwordModel.State();
        final ResidualModel.State recovery=new ResidualModel.State();
        final StateEvidence votes=new StateEvidence();
    }

    private static final class StateEvidence {
        int n;
        final String[] words=new String[12];
        final int[] kind=new int[12],prob=new int[12],support=new int[12];
    }

    /** TR82 stores a distilled probability and support per attested surface.
     * Keys are ordered by unsigned hash. A missing table preserves BR81. */
    static final class Turns {
        final ByteBuffer b;
        final int n,pool;
        final int[] bucket;
        Turns(ByteBuffer data,int lang) {
            b=data.slice().asReadOnlyBuffer().order(ByteOrder.BIG_ENDIAN);
            if(b.limit()<12 || b.getInt(0)!=0x54523832 || b.getInt(4)!=lang)
                throw new IllegalArgumentException("Invalid TR82 header");
            n=b.getInt(8);
            pool=12+n*12;
            if(n<1 || n>16000 || pool>=b.limit() || b.limit()-pool>65535)
                throw new IllegalArgumentException("Invalid TR82 sizes");
            bucket=directory(b,12,12,n);
        }
        void find(State s,long h,int depth) {
            int p=lookup(b,bucket,h);
            if(p==0)return;
            int score=b.get(p+8)&255;
            // Prefer a longer literal match over a suffix with a similar score.
            int value=score+(depth<=5?depth*3:0);
            if(value>s.quality){s.quality=value;s.turn=p;}
        }
        void apply(State s,List<String> base) {
            int p=s.turn;
            if(p==0 || base.size()<3)return;
            int q=b.get(p+8)&255,support=b.get(p+9)&255;
            if(q<212 || support<6)return;
            int off=pool+(b.getShort(p+10)&65535);
            if(off>=b.limit())return;
            int n=b.get(off)&255;
            if(n==0 || n>48 || off+1+n>b.limit())return;
            byte[] raw=new byte[n];
            b.duplicate().position(off+1).get(raw);
            String word=new String(raw,StandardCharsets.UTF_8);
            int old=base.indexOf(word);
            if(old==0)return;
            // Do not unseat the centre for a weakly attested continuation.
            // New spellings need independent support before entering the tray.
            boolean confirmed=false,exact=false;
            for(int i=0;i<s.votes.n;i++) {
                if(s.votes.prob[i]>=100 && s.votes.support[i]>=3 &&
                        word.equals(s.votes.words[i])) {
                    confirmed=true;
                    exact|=s.votes.kind[i]==0;
                }
            }
            // Adjacent ranks already share the same prior. Require both a
            // literal and a separate, non-literal vote to change the centre.
            boolean independent=false;
            if(exact)for(int i=0;i<s.votes.n;i++) {
                if(s.votes.kind[i]!=0 && s.votes.prob[i]>=128 && s.votes.support[i]>=5 &&
                        word.equals(s.votes.words[i])){independent=true;break;}
            }
            int to=independent && q>=236 && support>=14?0:q>=226 && support>=10?1:2;
            if(old<0 && !confirmed && support<8)return;
            if(old>=0 && old<=to)return;
            if(old>=0)base.remove(old);
            base.add(to,word);
            if(base.size()>12)base.remove(12);
        }
    }

    // Open addressing over public row offsets. Empty slots are zero.
    // Always check the full key, including the vote kind, on collisions.
    private static int[] directory(ByteBuffer b,int start,int stride,int n) {
        int[] slots=new int[Integer.highestOneBit(n+n/2)<<1];
        int mask=slots.length-1;
        for(int p=start;p<start+n*stride;p+=stride) {
            long key=b.getLong(p);
            int i=(int)(key^(key>>>32))&mask;
            while(slots[i]!=0)i=(i+1)&mask;
            slots[i]=p;
        }
        return slots;
    }
    private static int lookup(ByteBuffer b,int[] slots,long key) {
        int mask=slots.length-1;
        int i=(int)(key^(key>>>32))&mask;
        for(int p=slots[i];p!=0;p=slots[i]) {
            if(b.getLong(p)==key)return p;
            i=(i+1)&mask;
        }
        return 0;
    }

    static ContextBridge load(Context c,String lang) {
        try {
            if(routes==null)try { loadLanguages(c); } catch(IOException missing) { /* monolingual */ }
            ContextBridge result=new ContextBridge(ModelData.open(c,"bridge_"+lang+".idx"),
                    Arrays.asList(Prefs.LANG_CODES).indexOf(lang),
                    ModelData.open(c,"bridge_rank.idx"));
            try {result.turns=new Turns(ModelData.open(c,"turns_"+lang+".idx"),result.language);}
            catch(IOException | IllegalArgumentException absent) { /* Legacy bundle */ }
            result.residual=ResidualModel.load(c,lang,result.language);
            result.subword=SubwordModel.load(c,lang,result.language);
            return result;
        } catch(IOException | RuntimeException missing) { return null; }
    }

    ContextBridge(ByteBuffer table,int lang,ByteBuffer net) {
        data=table.slice().asReadOnlyBuffer().order(ByteOrder.BIG_ENDIAN);
        language=lang;
        if(data.limit()<16 || data.getInt()!=0x42523831 || lang<0 || lang>8 || data.getInt()!=lang)
            throw new IllegalArgumentException("Invalid BR81");
        rows=data.getInt();
        int n=data.getInt();
        if(n<0 || n>2048 || rows<=0 || rows>100000 || 16+n+14*rows>=data.limit())
            throw new IllegalArgumentException("Invalid BR81 lengths");
        byte[] raw=new byte[n];
        data.get(raw);
        suffixes=n==0?new String[0]:new String(raw,StandardCharsets.UTF_8).split(" ");
        suffixKeys=new long[suffixes.length];
        for(int i=0;i<suffixes.length;i++)suffixKeys[i]=hash(suffixes[i]);
        start=16+n;
        buckets=directory(data,start,14,rows);
        pool=start+14*rows;
        ByteBuffer b=net.slice().order(ByteOrder.LITTLE_ENDIAN);
        weights=new float[HIDDEN*(WIDTH+2)+1];
        if(b.remaining()!=12+4*weights.length || b.getInt()!=0x31385242 ||
                b.getInt()!=WIDTH || b.getInt()!=HIDDEN)throw new IllegalArgumentException("Invalid BR81 network");
        for(int i=0;i<weights.length;i++){
            weights[i]=b.getFloat();
            if(!Float.isFinite(weights[i]) || Math.abs(weights[i])>100)
                throw new IllegalArgumentException("Invalid BR81 weight");
        }
    }

    static long hash(String s) {
        long h=SEED;
        for(byte b:s.getBytes(StandardCharsets.UTF_8))h=(h^(b&255))*P;
        return h;
    }

    /** A single read-only vocabulary for the six Latin languages. Compare
     * likelihoods on a common scale only for next-word routing. */
    private static volatile ByteBuffer routes;

    private static synchronized void loadLanguages(Context c) throws IOException {
        if(routes!=null)return;
        ByteBuffer b=ModelData.open(c,"route.idx").slice().asReadOnlyBuffer().order(ByteOrder.BIG_ENDIAN);
        if(b.remaining()<8 || b.getInt(0)!=0x4c493831 || b.getInt(4)<1 || b.getInt(4)>60000 ||
                8+14*b.getInt(4)!=b.limit())throw new IOException("Invalid LI81");
        routes=b;
    }

    // Only acts as a veto. A disabled language must never become the
    // selected input language or supply a replacement.
    private static int foreign(String word,int enabled) {
        ByteBuffer b=routes;
        if(b==null || word==null || word.length()<3 || word.length()>32)return -1;
        long key=hash(word.toLowerCase(java.util.Locale.ROOT).replace('’',(char)39));
        int lo=0,hi=b.getInt(4)-1;
        while(lo<=hi) {
            int m=(lo+hi)>>>1,p=8+m*14;
            int order=Long.compareUnsigned(b.getLong(p),key);
            if(order>0)hi=m-1;
            else if(order<0)lo=m+1;
            else {
                int best=-1,score=256,local=256;
                for(int l=0;l<6;l++){
                    int cost=b.get(p+8+l)&255;
                    if((enabled&(1<<l))!=0)local=Math.min(local,cost);
                    else if(cost<score){score=cost;best=l;}
                }
                return score<=84 && local-score>=42?best:-1;
            }
        }
        return -1;
    }

    static boolean protectForeign(int mask,String prev2,String prev1,String typed) {
        int enabled=mask&63;
        if(enabled==0 || enabled==63)return false;
        int language=foreign(typed,enabled);
        // Accents and inflections can turn native words into homographs.
        // Inside a sentence require corroboration from the previous token.
        if(prev1==null || prev1.isEmpty())return language>=0;
        int prior=foreign(prev1,enabled);
        if(prior<0)return false;
        if(language>=0)return prior==language;
        return typed.length()>=2 && typed.length()<=4 &&
                (prev2==null || prev2.isEmpty() || foreign(prev2,enabled)==prior);
    }

    static int alternative(int current,int mask,String history) {
        ByteBuffer b=routes;
        if(b==null || current>=6 || Integer.bitCount(mask&63)<2 || history==null)return current;
        String s=history.toLowerCase(java.util.Locale.ROOT).replace('’',(char)39).trim();
        if(s.indexOf(' ')<0)return current;
        int[] cost=new int[6];
        int known=0,end=s.length();
        for(int depth=0;depth<6 && end>0;depth++){
            int pos=s.lastIndexOf(' ',end-1)+1;
            long h=hash(s.substring(pos,end));
            end=pos-1;
            int lo=0,hi=b.getInt(4)-1;
            while(lo<=hi){
                int mid=(lo+hi)>>>1,at=8+mid*14;
                int order=Long.compareUnsigned(b.getLong(at),h);
                if(order==0){
                    known++;
                    int weight=depth==0?4:depth==1?3:depth==2?2:1;
                    for(int i=0;i<6;i++)cost[i]+=weight*(b.get(at+8+i)&255);
                    break;
                }
                if(order<0)lo=mid+1; else hi=mid-1;
            }
        }
        if(known<2)return current;
        int winner=current;
        for(int i=0;i<6;i++)if((mask&(1<<i))!=0 && cost[i]<cost[winner])winner=i;
        // Six units per bit, with the most recent word weighted four times.
        return cost[current]-cost[winner]>=144?winner:current;
    }

    private int find(int type,long a,long b) {
        long key=((long)type<<61)|(((Long.rotateLeft(a,21)*P)^b)&0x1fffffffffffffffL);
        return lookup(data,buckets,key);
    }

    private void vote(State s,int kind,long a,long b) {
        int p=find(kind,a,b);
        if(p==0)return;
        int packed=data.getInt(p+8),offset=pool+(packed>>>8);
        if((packed&255)<12 || (data.getShort(p+12)&65535)<2 || offset>=data.limit())return;
        int n=data.get(offset)&255;
        if(n==0 || n>60 || offset+1+n>data.limit())return;
        byte[] bytes=new byte[n];
        data.duplicate().position(offset+1).get(bytes);
        remember(s,new String(bytes,StandardCharsets.UTF_8),kind,packed&255,data.getShort(p+12)&65535);
    }

    private static void remember(State s,String word,int kind,int probability,int support) {
        if(support<2 || probability<12)return;
        StateEvidence votes=s.votes;
        int pos=votes.n++;
        votes.words[pos]=word;
        votes.kind[pos]=kind;
        votes.prob[pos]=probability;
        votes.support[pos]=support;
    }

    private static void evidence(State s,String word,int kind,int probability,int support) {
        if(support<2 || probability<12)return;
        int i=0;
        while(i<s.size && !word.equals(s.words[i]))i++;
        if(i==s.size){
            if(i==LIMIT)return;
            s.words[s.size++]=word;
        }
        float[] x=s.input[i];
        x[7]=Math.max(x[7],probability/255f);
        x[8]=Math.max(x[8],Math.min(1f,(float)Math.log1p(support)/9));
        x[9]+=.25f;
        x[10+kind]=probability/255f;
    }

    // Called once, before the selection pass. No editor text is retained.
    boolean prepare(State s,String context,DialogueMemory memory,long[] tokens,int count,String last,String prior) {
        s.votes.n=s.turn=s.quality=s.size=0;
        s.recovery.clear();
        s.proposals.clear();
        boolean chars=language==6 || language==8;
        int end=context.length(),depth=0;
        long key=SEED;
        while(end>0 && depth<8){
            int pos=chars?context.offsetByCodePoints(end,-1):context.lastIndexOf(' ',end-1)+1;
            if(end>pos){
                // WindowModel stores h ^ (h >>> 32), its own inverse.
                long h=depth<count?tokens[depth]^(tokens[depth]>>>32):hash(context.substring(pos,end));
                s.history[depth++]=h;
                if(turns!=null && depth<=5) {
                    key=(key^h)*P;
                    if(depth>1 || pos==0)turns.find(s,key,depth);
                }
            }
            end=chars?pos:pos-1;
        }
        if(residual!=null)residual.contexts(s.recovery,s.history,depth);
        if(depth<2)return false;
        long[] h=s.history;
        DialogueMemory.Match exact=memory==null?null:memory.best(context,"");
        if(exact!=null && exact.depth>=2)remember(s,exact.word,0,exact.confidence,exact.count);
        boolean stem=false;
        long baseKey=0;
        for(int i=0;i<suffixes.length;i++){
            String suffix=suffixes[i];
            if(last.length()<=suffix.length() || !last.endsWith(suffix))continue;
            String base=last.substring(0,last.length()-suffix.length());
            if(base.length()<2 && base.charAt(0)<128)continue;
            long stemKey=hash(base);
            baseKey=stemKey;
            if(residual!=null){
                residual.probe(s.recovery,8,h[1],stemKey);
                residual.probe(s.recovery,9,h[1],suffixKeys[i]);
            }
            vote(s,1,h[1],suffixKeys[i]);
            vote(s,2,h[1],stemKey);
            if(turns!=null){
                long lead=(SEED^h[1])*P;
                turns.find(s,(lead^suffixKeys[i])*P^0x6d6f7270L,6);
                turns.find(s,(lead^stemKey)*P^0x7374656dL,7);
            }
            stem=true;
            break;
        }
        if(language==3 && last.length()>=4 && (!stem || residual!=null)){
            byte[] raw=last.getBytes(StandardCharsets.UTF_8);
            if(raw.length>=8){
                int k=raw.length-5;
                while((raw[k]&192)==128)k--;
                long endKey=hash(new String(raw,k,raw.length-k,StandardCharsets.UTF_8));
                if(!stem && raw.length>=9)vote(s,1,h[1],endKey);
                if(residual!=null)residual.probe(s.recovery,10,h[1],endKey);
            }
        }
        if(subword!=null && language!=3)subword.collect(s.proposals,h,depth,last,prior,baseKey);
        for(int d=3;d<=Math.min(depth,5);d++)vote(s,d,h[d-1],h[0]);
        if(depth>=6)vote(s,6,h[depth-1],h[0]);
        if(depth>=3)vote(s,7,h[2]*P^h[1],0);
        for(int i=0;i<s.votes.n;i++)if(s.votes.prob[i]>=51)return true;
        return false;
    }

    String completion(String history,String ascii){
        if(residual==null || history==null || history.isEmpty())return null;
        long[] keys=new long[3];
        int depth=0,end=history.length();
        while(end>0 && depth<3){
            int pos=history.lastIndexOf(' ',end-1)+1;
            if(pos<end)keys[depth++]=hash(history.substring(pos,end).toLowerCase(java.util.Locale.ROOT));
            end=pos-1;
        }
        if(depth==0)return null;
        String old=residual.completion(keys,depth,ascii);
        if(old!=null || subword==null)return old;
        int cut=history.lastIndexOf(' ');
        String prior=cut<0?"":history.substring(history.lastIndexOf(' ',cut-1)+1,cut);
        return subword.complete(keys,depth,history.substring(cut+1),prior,ascii);
    }

    void recover(WindowModel model,WindowModel.State w,List<String> base) {
        if(residual!=null)residual.apply(model,w,base);
        if(subword!=null)subword.recover(w.bridge.proposals,model,w,base);
    }

    void finish(State s,List<String> base) {
        if(turns!=null)turns.apply(s,base);
    }

    private float predict(float[] x) {
        int p=0;
        float z=weights[weights.length-1];
        for(int j=0;j<HIDDEN;j++){
            float a=weights[p++];
            for(int k=0;k<WIDTH;k++)a+=weights[p++]*x[k];
            z+=Math.max(0f,a)*weights[p++];
        }
        return z;
    }

    void rank(WindowModel.State w,List<String> base,String context,WindowModel model) {
        State s=w.bridge;
        if(base.size()!=12 || w.count<LIMIT || context.isEmpty())return;
        s.size=12;
        for(int i=0;i<LIMIT;i++)Arrays.fill(s.input[i],0);
        for(int i=0;i<12;i++)s.words[i]=base.get(i);
        StateEvidence v=s.votes;
        for(int i=0;i<v.n;i++)evidence(s,v.words[i],v.kind[i],v.prob[i],v.support[i]);
        int eligible=3;
        while(eligible<s.size && s.input[eligible][7]<.20f)eligible++;
        if(eligible==s.size)return;
        model.expand(w);
        for(int i=12;i<LIMIT && s.size<LIMIT;i++){
            String word=s.raw[i];
            int j=0;
            while(j<s.size && !word.equals(s.words[j]))j++;
            if(j==s.size)s.words[s.size++]=word;
        }
        // A non-eligible outsider can veto a change, never authorize one.
        // Score the centre (needed by x[22]), challenger and credible
        // outsiders before spending work on the rest of the shortlist.
        evaluate(s,w,0);
        evaluate(s,w,2);
        float margin=(language==6 || language==8)?3.2f:2.3f;
        boolean possible=false;
        for(int i=eligible;i<s.size;i++)if(s.input[i][7]>=.20f) {
            evaluate(s,w,i);
            if(s.score[i]-s.score[2]>=margin)possible=true;
        }
        if(!possible)return;
        for(int i=3;i<s.size;i++)if(s.input[i][7]<.20f)evaluate(s,w,i);
        choose(s,base);
    }

    private void evaluate(State s,WindowModel.State w,int i) {
        String word=s.words[i];
        float[] x=s.input[i];
        int k=0;
        while(k<LIMIT && !word.equals(s.raw[k]))k++;
        x[0]=(float)Math.log1p(i)/4;
        x[1]=i==0?1:0;
        x[2]=i<3?1:0;
        x[3]=i<12?1:0;
        x[4]=k/32f;
        int slot=k<LIMIT?w.best[k]:-1;
        double prior=slot<0?0:w.combined[slot];
        x[5]=(float)Math.log1p(1000*prior)/7;
        x[6]=slot<0?0:(float)Math.min(1,w.observed[slot]);
        x[18]=Math.min(12,word.length())/12f;
        x[19]=language==2 || language==7?1:0;
        x[20]=language==6 || language==8?1:0;
        x[21]=w.features[0][8]/5;
        x[22]=s.input[0][5];
        x[23]=s.input[0][7];
        s.score[i]=predict(x);
    }

    private void choose(State s,List<String> base) {
        int pick=3;
        for(int i=4;i<s.size;i++)if(s.score[i]>s.score[pick])pick=i;
        // Require stronger evidence for scripts with no word boundaries.
        float margin=(language==6 || language==8)?3.2f:2.3f;
        if(s.input[pick][7]<.20f || s.score[pick]-s.score[2]<margin)return;
        String word=s.words[pick];
        base.remove(word);
        base.add(2,word);
        if(base.size()>12)base.remove(12);
    }
}
