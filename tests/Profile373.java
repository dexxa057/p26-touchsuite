package com.zinwa.p26touch;

import android.content.Context;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Synthetic rehearsal in the JVM test directory. Never read or train a user's profile. */
public final class Profile373 {
    static List<List<String>> predict(GlideDecoder decoder,List<String[]> rows,boolean personal) {
        List<List<String>> out=new ArrayList<>();
        for(String[] r:rows) {
            List<String> picks=decoder.predictNextWords(r[0],r[1],false,r[3],false,personal);
            if(picks.size()!=3)throw new AssertionError("Unexpected HUD size");
            out.add(picks);
        }
        return out;
    }
    static int hits(List<List<String>> result,List<String[]> rows) {
        int n=0;
        for(int i=0;i<rows.size();i++) {
            String target=rows.get(i)[2];
            if(result.get(i).stream().anyMatch(target::equalsIgnoreCase))n++;
        }
        return n;
    }
    public static void main(String[] args) throws Exception {
        int mask=Integer.getInteger("mask");
        Prefs.learn=true;
        Prefs.scriptMode=mask==64?1:mask==128?2:mask==256?3:0;
        Context c=new Context();
        GlideDecoder decoder=GlideDecoder.get(c);
        for(int i=0;i<2000 && !decoder.isReady();i++)Thread.sleep(10);
        if(!decoder.isReady())throw new AssertionError("dictionary timeout");
        for(String file:args) {
            decoder.clearAllLearning(c);
            decoder.flushPendingIo();
            List<String[]> rows=new ArrayList<>();
            for(String line:Files.readAllLines(Path.of(file))) {
                if(line.isEmpty())continue;
                String[] r=line.split("\\t",-1);
                if(mask==64 || mask==256) {
                    String two=r[0]+r[1];
                    r[0]=r[1];
                    r[1]=two;
                    r[3]="";
                }
                rows.add(r);
            }
            if(rows.isEmpty())continue;
            List<List<String>> baseline=predict(decoder,rows,true);
            List<List<String>> privateBaseline=predict(decoder,rows,false);
            for(int i=0;i<3;i++)for(String[] r:rows)decoder.recordWordTransition(c,r[0],r[1],r[2],r[3]);
            decoder.flushPendingIo();
            List<List<String>> trained=predict(decoder,rows,true);
            if(!privateBaseline.equals(predict(decoder,rows,false)))throw new AssertionError("Private results changed");
            decoder.clearAllLearning(c);
            decoder.flushPendingIo();
            if(!baseline.equals(predict(decoder,rows,true)))throw new AssertionError("History retained after clearing");
            System.out.printf("%s n=%d before=%d rehearsed=%d private=OK clear=OK%n",
                    Path.of(file).getFileName(),rows.size(),hits(baseline,rows),hits(trained,rows));
        }
        System.exit(0);
    }
}
