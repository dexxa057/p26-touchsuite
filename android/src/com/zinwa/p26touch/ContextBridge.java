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
    private final float[] weights;
    static final class State {
        final String[] raw=new String[LIMIT], words=new String[LIMIT];
        final long[] history=new long[8];
        final float[][] input=new float[LIMIT][WIDTH];
        final float[] score=new float[LIMIT];
        int size;
    }

    static ContextBridge load(Context c,String lang) {
        try {
            if(routes==null)try { loadLanguages(c); } catch(IOException missing) { /* monolingual */ }
            return new ContextBridge(ModelData.open(c,"bridge_"+lang+".idx"),
                    Arrays.asList(Prefs.LANG_CODES).indexOf(lang),
                    ModelData.open(c,"bridge_rank.idx"));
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
        start=16+n;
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

    private static long hash(String s) {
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
        int lo=0,hi=rows-1;
        while(lo<=hi) {
            int m=(lo+hi)>>>1, pos=start+14*m;
            int order=Long.compareUnsigned(data.getLong(pos),key);
            if(order==0)return pos;
            if(order<0)lo=m+1; else hi=m-1;
        }
        return -1;
    }

    private void vote(State s,int kind,long a,long b) {
        int p=find(kind,a,b);
        if(p<0)return;
        int packed=data.getInt(p+8),offset=pool+(packed>>>8);
        if(offset>=data.limit())return;
        int n=data.get(offset)&255;
        if(n==0 || n>60 || offset+1+n>data.limit())return;
        byte[] bytes=new byte[n];
        data.duplicate().position(offset+1).get(bytes);
        evidence(s,new String(bytes,StandardCharsets.UTF_8),kind,packed&255,data.getShort(p+12)&65535);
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

    private void collect(State s,String context,DialogueMemory memory) {
        boolean chars=language==6 || language==8;
        int end=context.length(),depth=0;
        String last="";
        while(end>0 && depth<8){
            int pos=chars?context.offsetByCodePoints(end,-1):context.lastIndexOf(' ',end-1)+1;
            if(end>pos){
                String word=context.substring(pos,end);
                if(depth==0)last=word;
                s.history[depth++]=hash(word);
            }
            end=chars?pos:pos-1;
        }
        if(depth<2)return;
        long[] h=s.history;
        DialogueMemory.Match exact=memory==null?null:memory.best(context,"");
        if(exact!=null && exact.depth>=2)evidence(s,exact.word,0,exact.confidence,exact.count);
        boolean stem=false;
        for(String suffix:suffixes)if(last.length()>suffix.length() && last.endsWith(suffix)){
            String base=last.substring(0,last.length()-suffix.length());
            if(base.length()<2 && base.charAt(0)<128)continue;
            vote(s,1,h[1],hash(suffix));
            vote(s,2,h[1],hash(base));
            stem=true;
            break;
        }
        if(language==3 && !stem && last.length()>=6){
            byte[] raw=last.getBytes(StandardCharsets.UTF_8);
            if(raw.length>=9){
                int k=raw.length-5;
                while((raw[k]&192)==128)k--;
                vote(s,1,h[1],hash(new String(raw,k,raw.length-k,StandardCharsets.UTF_8)));
            }
        }
        for(int d=3;d<=Math.min(depth,5);d++)vote(s,d,h[d-1],h[0]);
        if(depth>=6)vote(s,6,h[depth-1],h[0]);
        if(depth>=3)vote(s,7,h[2]*P^h[1],0);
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

    void rank(WindowModel.State w,List<String> base,String context,DialogueMemory memory) {
        State s=w.bridge;
        if(base.size()!=12 || w.count<LIMIT || context.isEmpty())return;
        s.size=12;
        for(int i=0;i<LIMIT;i++)Arrays.fill(s.input[i],0);
        for(int i=0;i<12;i++)s.words[i]=base.get(i);
        collect(s,context,memory);
        for(int i=12;i<LIMIT && s.size<LIMIT;i++){
            String word=s.raw[i];
            int j=0;
            while(j<s.size && !word.equals(s.words[j]))j++;
            if(j==s.size)s.words[s.size++]=word;
        }
        for(int i=0;i<s.size;i++){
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
        choose(s,base);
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
