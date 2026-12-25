package com.zinwa.p26touch;
import java.nio.file.*;
import java.util.*;
import android.content.Context;

public final class Score374 {
    public static void main(String[] args) throws Exception {
        int mask=Integer.getInteger("mask");
        Prefs.learn=false;
        Prefs.scriptMode=mask==64?1:mask==128?2:mask==256?3:0;
        GlideDecoder decoder=GlideDecoder.get(new Context());
        for(int i=0;i<2000 && !decoder.isReady();i++)Thread.sleep(10);
        if(!decoder.isReady())throw new AssertionError("timeout");
        boolean chars=mask==64 || mask==256;
        for(String file:args) {
            int n=0,one=0,three=0,saved=0,keys=0;
            for(String line:Files.readAllLines(Path.of(file))) {
                if(line.isEmpty())continue;
                String[] r=line.split("\\t",-1);
                List<String> result=chars?decoder.predictNextWords(r[1],r[0]+r[1],false,r[3].replace(" ",""),false,false)
                    :decoder.predictNextWords(r[0],r[1],false,r[3],false,false);
                if(result.size()!=3)throw new AssertionError("invalid result");
                n++;
                if(result.get(1).equalsIgnoreCase(r[2]))one++;
                if(result.stream().anyMatch(r[2]::equalsIgnoreCase)) {three++;saved+=r[2].length();}
                keys+=r[2].length()+1;
            }
            System.out.printf("%s n=%d top1=%d top3=%d saved=%d/%d%n",Path.of(file).getFileName(),n,one,three,saved,keys);
        }
    }
}
