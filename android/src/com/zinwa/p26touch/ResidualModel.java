package com.zinwa.p26touch;

import android.content.Context;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** RS83. Word forms that can add information beyond the frozen model's tray.
 * The teacher runs off-device. Only 8-bit scores and public forms are shipped. */
final class ResidualModel {
    static final int LIMIT=64;
    private static final long SEED=0xcbf29ce484222325L,P=1099511628211L;
    private static final int STRIDE=13;
    private final ByteBuffer data;
    private final int[] heads;
    private final int pool,language;
    static final class State {
        final int[] rows=new int[22],kinds=new int[22];
        int size;
        boolean extend;
        void clear(){size=0;extend=false;}
    }

    static ResidualModel load(Context c,String lang,int code){
        try{return new ResidualModel(ModelData.open(c,"residual_"+lang+".idx"),code);}
        catch(java.io.IOException|IllegalArgumentException ex){return null;}
    }

    ResidualModel(ByteBuffer input,int lang){
        language=lang;
        data=input.slice().order(ByteOrder.BIG_ENDIAN);
        if(data.limit()<12 || data.getInt(0)!=0x52533833 || data.getInt(4)!=lang)
            throw new IllegalArgumentException("Invalid RS83 header");
        int count=data.getInt(8);
        pool=12+count*STRIDE;
        if(count<1 || count>32768 || pool>=data.limit() || data.limit()-pool>=1048576)
            throw new IllegalArgumentException("Invalid RS83 size");
        heads=new int[Integer.highestOneBit(count+count/2)<<1];
        for(int p=12;p<pool;p+=STRIDE){
            long k=data.getLong(p);
            int i=(int)(k^(k>>>32))&(heads.length-1);
            while(heads[i]!=0)i=(i+1)&(heads.length-1);
            heads[i]=p;
        }
    }

    static long key(int type,long x,long y){return (((SEED^type)*P^x)*P^y)*P;}
    void probe(State s,int kind,long x,long y){
        long k=key(kind,x,y);
        int mask=heads.length-1,i=(int)(k^(k>>>32))&mask;
        for(int p=heads[i];p!=0;p=heads[i]){
            if(data.getLong(p)==k && s.size<s.rows.length){
                int q=data.get(p+8)&255;
                int wins=(data.get(p+10)&255)>>>4;
                if(q>=100 && (q>=185 || wins>=2)){
                    s.rows[s.size]=p;
                    s.kinds[s.size++]=kind;
                    if(wins>=2 && q<205)s.extend=true;
                }
            }
            i=(i+1)&mask;
        }
    }

    // An actual prefix supplies far more evidence than the standalone
    // probabilities. The caller only uses these votes for an empty slot.
    String completion(long[] history,int depth,String prefix){
        int score=0;
        String answer=null;
        long last=history[0];
        long pair=depth>1?(history[1]^last)*P:0;
        for(int kind=depth<2?0:1;kind<=(depth>=3?3:depth-1);kind++){
            long k=key(kind,kind==0?0:history[Math.min(2,kind)],kind==2?pair:last);
            int mask=heads.length-1,i=(int)(k^(k>>>32))&mask;
            for(int p=heads[i];p!=0;p=heads[i]){
                if(data.getLong(p)==k){
                    int q=(data.get(p+8)&255)+Math.min(3,(data.get(p+10)&255)>>>4)*24;
                    if(q>=80 && q>score){
                        String candidate=word(p);
                        if(candidate!=null){
                            String ascii=PassportLayout.stripToAsciiLetters(candidate);
                            if(ascii.length()>prefix.length() && ascii.startsWith(prefix)){
                                score=q;
                                answer=candidate;
                            }
                        }
                    }
                }
                i=(i+1)&mask;
            }
        }
        return answer;
    }

    void contexts(State s,long[] h,int depth){
        if(depth<1)return;
        long last=h[0];
        if(depth==1){probe(s,0,0,last);return;}
        long pair=(h[1]^last)*P;
        probe(s,1,h[1],last);
        if(depth>=3){
            probe(s,2,h[2],pair);
            probe(s,3,h[2],last);
        }
        if(depth>=4){
            probe(s,4,h[depth-1],last);
            probe(s,5,h[depth-1],pair);
            probe(s,6,h[3],pair);
        }
        if(depth>=5)probe(s,7,h[4],last);
    }

    private String word(int p){
        int pos=pool+(data.getInt(p+9)&0xfffff);
        if(pos>=data.limit())return null;
        int n=data.get(pos)&255;
        if(n<1 || n>48 || pos+1+n>data.limit())return null;
        byte[] raw=new byte[n];
        data.duplicate().position(pos+1).get(raw);
        return new String(raw,StandardCharsets.UTF_8);
    }

    void apply(WindowModel model,WindowModel.State w,List<String> base){
        State s=w.bridge.recovery;
        if(s.size==0 || base.size()<3)return;
        String best=null;
        int highest=0,destination=2;
        for(int i=0;i<s.size;i++){
            int p=s.rows[i],kind=s.kinds[i];
            int q=data.get(p+8)&255,n=data.get(p+9)&255,wins=(data.get(p+10)&255)>>>4;
            if(wins==0 && (kind==0 || q<146 || n<4))continue;
            String candidate=word(p);
            if(candidate==null)continue;
            int old=base.indexOf(candidate);
            if(old==0)continue;
            int votes=1;
            for(int j=0;j<s.size;j++)if(j!=i && s.kinds[j]!=kind &&
                    (data.getInt(s.rows[j]+9)&0xfffff)==(data.getInt(p+9)&0xfffff))votes++;
            boolean precise=kind==1 || kind==2 || kind==5;
            boolean centre=precise && votes>1 && q>=183 && n>=8 && wins>=2;
            if(!centre && old>=0 && old<3)continue;
            int rank=old>=0?old:model.position(w,candidate);
            int trust=q+Math.min(wins,3)*24+Math.min(2,votes-1)*24+(precise?12:0);
            if(rank<12)trust+=12;
            else if(rank>=LIMIT && !precise && votes<2)trust-=25;
            if((language==6 || language==8) && !precise)trust-=20;
            if((wins<2 && votes<2) || trust<222 || trust<=highest)continue;
            highest=trust;best=candidate;destination=centre?0:2;
        }
        if(best!=null){
            base.remove(best);
            base.add(destination,best);
            if(base.size()>12)base.remove(12);
        }
    }
}
