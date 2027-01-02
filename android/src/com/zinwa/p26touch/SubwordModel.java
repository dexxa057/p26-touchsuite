package com.zinwa.p26touch;

import android.content.Context;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** SW84. Each row points directly to a public word, including forms outside
 * the old neural vocabulary. Network scores were distilled off the phone. */
final class SubwordModel {
    static final int DIRECTORY=12, START=DIRECTORY+4097*4, WIDTH=15;
    private static final long B=0xcbf29ce484222325L, P=1099511628211L;
    final ByteBuffer bytes;
    final int language,pool;

    static final class State {
        final int[] rows=new int[24],kinds=new int[24];
        int n;
        boolean uncertain, expand;
        void clear(){n=0;uncertain=false;}
    }

    static SubwordModel load(Context c,String lang,int code){
        try{return new SubwordModel(ModelData.open(c,"subword_"+lang+".idx"),code);}
        catch(IOException|IllegalArgumentException ex){return null;}
    }
    SubwordModel(ByteBuffer input,int lang){
        bytes=input.slice().asReadOnlyBuffer().order(ByteOrder.BIG_ENDIAN);
        language=lang;
        if(bytes.limit()<START || bytes.getInt(0)!=0x53573834 || bytes.getInt(4)!=lang)
            throw new IllegalArgumentException("Invalid SW84 header");
        int count=bytes.getInt(8);
        pool=START+count*WIDTH;
        if(count<1 || count>128000 || pool>=bytes.limit() || bytes.getInt(DIRECTORY)!=0 ||
                bytes.getInt(START-4)!=count)throw new IllegalArgumentException("Invalid SW84 directory");
    }
    private int u(int i){return bytes.get(i)&255;}
    private String word(int addr){
        int offset=bytes.getInt(addr+8);
        if(offset<0 || offset>=bytes.limit()-pool)return null;
        int n=u(pool+offset);
        if(n==0 || n>48 || pool+offset+1+n>bytes.limit())return null;
        byte[] raw=new byte[n];
        bytes.duplicate().position(pool+offset+1).get(raw);
        return new String(raw,StandardCharsets.UTF_8);
    }
    private void find(State state,int kind,long x,long y){
        long key=(((B^kind)*P^x)*P^y)*P;
        int dir=DIRECTORY+4*(int)(key>>>52);
        int a=bytes.getInt(dir), end=bytes.getInt(dir+4), b=end;
        if(a<0 || a>=b || b>bytes.getInt(8))return;
        while(a<b){
            int m=(a+b)>>>1;
            if(Long.compareUnsigned(bytes.getLong(START+m*WIDTH),key)<0)a=m+1;
            else b=m;
        }
        for(int i=a;i<end && state.n<state.rows.length;i++){
            int p=START+i*WIDTH;
            if(bytes.getLong(p)!=key)break;
            state.rows[state.n]=p;
            state.kinds[state.n++]=kind;
            if(state.expand ? u(p+12)>=60 && u(p+13)>=4 : u(p+14)>0 && u(p+12)>=40)state.uncertain=true;
        }
    }
    private static long tail(String word){
        int n=word.codePointCount(0,word.length());
        return ContextBridge.hash(n<=2?word:word.substring(word.offsetByCodePoints(0,n-2)));
    }
    void collect(State s,long[] h,int depth,String last,String prior,long stem){
        s.clear();
        if(depth<1 || last.isEmpty())return;
        if(depth==1){find(s,0,0,h[0]);return;}
        long a=h[0], b=h[1], part=tail(last);
        find(s,1,b,a);
        find(s,2,b,part);
        if(stem!=0)find(s,3,b,stem);
        if(language==2 || language==3 || language==7)find(s,4,tail(prior),part);
        if(depth>=3){
            long pair=(b^a)*P;
            find(s,5,h[2],pair);
            find(s,6,h[2],a);
            if(depth>=4)find(s,7,h[3],((h[2]^b)*P^a)*P);
        }
    }
    String complete(long[] h,int depth,String last,String prior,String ascii){
        State s=new State();
        collect(s,h,depth,last,prior,0);
        String picked=null;
        int score=0;
        for(int i=0;i<s.n;i++){
            int p=s.rows[i],q=u(p+12)+Math.min(3,u(p+14))*16;
            if(q<=score || u(p+13)<3)continue;
            String value=word(p);
            if(value==null)continue;
            String spelling=PassportLayout.stripToAsciiLetters(value);
            if(spelling.startsWith(ascii)&&spelling.length()>ascii.length()){
                score=q;picked=value;
            }
        }
        return picked;
    }
    void recover(State s,WindowModel model,WindowModel.State w,List<String> base){
        if(!s.uncertain || base.size()<3)return;
        int best=0;
        String answer=null;
        for(int i=0;i<s.n;i++){
            int p=s.rows[i],kind=s.kinds[i],quality=u(p+12),wins=u(p+14);
            if(s.expand ? quality<60 || u(p+13)<4 : wins==0 || quality<40 || u(p+13)<3)continue;
            int votes=0;
            for(int j=0;j<s.n;j++)if(i!=j && bytes.getInt(p+8)==bytes.getInt(s.rows[j]+8)
                    && s.kinds[j]!=kind && u(s.rows[j]+12)>=30)votes++;
            boolean precise=kind==1 || kind==5 || kind==7;
            if(!precise && votes==0)continue;
            if(votes==0 && (s.expand ? wins==0 && (quality<110 || u(p+13)<8) : wins<2))continue;
            String candidate=word(p);
            if(candidate==null || (candidate.equals(base.get(0)) || candidate.equals(base.get(1)) || candidate.equals(base.get(2))))continue;
            int pos=model.position(w,candidate);
            int confidence=quality+Math.min(wins,4)*20+Math.min(2,votes)*24
                    +(precise?22:0)+(pos<32?10:0);
            if(confidence<(s.expand?136:178) || confidence<=best)continue;
            best=confidence;answer=candidate;
        }
        if(answer!=null){
            base.remove(answer);base.add(2,answer);
            if(base.size()>12)base.remove(12);
        }
    }
}
