package com.zinwa.p26touch;

import android.content.Context;
import java.util.*;

public class SwipeCheck {
    public static void main(String[] args) throws Exception {
        Prefs.learn = false;
        Prefs.layout = Integer.parseInt(args[0]);
        GlideDecoder decoder = GlideDecoder.get(new Context());
        for (int i=0; i<2000 && !decoder.isReady(); i++) Thread.sleep(10);
        if (!decoder.isReady()) throw new AssertionError("Timeout");
        Random rng = new Random(362);
        PassportLayout.KeySpec[] keys = PassportLayout.buildKeys(Prefs.layout);
        int matched = 0;
        for (int i=0; i<2500; i++) {
            int n = 2+rng.nextInt(13);
            float[] x = new float[n], y = new float[n];
            for (int j=0; j<n; j++) {
                PassportLayout.KeySpec k = keys[rng.nextInt(keys.length)];
                x[j] = k.cx + (rng.nextFloat()-.5f)*.08f;
                y[j] = k.cy + (rng.nextFloat()-.5f)*.08f;
                if (i%4==0) { x[j]=rng.nextFloat(); y[j]=rng.nextFloat(); }
            }
            String prev = i%2==0 ? "suis" : "is";
            List<String> fast = decoder.decodeGlide(x,y,n,"",prev);
            List<String> slow = decoder.decodeGlideLinear(x,y,n,"",prev);
            if (!fast.equals(slow)) throw new AssertionError(i+" "+fast+" vs "+slow);
            if (!fast.isEmpty()) matched++;
        }
        if(Boolean.getBoolean("requireNative")) {
            int calls=GlideDecoder.class.getDeclaredField("nativeCount").getInt(null);
            if(calls<2000) throw new AssertionError("Native calls "+calls);
            System.out.println("JNI "+calls);
        }
        if (matched < 50) throw new AssertionError("Insufficient non-empty traces");
        System.out.println("layout="+Prefs.layout+" exact=2500/2500 nonempty="+matched);
    }
}
