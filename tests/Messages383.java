package com.zinwa.p26touch;

import android.content.Context;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Greedy acceptance of an exact visible suggestion. One selection costs
 * one operation. Separators and punctuation are excluded from both totals.
 * Reading length is a proxy for CJK. Unknown readings never earn credit. */
public final class Messages383 {
    public static void main(String[] args) throws Exception {
        int mask=Integer.getInteger("mask"),lang=Integer.numberOfTrailingZeros(mask);
        Prefs.learn=false;
        Prefs.scriptMode=mask==64?1:mask==128?2:mask==256?3:0;
        GlideDecoder decoder=GlideDecoder.get(new Context());
        for(int i=0;i<2000 && !decoder.isReady();i++)Thread.sleep(10);
        if(!decoder.isReady())throw new AssertionError("timeout");
        Map<String,String> readings=new HashMap<>();
        boolean compact=lang==6 || lang==8;
        if(lang>=6)for(String line:Files.readAllLines(Path.of(args[1]))) {
            String[] entry=line.split("\\t");
            if(entry.length>=3 && entry[2].matches("[a-z]+"))readings.putIfAbsent(entry[0],entry[2]);
        }
        int messages=0,units=0,known=0,full=0,saved=0,hits=0;
        List<String> rows=Files.readAllLines(Path.of(args[0]));
        for(String row:rows.subList(1,rows.size())){
            messages++;
            String[] tokens=row.split("\\t")[lang].split(compact?"":" ");
            for(int j=0;j<tokens.length;j++){
                units++;
                String expected=tokens[j];
                String spelling=lang<6?PassportLayout.stripToAsciiLetters(expected):readings.get(expected);
                if(spelling==null || spelling.isEmpty())continue;
                int length=spelling.length();
                known++;full+=length;
                if(j==0 || length<=1)continue;
                String p2=j>=2?tokens[j-2]:"",p1=tokens[j-1];
                String history=String.join(compact?"":" ",Arrays.copyOfRange(tokens,Math.max(0,j-8),j));
                if(compact){p1=p2+p1;p2=tokens[j-1];}
                int maxPrefix=lang<6?Math.min(3,length-2):0;
                for(int k=0;k<=maxPrefix;k++){
                    List<String> choices=k==0?decoder.predictNextWords(p2,p1,false,history,false,false):
                            decoder.predictPrefix(spelling.substring(0,k),p2,p1,false,false,history);
                    if(choices.size()!=3)throw new AssertionError(choices);
                    if(choices.stream().anyMatch(expected::equalsIgnoreCase)){
                        saved+=length-k-1;
                        hits++;
                        break;
                    }
                }
            }
        }
        System.out.printf("MESSAGES %d,%d,%d,%d,%d,%d%n",messages,units,known,full,hits,saved);
        System.exit(0);
    }
}
