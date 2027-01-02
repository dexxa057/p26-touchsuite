package com.zinwa.p26touch;

import android.content.Context;
import java.io.*;
import java.util.*;
import java.nio.file.*;

/** Offline replay on the held-out teacher split of the training stream. */
public final class ResidualSamples {
    public static void main(String[] args) throws Exception {
        int mask=Integer.getInteger("mask");
        Prefs.learn=false;
        Prefs.scriptMode=mask==64?1:mask==128?2:mask==256?3:0;
        boolean chars=mask==64 || mask==256;
        GlideDecoder decoder=GlideDecoder.get(new Context());
        for(int i=0;i<2000 && !decoder.isReady();i++) Thread.sleep(10);
        if(!decoder.isReady())throw new AssertionError("dictionary");
        Random rng=new Random(383L+mask);
        int limit=56000,seen=0;
        String[] samples=new String[limit];
        try(BufferedReader br=Files.newBufferedReader(Path.of(args[0]))) {
            String line;
            while((line=br.readLine())!=null) {
                if(!line.startsWith("v "))continue;
                String[] words=line.substring(2).split(" ");
                for(int j=1;j<words.length;j++){
                    int i=seen++<limit?seen-1:rng.nextInt(seen);
                    if(i>=limit)continue;
                    samples[i]=String.join(" ",Arrays.copyOfRange(words,Math.max(0,j-8),j+1));
                }
            }
        }
        try(PrintWriter out=new PrintWriter(Files.newBufferedWriter(Path.of(args[1])))){
            for(String s:samples) {
                if(s==null)break;
                String[] words=s.split(" ");
                int i=words.length-1;
                String a=i<2?"":words[i-2], b=words[i-1];
                String ctx=s.substring(0,s.lastIndexOf(' '));
                List<String> tray=chars?decoder.predictNextWords(b,a+b,false,ctx.replace(" ",""),false,false)
                    :decoder.predictNextWords(a,b,false,ctx,false,false);
                if(tray.size()==3)out.println(s+"\t"+tray.get(1)+" "+tray.get(0)+" "+tray.get(2));
            }
            if(out.checkError())throw new IOException("writing teacher file");
        }
        System.exit(0);
    }
}
