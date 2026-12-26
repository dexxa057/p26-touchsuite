package com.zinwa.p26touch;

import android.content.Context;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class Release375 {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static void reject(ByteBuffer buf) {
        try {
            new FinalRanker(buf);
            throw new AssertionError("Invalid tree accepted");
        } catch (IllegalArgumentException expected) { }
    }

    private static void trees() {
        ByteBuffer b = ByteBuffer.allocate(35).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x34375253).putInt(112).putInt(1).putInt(3).put((byte)3);
        b.put((byte)111).put((byte)2).putFloat(0.5f);
        b.put((byte)-1).put((byte)0).putFloat(-0.001f);
        b.put((byte)-1).put((byte)0).putFloat(0.001f);
        b.flip();
        FinalRanker ranker = new FinalRanker(b);
        List<String> words = new ArrayList<>();
        for (int i = 0; i < 12; i++) words.add(Integer.toString(i));
        float[][] rows = new float[12][112];
        rows[9][111] = rows[11][111] = 1;
        ranker.order(words, rows, new float[12]);
        check(words.equals(Arrays.asList("0","9","11","1","2","3","4","5","6","7","8","10")),
                "centre, zero margin or stable tie");
        reject(b.duplicate().limit(34));
        reject(b.putInt(4,64));
        b.putInt(4,112);
        reject(b.put(17,(byte)112));
        b.put(17,(byte)111);
        reject(b.put(18,(byte)1));
        b.put(18,(byte)2);
        reject(b.putFloat(19,Float.NaN));
    }

    public static void main(String[] args) throws Exception {
        trees();
        Context c = new Context();
        FinalRanker shared = FinalRanker.load(c,"tr"), it = FinalRanker.load(c,"it");
        check(shared != null && it != null && it != shared,"model identity");
        Field f = WindowModel.class.getDeclaredField("second");
        f.setAccessible(true);
        String[] histories = {"je suis", "how are", "çok güzel", "ich habe", "voy a",
                              "ci vediamo", "我们明天", "우리 학교", "また明日"};
        int comparisons = 0;
        for (int i = 0; i < histories.length; i++) {
            String lang = Prefs.LANG_CODES[i];
            FinalRanker expected = i==5 ? it : (i>=2 && i<=4 ? shared : null);
            WindowModel m = WindowModel.load(c,lang);
            check(m != null && f.get(m) == expected,"route "+lang);
            for (String text : new String[]{histories[i], "a", "foo bar baz", "a b c d e f g h"}) {
                f.set(m,null);
                List<String> old = m.predict(i,"","",text,12);
                List<String> partial = m.predict(i,"","",text,12,true);
                f.set(m,expected);
                List<String> current = m.predict(i,"","",text,12);
                check(!current.isEmpty() && old.get(0).equals(current.get(0)),"first "+lang);
                check(expected != null || old.equals(current),"legacy "+lang);
                check(m.predict(i,"","",text,12,true).equals(partial),"prefix "+lang);
                check(current.equals(m.predict(i,"","",text,12)),"state "+lang);
                check(current.subList(0,Math.min(current.size(),3)).equals(m.predict(i,"","",text,3)),
                      "trim "+lang);
                Collections.sort(old);
                Collections.sort(current);
                check(current.equals(old),"lost candidate "+lang);
                comparisons++;
            }
        }
        System.out.println("HYBRID_375_OK routes=9 histories="+comparisons);
    }
}
