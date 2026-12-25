package local.p26.benchmark;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import com.zinwa.p26touch.GlideDecoder;
import com.zinwa.p26touch.Prefs;
import com.zinwa.p26touch.PassportLayout;
import java.util.Arrays;
import java.util.Locale;

public final class Measure extends Instrumentation {
    private int mask;
    private boolean quick,predictions;

    public void onCreate(Bundle args) {
        super.onCreate(args);
        mask = Integer.parseInt(args.getString("mask","1"));
        predictions = "1".equals(args.getString("predictions"));
        quick = "1".equals(args.getString("quick"));
        start();
    }

    // Independent of the latency trace. Follow physical key centers, with a
    // second pass offset by a small, reproducible amount at each key.
    private String wordTrials(GlideDecoder decoder,boolean sweep) throws java.io.IOException {
        PassportLayout.KeySpec[] centers=new PassportLayout.KeySpec[26];
        for(PassportLayout.KeySpec k:PassportLayout.buildKeys(PassportLayout.LAYOUT_QWERTZ))
            if(k.letter>='a' && k.letter<='z') centers[k.letter-'a']=k;
        java.util.List<String> entries=new java.util.ArrayList<>();
        if(sweep) {
            int lang=Integer.numberOfTrailingZeros(mask);
            String name="sample_dict_"+Prefs.LANG_CODES[lang]+".tsv";
            try(java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(
                    getTargetContext().getAssets().open(name),java.nio.charset.StandardCharsets.UTF_8))) {
                for(int i=0;i<20000;i++) {
                    String line=reader.readLine();
                    if(line==null) break;
                    String[] row=line.split("\t");
                    String keys=lang>=6 ? row[2] : PassportLayout.stripToAsciiLetters(row[0]);
                    if(keys.matches("[a-z]{3,12}")) entries.add(row[0]+"\t"+keys);
                }
            }
            java.util.Collections.shuffle(entries,new java.util.Random(371+mask));
            entries=entries.subList(0,600);
        } else {
            String[] groups={"bonjour merci maison demain clavier ami",
                    "hello thanks house tomorrow keyboard friend",
                    "merhaba güzel bugün yarın okul evde",
                    "hallo danke heute morgen haus freund",
                    "hola gracias casa mañana amigo libro",
                    "ciao grazie casa domani amico libro",
                    "你好:nihao 谢谢:xiexie 我们:women 是:shi 不:bu 你:ni",
                    "안녕하세요:dkssudgktpdy 안녕:dkssud 감사합니다:rkatkgkqslek 고마워:rhakdnj 죄송합니다:whlthdgkqslek 미안해요:aldksgody",
                    "ありがとう:arigatou こんにちは:konnichiwa 私:watashi です:desu 日本:nihon 今日:kyou"};
            for(int lang=0;lang<groups.length;lang++) {
                if((mask & (1<<lang))==0 || lang>=6 && mask==511) continue;
                for(String pair:groups[lang].split(" ")) {
                    String[] item=pair.split(":");
                    entries.add(item[0]+"\t"+(lang>=6 ? item[1] : PassportLayout.stripToAsciiLetters(pair)));
                }
            }
        }
        int n=0, top1=0, top3=0;
        long[] times=new long[entries.size()*2];
        java.util.Random random=new java.util.Random(370);
        for(String entry:entries) {
            String[] parts=entry.split("\t");
            String target=parts[0],letters=parts[1];
            for(int pass=0;pass<2;pass++) {
                int count=letters.length()*5;
                float[] x=new float[count], y=new float[count];
                for(int i=0;i<letters.length();i++) {
                    PassportLayout.KeySpec key=centers[letters.charAt(i)-'a'];
                    float tx=key.cx+pass*(random.nextFloat()-.5f)*.04f;
                    float ty=key.cy+pass*(random.nextFloat()-.5f)*.04f;
                    float ox=i==0 ? tx : x[5*i-1], oy=i==0 ? ty : y[5*i-1];
                    for(int j=0;j<5;j++) {
                        float t=Math.min(1,(j+1)/3f);
                        x[5*i+j]=ox+(tx-ox)*t;
                        y[5*i+j]=oy+(ty-oy)*t;
                    }
                }
                long start=System.nanoTime();
                java.util.List<String> guesses=decoder.decodeGlide(x,y,count,"","");
                times[n++]=System.nanoTime()-start;
                for(int i=0; i<guesses.size(); i++) {
                    if(target.equalsIgnoreCase(guesses.get(i))) {
                        if(i==0) top1++;
                        top3++;
                        break;
                    }
                }
            }
        }
        Arrays.sort(times);
        return (sweep ? " SAMPLE" : " WORDS")+" n="+n+" top1="+top1+" top3="+top3
                +String.format(Locale.ROOT," path50=%.3f path95=%.3f",times[n/2-1]/1e6,times[n*95/100-1]/1e6);
    }

    private String compare(GlideDecoder d,float[] traceX,float[] traceY) throws Exception {
        java.lang.reflect.Field flag;
        try { flag=GlideDecoder.class.getDeclaredField("useNative"); }
        catch(NoSuchFieldException previous) { return ""; }
        flag.setAccessible(true);
        if(!flag.getBoolean(null)) throw new AssertionError("Native library unavailable");
        long[] times=new long[200];
        flag.setBoolean(null,false);
        for(int i=-60;i<times.length;i++) {
            long t=System.nanoTime();
            d.decodeGlide(traceX,traceY,traceX.length,"","je");
            if(i>=0) times[i]=System.nanoTime()-t;
        }
        Arrays.sort(times);
        java.util.Random random=new java.util.Random(371+mask);
        int matched=0;
        for(int j=0;j<2500;j++) {
            int n=2+random.nextInt(20);
            float[] x=new float[n],y=new float[n];
            for(int i=0;i<n;i++) { x[i]=random.nextFloat(); y[i]=.29f*random.nextFloat(); }
            String left=j%2==0 ? "je" : "is";
            flag.setBoolean(null,false);
            java.util.List<String> a=d.decodeGlide(x,y,n,"",left);
            flag.setBoolean(null,true);
            java.util.List<String> b=d.decodeGlide(x,y,n,"",left);
            if(!a.equals(b)) throw new AssertionError(j+" Java="+a+" ARM="+b);
            if(!a.isEmpty()) matched++;
        }
        if(matched<500) throw new AssertionError("Not enough matches");
        return String.format(Locale.ROOT," Java_p50=%.3f exact=2500 nonempty=%d",times[99]/1e6,matched);
    }

    public void onStart() {
        Bundle result = new Bundle();
        int rc = Activity.RESULT_CANCELED;
        try {
            Context c = getTargetContext();
            // The test package owns these preferences. Never access the keyboard's data.
            Prefs.setLayout(c, PassportLayout.LAYOUT_QWERTZ);
            Prefs.setEnabledLangsMask(c, mask);
            long start = SystemClock.elapsedRealtime();
            GlideDecoder d = GlideDecoder.get(c);
            long early=0;
            try {
                while (!d.areSuggestionsReady() && SystemClock.elapsedRealtime()-start<60000) SystemClock.sleep(1);
                if (d.predictNextWords("", "je",false).isEmpty()) throw new AssertionError("Missing early prediction");
                early=SystemClock.elapsedRealtime()-start;
            } catch (NoSuchMethodError previous) {
                // Older release DEX files only expose full dictionary readiness.
            }
            while (!d.isReady() && SystemClock.elapsedRealtime()-start < 60000) SystemClock.sleep(10);
            if (!d.isReady() || d.getCoreIndexedWordCount() < (mask>=64 && mask<511 ? 18000 : 30000))
                throw new AssertionError("Dictionary not ready");
            long load = SystemClock.elapsedRealtime()-start;
            if(predictions) {
                result.putString("stream",com.zinwa.p26touch.PredictionTrials.run(c,d,mask));
                finish(Activity.RESULT_OK,result);
                return;
            }
            if(quick) {
                result.putString("stream","START mask="+mask+" early_ms="+early+" load_ms="+load+"\n");
                finish(Activity.RESULT_OK,result);
                return;
            }
            float[] x = {.15f,.1f,.05f,.24f,.45f,.68f,.85f,.72f,.55f,.45f};
            float[] y = {.14f,.14f,.14f,.14f,.14f,.14f,.14f,.095f,.05f,.05f};
            long[] times = new long[200];
            int hits = 0;
            for (int i=-60; i<times.length; i++) {
                long t = System.nanoTime();
                int n = d.decodeGlide(x,y,x.length,"","je").size();
                if (i>=0) {
                    times[i] = System.nanoTime()-t;
                    hits += n;
                }
            }
            Arrays.sort(times);
            if (hits==0) throw new AssertionError("Empty result");
            result.putString("stream", String.format(Locale.ROOT,
                    "SWIPE mask=%d core=%d early_ms=%d load_ms=%d candidates=%d p50_ms=%.3f p95_ms=%.3f p99_ms=%.3f%s\n",
                    mask,d.getCoreIndexedWordCount(),early,load,hits,times[99]/1e6,times[189]/1e6,times[197]/1e6,wordTrials(d,false)+(Integer.bitCount(mask)==1 ? wordTrials(d,true) : "")+" heapMiB="+
                    ((Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())>>20)+compare(d,x,y)));
            rc = Activity.RESULT_OK;
        } catch (Throwable e) {
            result.putString("stream",android.util.Log.getStackTraceString(e));
        }
        finish(rc,result);
    }
}
