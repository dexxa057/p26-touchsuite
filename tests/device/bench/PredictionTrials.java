package com.zinwa.p26touch;

import android.content.Context;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Exercise the package-private history path on the original release DEX. No text in output. */
public final class PredictionTrials {
    // The test DEX runs beside each published DEX, including pre-batch versions.
    private static void verifyTrees(Context c,StringBuilder report) throws Exception {
        try {
            ShortlistRanker.class.getDeclaredMethod("batch",float[][].class,int.class,float[].class);
        } catch(NoSuchMethodException legacy) { return; }
        java.util.Random random=new java.util.Random(382);
        int checked=0;
        for(String file:new String[]{"shortlist.idx","rerank_shared.idx","rerank_it.idx"}) {
            int width=file.startsWith("short")?64:112;
            ShortlistRanker model=new ShortlistRanker(ModelData.open(c,file),width);
            float[][] rows=new float[12][width];
            float[] scores=new float[12];
            for(int t=0;t<32;t++){
                for(float[] row:rows)for(int j=0;j<width;j++)row[j]=random.nextFloat()*4-1;
                int first=t%2;
                scores[0]=-97;
                if(!model.batch(rows,first,scores) || first==1 && scores[0]!=-97)
                    throw new AssertionError("Native trees not active "+file);
                for(int i=first;i<12;i++){
                    if(Float.floatToIntBits(scores[i])!=Float.floatToIntBits(model.score(rows[i])))
                        throw new AssertionError("Native rank mismatch "+file);
                    checked++;
                }
            }
        }
        report.append("TREES_OK ").append(checked).append('\n');
    }

    /** Compare these 45 digests with the original tables on the build host. */
    public static String sections(Context c) throws Exception {
        System.loadLibrary("p26swipe");
        java.security.MessageDigest sha=java.security.MessageDigest.getInstance("SHA-256");
        StringBuilder report=new StringBuilder();
        for(String lang:Prefs.LANG_CODES)for(String prefix:new String[]{"context","predict","skip","phrases","wb"}) {
            String name=prefix+"_"+lang+".idx";
            java.nio.ByteBuffer table=ModelData.open(c,name);
            if(!table.isDirect() || !table.isReadOnly() || table.position()!=0)
                throw new AssertionError("Unexpected table storage "+name);
            sha.update(table);
            report.append("SECTION ").append(name).append(' ');
            for(byte b:sha.digest())report.append(String.format(Locale.ROOT,"%02x",b&255));
            report.append('\n');
        }
        recurrent(c,report);
        verifyTrees(c,report);
        return report.toString();
    }

    // Exercise both implementations on the actual DEX. A direct JNI call
    // must succeed, otherwise a silent fallback could hide a broken export.
    private static void recurrent(Context c,StringBuilder report) throws Exception {
        java.nio.ByteBuffer data=ModelData.open(c,"sequence.idx");
        SequenceModel model=SequenceModel.load(c);
        java.lang.reflect.Field flag=SequenceModel.class.getDeclaredField("accelerated");
        flag.setAccessible(true);
        java.lang.reflect.Method method=SequenceModel.class.getDeclaredMethod("evaluate",
                java.nio.ByteBuffer.class,int[].class,int.class,float[].class);
        method.setAccessible(true);
        boolean enabled=flag.getBoolean(null);
        float max=0,allMax=0;
        int compared=0,allCompared=0;
        java.util.Random random=new java.util.Random(374);
        try {
            flag.setBoolean(null,false);
            for(int lang=0;lang<9;lang++)for(int n=1;n<=8;n++)for(int trial=0;trial<8;trial++) {
                SequenceModel.State w=new SequenceModel.State();
                w.length=n;
                for(int i=0;i<4*n;i++)w.ids[i]=i%4==0 ? lang*1536+random.nextInt(1536) :
                        lang==2 || lang==7 ? 13824+random.nextInt(4096) : 17920;
                for(int i=32;i<44;i++)w.ids[i]=lang*1536+random.nextInt(1536);
                model.infer(w);
                float[] nativeScores=new float[12];
                if(!Boolean.TRUE.equals(method.invoke(null,data,w.ids,n,nativeScores)))
                    throw new AssertionError("GR74 ARM64 unavailable");
                for(int i=0;i<12;i++) {
                    max=Math.max(max,Math.abs(w.scores[i]-nativeScores[i]));
                    compared++;
                }
                model.project(w,lang);
                float[] output=new float[1536];
                if(!Boolean.TRUE.equals(method.invoke(null,data,w.ids,n,output)))
                    throw new AssertionError("GO74 ARM64 unavailable");
                for(int i=0;i<output.length;i++) {
                    allMax=Math.max(allMax,Math.abs(w.head[i]-output[i]));
                    allCompared++;
                }
                w.ids[32]=lang*1536+1;
                if(Boolean.TRUE.equals(method.invoke(null,data,w.ids,n,output)))
                    throw new AssertionError("Unaligned language accepted");
            }
        } finally {
            flag.setBoolean(null,enabled);
        }
        if(!(max<.0002f))throw new AssertionError("GR74 numeric mismatch "+max);
        report.append("GR74 scores=").append(compared).append(" max_error=").append(max).append('\n');
        if(!(allMax<.0002f) || !model.canGenerate())throw new AssertionError("GO74 "+allMax);
        for(int lang=0;lang<9;lang++)for(int i=1;i<1536;i++)
            if(model.word(lang,i)==null)throw new AssertionError("Output directory "+lang+" "+i);
        report.append("GO74 scores=").append(allCompared).append(" max_error=").append(allMax).append('\n');
    }

