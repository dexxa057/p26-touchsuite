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
                    "SWIPE mask=%d core=%d load_ms=%d candidates=%d p50_ms=%.3f p95_ms=%.3f p99_ms=%.3f\n",
                    mask,d.getCoreIndexedWordCount(),load,hits,times[99]/1e6,times[189]/1e6,times[197]/1e6));
            rc = Activity.RESULT_OK;
        } catch (Throwable e) {
            result.putString("stream",android.util.Log.getStackTraceString(e));
        }
        finish(rc,result);
    }
}
