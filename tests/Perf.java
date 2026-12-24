package com.zinwa.p26touch;

import android.content.Context;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.util.Arrays;
import java.util.Locale;

public class Perf {
    static long used() {
        Runtime r = Runtime.getRuntime();
        return r.totalMemory() - r.freeMemory();
    }

    static void measure(String label, Runnable task) {
        measure(label, () -> {}, task);
    }

    static void measure(String label, Runnable prepare, Runnable task) {
        for (int i = 0; i < 60; i++) {
            prepare.run();
            task.run();
        }
        long[] times = new long[200];
        for (int i = 0; i < times.length; i++) {
            prepare.run();
            long t = System.nanoTime();
            task.run();
            times[i] = System.nanoTime() - t;
        }
        Arrays.sort(times);
        System.out.printf(Locale.ROOT, "%s p50=%.3f p95=%.3f p99=%.3f ms%n",
                label, times[99]/1e6, times[189]/1e6, times[197]/1e6);
    }

    public static void main(String[] args) throws Exception {
        System.gc();
        long mem = used(), start = System.nanoTime();
        GlideDecoder d = GlideDecoder.get(new Context());
        for (int i=0; i<2000 && !d.isReady(); i++) Thread.sleep(5);
        if (!d.isReady()) throw new AssertionError("Decoder timeout");
        long dur = System.nanoTime() - start;
        System.gc();
        System.out.printf(Locale.ROOT, "mask=%s load=%.0f ms heap delta=%.1f MiB%n",
                System.getProperty("mask"), dur/1e6, (used()-mem)/1048576.0);
        measure("prefix s", () -> d.predictPrefix("s", "", "je", false));
        measure("prefix sa", () -> d.predictPrefix("sa", "", "je", false));
        float[] x = {.15f,.1f,.05f,.24f,.45f,.68f,.85f,.72f,.55f,.45f};
        float[] y = {.14f,.14f,.14f,.14f,.14f,.14f,.14f,.095f,.05f,.05f};
        measure("trace 10", () -> d.decodeGlide(x, y, x.length, "", "je"));

        Prefs.learn = false;
        Prefs.autoCorrect = true;
        EditorInfo info = new EditorInfo();
        info.initialSelStart = info.initialSelEnd = 0;
        info.inputType = InputType.TYPE_CLASS_TEXT;
        P26InputMethodService ime = new P26InputMethodService();
        // Keep setup and rendering outside the measured interval.
        ime.hudView = null;
        measure("space after du venir", () -> {
            ime.conn.reset("");
            ime.onStartInput(info, false);
            TestV3.typeAsciiPhrase(ime, "tu aurais du venir");
        }, () -> TestV3.typeAsciiPhrase(ime, " "));
        TestV3.assertEq(ime.conn.buf.toString().toLowerCase(Locale.ROOT), "tu aurais dû venir ", "benchmark output");
    }
}
