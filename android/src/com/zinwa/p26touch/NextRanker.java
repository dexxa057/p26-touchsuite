package com.zinwa.p26touch;

import android.content.Context;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** One bounded candidate pool, scored after all active sources have voted. */
final class NextRanker {
    /** The displaced word stays accessible by holding the phrase. */
    static final class Picks extends AbstractList<String> {
        final List<String> visible;
        final int slot;
        final String alternate;
        Picks(List<String> visible,int slot,String alternate) {
            this.visible=visible;
            this.slot=slot;
            this.alternate=alternate;
        }
        public String get(int i) { return visible.get(i); }
        public int size() { return visible.size(); }
    }

    // One directory and UTF-8 pool per language. Each row keeps the original
    // conversational scores first, followed by supplemental transitions.
    static final class Index {
        final ByteBuffer data;
        final int n, pairs, rows, edges, strings, pool, width;
        final boolean packed;
        final java.util.concurrent.atomic.AtomicReferenceArray<String> words;
        final Trees trees;
        Dialogue dialogue;
        WindowModel window;

        Index(ByteBuffer b, Trees trees) {
            data=b;
            this.trees=trees;
            n=b.getInt(4);
            pairs=b.getInt(8);
            int total=b.getInt(12), size=b.getInt(16);
            packed=b.getInt(0)==0x43583734;
            if((!packed && b.getInt(0)!=0x43583732) || n<1 || n>500000 || pairs<1 || pairs>total
                    || total<n || total>1000000 || size<1 || size>65535) throw new IllegalArgumentException();
            rows=20+4097*(packed?8:4);
            width=packed?(pairs==total?7:8):10;
            edges=rows+width*n+(packed?0:10);
            strings=edges+3*total;
            pool=strings+3*(size+1);
            if(b.getInt(20+4096*4)!=n || (packed?b.getInt(rows-4):offset(n))!=total ||
                    pool+u24(pool-3)!=b.limit())
                throw new IllegalArgumentException();
            words=new java.util.concurrent.atomic.AtomicReferenceArray<>(size);
        }
        static Index load(Context c,String lang) { return load(c,lang,null); }
        static Index load(Context c,String lang,WindowModel.Tables prepared) {
            try { Index index=new Index(ModelData.open(c,"context_"+lang+".idx"),Trees.load(c,lang));
                index.dialogue=Dialogue.load(c,lang);
                index.window=WindowModel.load(c,lang,index,prepared);
                return index; }
            catch(Exception e) { return null; }
        }
        int u24(int p) { return data.getInt(p)>>>8; }
        // A CX74 handle stores the edge offset and the two 4-bit lengths.
        // Derive it once per lookup, then reuse it across the twelve words.
        int offset(int m) { return packed?m>>>8:u24(rows+10*m+7); }
        int baseCount(int m) { return packed?m&15:data.get(rows+10*m+6)&15; }
        private int handle(int slot,int m) {
            int first=data.getInt(slot+4097*4), end=rows+width*m;
            for(int p=rows+width*data.getInt(slot);p<end;p+=width)
                first+=(data.get(p+6)&15)+(width==8?data.get(p+7)&15:0);
            int extra=width==8?data.get(end+7)&15:0;
            return (first<<8)|(extra<<4)|(data.get(end+6)&15);
        }
        int find(String key) {
            long hash=ContextualLanguageModel.hash64(key);
            int slot=20+4*(int)(hash>>>52);
            int lo=data.getInt(slot),hi=data.getInt(slot+4)-1;
            long target=hash&0xfffffffffffffL;
            while(lo<=hi) {
                int m=(lo+hi)>>>1;
                long h=data.getLong(rows+width*m)>>>12;
                if(h<target)lo=m+1;
                else if(h>target)hi=m-1;
                else return packed?handle(slot,m):m;
            }
            return -1;
        }
        String word(int pos) {
            int id=data.getShort(pos)&65535;
            String value=words.get(id);
            if(value==null) {
                int a=u24(strings+3*id),b=u24(strings+3*id+3);
                byte[] utf=new byte[b-a];
                data.duplicate().position(pool+a).get(utf);
                value=new String(utf,StandardCharsets.UTF_8);
                words.set(id,value);
            }
            return value;
        }
        void append(String key,Set<String> out,int max) {
            int m=find(key);
            if(m<0)return;
            int first=offset(m),end=first+Math.min(max,baseCount(m));
            for(int i=first;i<end;i++) out.add(word(edges+3*i));
        }
        int prob(String key,String candidate) {
            int m=find(key);
            if(m<0)return 0;
            return probAt(m,candidate);
        }
        // Decode the row once for all twelve candidates. As in probAt,
        // the first occurrence of a spelling wins, even with zero mass.
        void fillProbabilities(int m,List<String> candidates,float[][] features,int column) {
            int first=offset(m),end=first+baseCount(m);
            for(int i=end-1;i>=first;i--) {
                int pos=edges+3*i;
                String value=word(pos);
                for(int j=0;j<candidates.size();j++) {
                    if(value.equals(candidates.get(j)))features[j][column]=data.get(pos+2)&255;
                }
            }
        }
        int probAt(int m,String candidate) {
            int first=offset(m),end=first+baseCount(m);
            for(int i=first;i<end;i++) {
                int pos=edges+3*i;
                if(candidate.equals(word(pos))) return data.get(pos+2)&255;
            }
            return 0;
        }
        void add(NextRanker r,String key,int depth,double weight) {
            int m=find(key);
            if(m<0)return;
            int first=offset(m)+baseCount(m),end=packed?first+((m>>>4)&15):offset(m+1);
            for(int i=first;i<end;i++) {
                int pos=edges+3*i;
                double[] f=r.slot(word(pos));
                if(f==null)continue;
                int j=key.startsWith("~") ? 18 : key.startsWith("@") ? 11 : depth==1 ? 3 : 5;
                f[j]=Math.max(f[j],weight*(data.get(pos+2)&255)/255.);
                f[j+1]=Math.max(f[j+1],weight/(1+i-first));
                if(depth>2) f[7]=Math.max(f[7],weight*Math.min(1,depth/5.));
                if(j==11) f[13]=Math.max(f[13],depth/3.);
            }
        }
        String lexical(String left) {
            int m=find("#"+left);
            if(m<0)return null;
            int pos=edges+3*offset(m);
            String top=word(pos);
            return top.length()>1 && (data.get(pos+2)&255)>=195 ? top : null;
        }
    }

