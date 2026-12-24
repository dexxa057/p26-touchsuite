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

    public void onCreate(Bundle args) {
        super.onCreate(args);
        mask = Integer.parseInt(args.getString("mask","1"));
        start();
    }

    // Independent of the latency trace. Follow physical key centers, with a
    // second pass offset by a small, reproducible amount at each key.
    private String wordTrials(GlideDecoder decoder) {
        String[] groups={"bonjour merci maison demain clavier ami",
                "hello thanks house tomorrow keyboard friend",
                "merhaba güzel bugün yarın okul evde",
                "hallo danke heute morgen haus freund",
                "hola gracias casa mañana amigo libro",
                "ciao grazie casa domani amico libro"};
        PassportLayout.KeySpec[] centers=new PassportLayout.KeySpec[26];
        for(PassportLayout.KeySpec k:PassportLayout.buildKeys(PassportLayout.LAYOUT_QWERTZ))
            if(k.letter>='a' && k.letter<='z') centers[k.letter-'a']=k;
        int n=0, top1=0, top3=0;
        java.util.Random random=new java.util.Random(370);
        for(int lang=0;lang<groups.length;lang++) {
            if((mask & (1<<lang))==0) continue;
            for(String target:groups[lang].split(" ")) {
                String letters=PassportLayout.stripToAsciiLetters(target);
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
                    java.util.List<String> guesses=decoder.decodeGlide(x,y,count,"","");
                    n++;
                    for(int i=0; i<guesses.size(); i++) {
                        if(target.equalsIgnoreCase(guesses.get(i))) {
                            if(i==0) top1++;
                            top3++;
                            break;
                        }
                    }
                }
            }
        }
        return " WORDS n="+n+" top1="+top1+" top3="+top3;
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
            while (!d.isReady() && SystemClock.elapsedRealtime()-start < 60000) SystemClock.sleep(10);
            if (!d.isReady() || d.getCoreIndexedWordCount() < 30000)
                throw new AssertionError("Dictionary not ready");
            long load = SystemClock.elapsedRealtime()-start;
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
                    "SWIPE mask=%d core=%d load_ms=%d candidates=%d p50_ms=%.3f p95_ms=%.3f p99_ms=%.3f%s\n",
                    mask,d.getCoreIndexedWordCount(),load,hits,times[99]/1e6,times[189]/1e6,times[197]/1e6,wordTrials(d)));
            rc = Activity.RESULT_OK;
        } catch (Throwable e) {
            result.putString("stream",android.util.Log.getStackTraceString(e));
        }
        finish(rc,result);
    }
}