    private static List<String> predict(GlideDecoder decoder, String[] t, boolean chars) {
        return chars ? decoder.predictNextWords(t[1],t[0]+t[1],false,t[3].replace(" ",""),false,false)
                : decoder.predictNextWords(t[0],t[1],false,t.length>3?t[3]:"",false);
    }

    /** Same prefixes as tests/language380.py. Bitsets identify only corpus row numbers. */
    public static String prefixes(Context c, GlideDecoder decoder, int mask) throws Exception {
        if (mask<=0 || mask>=64 || Integer.bitCount(mask)!=1)throw new IllegalArgumentException("Latin only");
        String code=Prefs.LANG_CODES[Integer.numberOfTrailingZeros(mask)];
        StringBuilder report=new StringBuilder();
        for(String series:new String[]{"eval","new"}) {
            java.util.BitSet[] first={new java.util.BitSet(),new java.util.BitSet(),new java.util.BitSet()};
            java.util.BitSet[] trio={new java.util.BitSet(),new java.util.BitSet(),new java.util.BitSet()};
            int[] counts=new int[3];
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(
                    c.getAssets().open(series+"_"+code+".tsv"),StandardCharsets.UTF_8))) {
                for(String line;(line=reader.readLine())!=null;) {
                    String[] row=line.split("\t",-1);
                    String raw=PassportLayout.stripToAsciiLetters(row[2]);
                    if(raw.length()<=2)continue;
                    for(int i=0;i<3 && i+1<raw.length();i++) {
                        int n=counts[i]++;
                        List<String> words=decoder.predictPrefix(raw.substring(0,i+1),row[0],row[1],false,false,row[3]);
                        if(words.size()!=3)throw new AssertionError("Unexpected HUD size");
                        if(row[2].equalsIgnoreCase(words.get(1)))first[i].set(n);
                        if(words.stream().anyMatch(row[2]::equalsIgnoreCase))trio[i].set(n);
                    }
                }
            }
            for(int i=0;i<3;i++) {
                int n=counts[i];
                report.append("PREFIX ").append(code).append(' ').append(series).append(' ').append(i+1)
                    .append(" n=").append(n).append(" top1=").append(first[i].cardinality())
                    .append(" top3=").append(trio[i].cardinality())
                    .append(" first=").append(android.util.Base64.encodeToString(first[i].toByteArray(),2))
                    .append(" trio=").append(android.util.Base64.encodeToString(trio[i].toByteArray(),2)).append('\n');
            }
        }
        return report.toString();
    }

    public static String run(Context c, GlideDecoder decoder, int mask, boolean novel) throws Exception {
        if (Integer.bitCount(mask)!=1) throw new IllegalArgumentException("Expected one language");
        String code=Prefs.LANG_CODES[Integer.numberOfTrailingZeros(mask)];
        boolean chars=mask==64 || mask==256;
        ArrayList<String[]> rows=new ArrayList<>();
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(
                c.getAssets().open((novel?"new_":"eval_")+code+".tsv"),StandardCharsets.UTF_8))) {
            for(String line;(line=reader.readLine())!=null;)rows.add(line.split("\\t",-1));
        }
        int count=rows.size();
        if(novel ? count<100 : count!=(mask==128?664:1000))throw new AssertionError("Bad evaluation set");
        int first=0,any=0;
        long[] times=new long[count];
        for(int i=0;i<60;i++)predict(decoder,rows.get(i),chars);
        for(int i=0;i<count;i++) {
            String[] row=rows.get(i);
            long start=System.nanoTime();
            List<String> words=predict(decoder,row,chars);
            times[i]=System.nanoTime()-start;
            if(words.size()!=3)throw new AssertionError("Unexpected HUD size");
            if(row[2].equalsIgnoreCase(words.get(1)))first++;
            for(String s:words)if(row[2].equalsIgnoreCase(s)) {any++;break;}
        }
        Arrays.sort(times);
        return String.format(Locale.ROOT,
                "PREDICT %s n=%d top1=%d top3=%d p50_ms=%.3f p95_ms=%.3f p99_ms=%.3f%n",code,count,
                first,any,times[(count-1)/2]/1e6,times[(95*count-1)/100]/1e6,times[(99*count-1)/100]/1e6);
    }

    /** Reuse the host daemon's complete event stream on the release DEX. */
    public static String replay(Context c,GlideDecoder decoder,int mask) throws Exception {
        String code=Prefs.LANG_CODES[Integer.numberOfTrailingZeros(mask)];
        int[] gaps={500,300,200,100,50}, hits=new int[5], first=new int[5], rejects=new int[5];
        StringBuilder report=new StringBuilder();
        GestureTrace trace=new GestureTrace();
        int n=0;
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(new java.util.zip.GZIPInputStream(
                c.getAssets().open("strokes_"+code+".gz")),StandardCharsets.UTF_8))) {
            for(String line;(line=reader.readLine())!=null;) {
                String[] r=line.split(" ");
                int slot=n++%5,gap=Integer.parseInt(r[1]);
                if(gaps[slot]!=gap)throw new AssertionError("gap");
                if(!"G_END".equals(r[2]))continue;
                for(int j=3;j<r.length;j+=3) {
                    float x=PassportLayout.toIsoX(Integer.parseInt(r[j]),3232);
                    float y=PassportLayout.toIsoY(Integer.parseInt(r[j+1]),3232,906);
                    if(j==3)trace.start(x,y);
                    else if(j==r.length-3)trace.finish(x,y);
                    else trace.move(x,y,Integer.parseInt(r[j+2]));
                }
                List<String> words=decoder.decodeTrace(trace,"","",false,false);
                if(words.isEmpty() || (gap<360 && !decoder.confidentGlide())) {
                    rejects[slot]++;
                    continue;
                }
                if(words.get(0).equalsIgnoreCase(r[0]))first[slot]++;
                for(String w:words)if(w.equalsIgnoreCase(r[0])){hits[slot]++;break;}
            }
        }
        if(n!=6000)throw new AssertionError("count "+n);
        for(int i=0;i<5;i++)report.append("REPLAY ").append(code).append(" gap=").append(gaps[i])
                .append(" n=1200 top1=").append(first[i]).append(" top3=").append(hits[i])
                .append(" withheld=").append(rejects[i]).append('\n');
        return report.toString();
    }

    private static Object field(Object o,String name) throws Exception {
        java.lang.reflect.Field f=o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
    @SuppressWarnings("unchecked")
    public static String audit(Context ctx,GlideDecoder decoder) throws Exception {
        Object source=field(decoder,"snapshot");
        if(field(field(source,"byLower"),"compact")==null)throw new AssertionError("Java fallback");
        java.lang.reflect.Field f=GlideDecoder.class.getDeclaredField("useNative");
        f.setAccessible(true);
        java.lang.reflect.Method reload=GlideDecoder.class.getDeclaredMethod("reloadDictionariesInternal",Context.class);
        reload.setAccessible(true);
        f.setBoolean(null,false);
        try {reload.invoke(decoder,ctx);} finally { f.setBoolean(null,true); }
        Object ref=field(decoder,"snapshot");
        List<GlideDecoder.WordEntry> a=(List<GlideDecoder.WordEntry>)field(source,"allWords");
        List<GlideDecoder.WordEntry> b=(List<GlideDecoder.WordEntry>)field(ref,"allWords");
        if(a.size()!=b.size())throw new AssertionError("count "+a.size()+" / "+b.size());
        GlideDecoder.WordMap x=(GlideDecoder.WordMap)field(source,"byLower");
        GlideDecoder.WordMap y=(GlideDecoder.WordMap)field(ref,"byLower");
        int mismatches=0;
        String first="";
        for(int i=0;i<a.size();i++) {
            GlideDecoder.WordEntry u=a.get(i),v=b.get(i);
            boolean equal=u.display.equals(v.display)&&u.lower.equals(v.lower)&&u.ascii.equals(v.ascii)
                    &&u.collapsed.equals(v.collapsed)&&u.freq==v.freq&&u.langMask==v.langMask&&u.swipe==v.swipe
                    &&u.arcLen==v.arcLen&&u.casedMask==v.casedMask&&java.util.Objects.equals(u.casedDisplay,v.casedDisplay)
                    &&(x.get(u.lower)==u)==(y.get(v.lower)==v);
            for(int j=0;j<9;j++)equal&=u.freqIn(j)==v.freqIn(j);
            if(!equal && mismatches++<3)first+=" "+i+" "+u.lower+"/"+v.lower+" "+u.ascii+"/"+v.ascii+" "+u.arcLen+"/"+v.arcLen+" "+u.freq+"/"+v.freq+" "+u.langMask+"/"+v.langMask+" "+u.swipe+"/"+v.swipe;
        }
        Object fast=field(source,"glide"),plain=field(ref,"glide");
        int[] offsets=(int[])field(fast,"offsets"),core=(int[])field(plain,"indices");
        if(!Arrays.equals(offsets,(int[])field(plain,"offsets")) ||
                !Arrays.equals(core,Arrays.copyOf((int[])field(fast,"indices"),core.length)))
            throw new AssertionError("different trajectory buckets");
        if(mismatches!=0) throw new AssertionError("index differences "+mismatches+first);
        return "IDENTICAL n="+a.size()+"\n";
    }
}