    /** Depth-three boosted trees. The first seven slots hold split tests, the final eight leaves. */
    static final class Trees {
        final ByteBuffer b;
        final int n;
        final float margin;
        Trees(ByteBuffer b) {
            this.b=b;
            n=b.getInt(4);
            margin=b.getFloat(8);
            if(b.getInt(0)!=0x47423732 || n<1 || n>128 || b.limit()!=12+n*67)
                throw new IllegalArgumentException();
        }
        static Trees load(Context c,String lang) {
            try { return new Trees(ModelData.open(c,"rank_"+lang+".idx")); }
            catch(Exception ex) { return null; }
        }
        double score(double[] features) {
            double sum=0;
            for(int t=0;t<n;t++) {
                int root=12+t*67,node=0;
                for(int d=0;d<3;d++) {
                    int split=root+node*5;
                    node=2*node+(features[b.get(split)]<=b.getFloat(split+1) ? 1 : 2);
                }
                sum+=b.getFloat(root+35+4*(node-7));
            }
            return sum;
        }
    }

    private final Map<String,double[]> votes=new LinkedHashMap<>();
    double[] slot(String word) {
        double[] f=votes.get(word);
        if(f==null && votes.size()<32) {
            f=new double[Dialogue.FEATURES];
            votes.put(word,f);
        }
        return f;
    }
    private Trees trees;
    private Dialogue.Network network;
    private double context;
    void vote(ContextualLanguageModel model,int lang,String a,String b,String history,List<String> base,double weight) {
        for(int i=0;i<base.size();i++) {
            double[] f=slot(base.get(i));
            if(f!=null) f[0]=Math.max(f[0],weight/(1+i));
        }
        Set<String> followers=new LinkedHashSet<>();
        if(!a.isEmpty()) model.appendContinuations(lang,a+" "+b,followers,6);
        for(String w:followers) {
            double[] f=slot(w);
            if(f!=null) f[2]=Math.max(f[2],weight*model.getTransitionProb(lang,a,b,w)/255.);
        }
        followers.clear();
        model.appendContinuations(lang,b,followers,6);
        for(String w:followers) {
            double[] f=slot(w);
            if(f!=null) f[1]=Math.max(f[1],weight*model.getTransitionProb(lang,"",b,w)/255.);
        }
        Index index=model.supplement;
        if(index==null) return;
        if(weight==1) {
            trees=index.trees;
            network=index.dialogue==null?null:index.dialogue.network;
            context=a.isEmpty()?0:model.getTransitionProb(lang,"",a,b)/255.;
        }
        String suffix=history.toLowerCase(Locale.ROOT);
        int depth=1;
        for(int i=0;i<suffix.length();i++) if(suffix.charAt(i)==' ') depth++;
        while(depth>2) {
            if(depth==3) index.add(this,"@"+suffix,depth,weight);
            index.add(this,suffix,depth--,weight);
            suffix=suffix.substring(suffix.indexOf(' ')+1);
        }
        if(!a.isEmpty()) index.add(this,a+" "+b,2,weight);
        index.add(this,b,1,weight);
        if(!a.isEmpty()) index.add(this,"@"+a+" "+b,2,weight);
        index.add(this,"@"+b,1,weight);
        if(lang==2 || lang==7) {
            for(int len=lang==2?3:2;len>=(lang==2?2:1);len--) {
                if(b.length()>len) index.add(this,"~"+b.substring(b.length()-len),1,weight);
            }
        }
        if(index.dialogue!=null)index.dialogue.vote(this,lang,a,b,history.toLowerCase(Locale.ROOT),weight);
    }

