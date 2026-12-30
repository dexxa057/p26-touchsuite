package com.zinwa.p26touch;

import android.content.Context;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.BitSet;
import java.util.List;

/** Same evaluator for both source trees. Never emit text from an evaluation sentence. */
public final class Language380 {
    private static final class Results {
        final BitSet first = new BitSet(), trio = new BitSet();
        int n;

        void record(List<String> choices, String expected) {
            if (choices.size() != 3) throw new AssertionError("Unexpected HUD size");
            if (expected.equalsIgnoreCase(choices.get(1))) first.set(n);
            if (choices.stream().anyMatch(expected::equalsIgnoreCase)) trio.set(n);
            n++;
        }

        void report(String series, int letters) {
            if (n == 0) return;
            Base64.Encoder encoder = Base64.getEncoder();
            System.out.printf("LANG %s,%d,%d,%d,%d,%s,%s%n", series, letters, n, first.cardinality(),
                    trio.cardinality(), encoder.encodeToString(first.toByteArray()),
                    encoder.encodeToString(trio.toByteArray()));
        }
    }

    public static void main(String[] args) throws Exception {
        int mask = Integer.getInteger("mask");
        Prefs.learn = false;
        Prefs.scriptMode = mask == 64 ? 1 : mask == 128 ? 2 : mask == 256 ? 3 : 0;
        GlideDecoder decoder = GlideDecoder.get(new Context());
        for (int i = 0; i < 2000 && !decoder.isReady(); i++) Thread.sleep(10);
        if (!decoder.isReady()) throw new AssertionError("Decoder startup timeout");
        boolean chars = mask == 64 || mask == 256;
        for (String file : args) {
            Results[] rows = {new Results(), new Results(), new Results(), new Results()};
            for (String line : Files.readAllLines(Path.of(file))) {
                if (line.isEmpty()) continue;
                String[] r = line.split("\t", -1);
                List<String> next = chars
                        ? decoder.predictNextWords(r[1], r[0] + r[1], false, r[3].replace(" ", ""), false, false)
                        : decoder.predictNextWords(r[0], r[1], false, r[3], false, false);
                rows[0].record(next, r[2]);
                if (mask >= 64) continue;
                String typed = PassportLayout.stripToAsciiLetters(r[2]);
                if (typed.length() <= 2) continue;
                for (int j = 1; j <= 3 && j < typed.length(); j++) {
                    rows[j].record(decoder.predictPrefix(typed.substring(0, j), r[0], r[1], false, false, r[3]), r[2]);
                }
            }
            String name = Path.of(file).getFileName().toString();
            for (int j = 0; j < rows.length; j++) rows[j].report(name, j);
        }
    }
}
