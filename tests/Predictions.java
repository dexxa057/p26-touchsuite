package com.zinwa.p26touch;

import android.content.Context;
import java.nio.file.*;
import java.util.*;

public class Predictions {
    public static void main(String[] args) throws Exception {
        Prefs.learn = false;
        int mask=Integer.getInteger("mask",1);
        boolean chars=mask==64 || mask==256;
        Prefs.scriptMode=mask==64?1:mask==128?2:mask==256?3:0;
        GlideDecoder decoder = GlideDecoder.get(new Context());
        for (int i=0; i<2000 && !decoder.isReady(); i++) Thread.sleep(10);
        if (!decoder.isReady()) throw new AssertionError("Timeout");
        int count = 0, top1 = 0, top3 = 0, chat=0, chat3=0, saved=0, keys=0;
        for (String line : Files.readAllLines(Path.of(args[0]))) {
            String[] row = line.split("\\t",-1);
            String history=row.length>3 && args.length>1 ? row[3] : "";
            List<String> guesses = chars
                    ? decoder.predictNextWords(row[1],row[0]+row[1],false,history.replace(" ",""),false,false)
                    : decoder.predictNextWords(row[0], row[1], false, history, false);
            if (row[2].equalsIgnoreCase(guesses.get(1))) top1++;
            boolean hit=guesses.stream().anyMatch(row[2]::equalsIgnoreCase);
            if(hit) { top3++; saved+=row[2].length(); }
            keys+=row[2].length()+1;
            if(row.length>=5 && row[4].equals("chat")) { chat++; if(hit) chat3++; }
            count++;
        }
        String file=Path.of(args[0]).getFileName().toString();
        boolean invalidCount=file.startsWith("assistant_") ? count<50 :
                file.startsWith("held_") ? count!=10000 : count!=(mask==128?664:1000);
        if (invalidCount) throw new AssertionError("Missing validation phrases");
        System.out.printf("n=%d top1=%d top3=%d chat=%d/%d saved=%d/%d%n", count, top1, top3,chat3,chat,saved,keys);
    }
}