    // Generated by scripts/fit_ranker.py. Rank, bi/tri-gram, secondary
    // probabilities and ranks, depth, lexical frequency, grammar, length.
    private static final double[] W={1.04577,0.64902,1.64175,-0.40906,0.83819,1.54851,0.41074,0.71352,-0.35665,-0.01880,-0.27645};
    List<String> rank(int lang,String a,String b,ContextualLanguageModel grammar,
                      GlideDecoder.WordMap lex) {
        Map<String,Double> scores=new HashMap<>();
        for(Map.Entry<String,double[]> entry:votes.entrySet()) {
            String w=entry.getKey();
            double[] f=entry.getValue();
            GlideDecoder.WordEntry e=lex.get(w);
            f[8]=e==null ? 0 : e.freqIn(lang)/255.;
            f[9]=grammar.getTransitionProb(lang,a,b,w)/255.;
            f[10]=Math.min(w.length(),10)/10.;
            double score=0;
            for(int i=0;i<W.length;i++) score+=W[i]*f[i];
            f[14]=context;
            f[15]=score;
            f[16]=Math.min(b.length(),10)/10.;
            f[17]=votes.size()/32.;
            f[20]=a.isEmpty()?0:Math.min(a.length(),10)/10.;
            scores.put(w,score);
        }
        List<String> list=new ArrayList<>(votes.keySet());
        list.sort((x,y)->Double.compare(scores.get(y),scores.get(x)));
        return list;
    }

    // Reorder only when evidence beats the established order by a learned margin.
    void refine(List<String> preferred) {
        if(trees==null || votes.size()<2)return;
        Map<String,Double> scores=new HashMap<>();
        for(Map.Entry<String,double[]> item:votes.entrySet()) {
            int i=preferred.indexOf(item.getKey());
            double protect=i<0 || i>=3 ? 0 : trees.margin*(1+(2-i)*.18);
            double[] f=item.getValue();
            double tree=trees.score(f);
            f[28]=tree*.25;
            f[29]=i<0 || i>=3 ? 0 : 1./(i+1);
            f[30]=i<0 ? 0 : 1;
            double value=tree+protect;
            if(network!=null) {
                double margin=i<0 || i>=3 ? 0 : network.margin*(1+(2-i)*.18);
                value=(1-network.mix)*tree+network.mix*network.score(f)+margin;
            }
            scores.put(item.getKey(),value);
        }
        for(String word:votes.keySet()) if(!preferred.contains(word))preferred.add(word);
        preferred.sort((a,b)->Double.compare(scores.get(b),scores.get(a)));
    }
}
