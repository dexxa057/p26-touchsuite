package com.zinwa.p26touch;

import android.content.Context;
import java.nio.file.*;
import java.util.*;

public class Predictions {
    public static void main(String[] args) throws Exception {
        Prefs.learn = false;
        GlideDecoder decoder = GlideDecoder.get(new Context());
        for (int i=0; i<2000 && !decoder.isReady(); i++) Thread.sleep(10);
        if (!decoder.isReady()) throw new AssertionError("Timeout");
        int count = 0, top1 = 0, top3 = 0;
        for (String line : Files.readAllLines(Path.of(args[0]))) {
            String[] row = line.split("\\t",-1);
            List<String> guesses = decoder.predictNextWords(row[0], row[1], false);
            if (row[2].equalsIgnoreCase(guesses.get(1))) top1++;
            if (guesses.stream().anyMatch(row[2]::equalsIgnoreCase)) top3++;
            count++;
        }
        if (count != 1000) throw new AssertionError("Missing validation phrases");
        System.out.printf("n=%d top1=%d top3=%d%n", count, top1, top3);
    }
}
