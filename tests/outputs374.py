"""Exercise GO74/OB74 on synthetic queries independently of labelled corpora."""
from pathlib import Path
import runpy
import tempfile

ROOT = Path(__file__).resolve().parents[1]
suite = runpy.run_path(str(ROOT / 'scripts/verify_v3_audit.py'))
run = suite['run']

with tempfile.TemporaryDirectory() as td:
    work = Path(td)
    suite['prepare_java'](work)
    cp = 'out:' + suite['ANDROID_JAR']
    (work / 'OutputChecks.java').write_text(r"""package com.zinwa.p26touch;
import android.content.Context;
import java.nio.*;
import java.util.*;

public final class OutputChecks {
    static ByteBuffer copy(ByteBuffer b) {
        return ByteBuffer.allocate(b.limit()).order(ByteOrder.LITTLE_ENDIAN).put(b.duplicate()).flip();
    }

    static void reject(ByteBuffer b,boolean forms) {
        try {
            if(forms)new SequenceModel.Forms(b);
            else new SequenceModel.Bias(b);
            throw new AssertionError("invalid output header accepted");
        } catch(IllegalArgumentException expected) { }
    }

    // Decode every packed tag independently of the model's binary search.
    static int checkBias(ByteBuffer raw) {
        SequenceModel.Bias bias=new SequenceModel.Bias(raw);
        SequenceModel.State state=new SequenceModel.State();
        long[] keys=new long[5];
        int total=0;
        for(int lang=0;lang<9;lang++) {
            int dir=raw.getInt(8+4*lang),base=dir+4097*4;
            for(int page=0;page<4096;page++) {
                int i=raw.getInt(dir+4*page),end=raw.getInt(dir+4*page+4);
                while(i<end) {
                    int key=raw.getInt(base+5*i)&0xfffff;
                    Arrays.fill(keys,((long)page<<20)|key);
                    state.used=0;
                    bias.collect(state,lang,keys,5);
                    int start=i;
                    while(i<end && (raw.getInt(base+5*i)&0xfffff)==key)i++;
                    int count=i-start;
                    if(count>3 || state.used!=5*count)throw new AssertionError("lookup count");
                    for(int j=0;j<count;j++) {
                        int p=base+5*(start+j);
                        int tag=(raw.get(p+2)&255)>>>4 | (raw.get(p+3)&255)<<4 | (raw.get(p+4)&255)<<12;
                        for(int k=0;k<5;k++)if(state.votes[k*count+j]!=(((5-k)<<16)|tag))
                            throw new AssertionError("wrong class, level or support");
                    }
                    total+=count;
                }
            }
        }
        return total;
    }

    public static void main(String[] args) throws Exception {
        Context c=new Context();
        ByteBuffer data=ModelData.open(c,"sequence.idx");
        ByteBuffer raw=copy(ModelData.open(c,"outputs.idx"));
        ByteBuffer bias=copy(ModelData.open(c,"output_bias.idx"));
        for(int i=0;i<16;i+=4)reject(copy(raw).putInt(i,-1),true);
        for(int i=0;i<48;i+=4)reject(copy(bias).putInt(i,-1),false);
        reject(raw.duplicate().limit(raw.limit()-1),true);
        reject(bias.duplicate().limit(bias.limit()-1),false);
        reject(copy(bias).putInt(48,1),false);
        int tags=checkBias(bias);
        if(tags!=294000)throw new AssertionError("incorrect vote count");
        SequenceModel.Forms forms=new SequenceModel.Forms(raw);
        SequenceModel free=new SequenceModel(data,forms,null);
        SequenceModel plain=new SequenceModel(data);
        ByteBuffer damaged=copy(raw);
        int first=16+3*(9*1536+1);
        damaged.put(first,(byte)(damaged.get(first)^1));
        SequenceModel invalid=new SequenceModel(data,new SequenceModel.Forms(damaged),null);
        if(invalid.word(0,1)!=null || plain.canGenerate())throw new AssertionError("output fallback");
        SequenceModel.State s=new SequenceModel.State();
        s.head[0]=Float.POSITIVE_INFINITY;
        SequenceModel.select(s);
        for(int i=0;i<13;i++)if(s.winners[i]!=i+1)throw new AssertionError("tie or unknown");
        String[] inputs={"un jour","we can","bir gün","wir sind","por la","siamo in","我国","내가 좋아하는","東京"};
        int generated=0;
        for(int lang=0;lang<9;lang++) {
            free.encode(s,lang,inputs[lang],lang==6 || lang==8);
            free.project(s,lang);
            SequenceModel.select(s);
            String best=free.word(lang,s.winners[0]);
            // With OB74 absent, offer a weak last slot against the head's
            // best known class. No labelled answer or fitted string is used.
            List<String> choices=new ArrayList<>();
            for(int i=1;i<=11;i++)choices.add(free.word(lang,s.winners[i]));
            int worst=1;
            for(int i=2;i<s.head.length;i++)if(s.head[i]<s.head[worst])worst=i;
            choices.add(free.word(lang,worst));
            List<String> original=new ArrayList<>(choices);
            float[] ranks=new float[12];
            float[][] features=new float[12][15];
            long[] keys=new long[5];
            for(int i=0;i<12;i++)s.order[i]=i;
            free.propose(s,lang,choices,ranks,features,keys);
            if(!original.equals(choices))throw new AssertionError("strong tail replaced");
            ranks[11]=-4;
            plain.propose(s,lang,choices,ranks,features,keys);
            if(!original.equals(choices))throw new AssertionError("missing forms");
            features[11][1]=.3f;
            free.propose(s,lang,choices,ranks,features,keys);
            if(!original.equals(choices))throw new AssertionError("observed tail replaced");
            features[11][1]=0;
            free.propose(s,lang,choices,ranks,features,keys);
            if(lang<6) {
                if(!choices.get(11).equals(best) || original.contains(best) ||
                    !choices.subList(0,11).equals(original.subList(0,11)))throw new AssertionError("free proposal");
                generated++;
            } else if(!choices.equals(original))throw new AssertionError("unsupported block");
            WindowModel m=ContextualLanguageModel.load(c,"lm_"+Prefs.LANG_CODES[lang]+".bin").supplement.window;
            List<String> partial=m.predict(lang,"","",inputs[lang],12,true);
            List<String> full=m.predict(lang,"","",inputs[lang],12);
            for(int threads:new int[]{1,5}) {
                java.util.concurrent.ExecutorService queue=java.util.concurrent.Executors.newFixedThreadPool(threads);
                try {
                    String code=Prefs.LANG_CODES[lang];
                    WindowModel.Tables tables=new WindowModel.Tables(c,code,queue);
                    ContextualLanguageModel loaded=queue.submit(()->ContextualLanguageModel.load(
                           c,"lm_"+code+".bin",tables)).get(20,java.util.concurrent.TimeUnit.SECONDS);
                    WindowModel parallel=loaded.supplement.window;
                    if(parallel==null || parallel.skip==null || parallel.phrases==null ||
                       parallel.posterior==null || parallel.sequence!=SequenceModel.load(c) ||
                       !parallel.predict(lang,"","",inputs[lang],12,true).equals(partial) ||
                       !parallel.predict(lang,"","",inputs[lang],12).equals(full))
                        throw new AssertionError("parallel tables "+lang);
                } finally { queue.shutdownNow(); }
            }
            if(partial.size()!=12 || full.size()!=12 ||
               !m.predict(lang,"","",inputs[lang],3).equals(full.subList(0,3)) ||
               !partial.equals(m.predict(lang,"","",inputs[lang],12,true)))throw new AssertionError("partial state");
        }
        System.out.println("GO74_GUARDS_OK languages=9 tags="+tags+" free="+generated);
    }
}""")
    run([suite['JAVAC'], '--release', '11', '-cp', cp, '-d', 'out', 'OutputChecks.java'], work)
    print(run([suite['JAVA'], '-Xmx512m', '-cp', cp, 'com.zinwa.p26touch.OutputChecks'], work).strip())
