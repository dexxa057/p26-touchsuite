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
    private static List<String> predict(GlideDecoder decoder, String[] t, boolean chars) {
        return chars ? decoder.predictNextWords(t[1],t[0]+t[1],false)
                : decoder.predictNextWords(t[0],t[1],false,t.length>3?t[3]:"",false);
    }

    public static String run(Context c, GlideDecoder decoder, int mask) throws Exception {
        if (Integer.bitCount(mask)!=1) throw new IllegalArgumentException("Expected one language");
        String code=Prefs.LANG_CODES[Integer.numberOfTrailingZeros(mask)];
        boolean chars=mask==64 || mask==256;
        ArrayList<String[]> rows=new ArrayList<>();
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(
                c.getAssets().open("eval_"+code+".tsv"),StandardCharsets.UTF_8))) {
            for(String line;(line=reader.readLine())!=null;)rows.add(line.split("\\t",-1));
        }
        int count=rows.size();
        if(count!=(mask==128?664:1000))throw new AssertionError("Bad evaluation set");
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
