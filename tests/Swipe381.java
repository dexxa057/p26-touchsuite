package com.zinwa.p26touch;

import android.content.Context;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Contextual full-word Swipe in the isolated JVM. No personal data. */
public final class Swipe381 {
    static GestureTrace trace(PassportLayout.KeySpec[] keys, String reading, Random random) {
        GestureTrace trace=new GestureTrace();
        float px=0,py=0;
        for(int i=0;i<reading.length();i++) {
            PassportLayout.KeySpec key=keys[reading.charAt(i)-'a'];
            float x=key.cx+(random.nextFloat()-.5f)*.04f;
            float y=key.cy+(random.nextFloat()-.5f)*.04f;
            if(i==0)trace.start(x,y);
            else {
                int intervals=2+random.nextInt(5);
                for(int j=1;j<=intervals;j++) {
                    float t=(float)j/intervals;
                    trace.move(px+(x-px)*t,py+(y-py)*t,6+random.nextInt(11));
                }
            }
            if(random.nextBoolean())trace.move(x,y,10+random.nextInt(19));
            px=x;py=y;
        }
        trace.finish(px,py);
        return trace;
    }

    public static void main(String[] args) throws Exception {
        int mask=Integer.getInteger("mask");
        Prefs.learn=false;
        Prefs.layout=PassportLayout.LAYOUT_QWERTZ;
        Prefs.scriptMode=mask==64?1:mask==128?2:mask==256?3:0;
        GlideDecoder decoder=GlideDecoder.get(new Context());
        for(int i=0;i<2000 && !decoder.isReady();i++)Thread.sleep(10);
        if(!decoder.isReady())throw new AssertionError("timeout");
        PassportLayout.KeySpec[] keys=new PassportLayout.KeySpec[26];
        for(PassportLayout.KeySpec k:PassportLayout.buildKeys(Prefs.layout))
            if(k.letter>='a' && k.letter<='z')keys[k.letter-'a']=k;
        Map<String,String> readings=new HashMap<>();
        if(mask>=64)for(String line:Files.readAllLines(Path.of(args[1]))) {
            String[] entry=line.split("\\t");
            if(entry.length>=3)readings.putIfAbsent(entry[0],entry[2]);
        }
        Random random=new Random(381+mask);
        StringBuilder result=new StringBuilder();
        for(String line:Files.readAllLines(Path.of(args[0]))) {
            String[] row=line.split("\\t",-1);
            String p2=row[0],p1=row[1],target=row[2],history=row[3];
            if(mask==64 || mask==256) {
                // Pick the longest dictionary word ending at the sampled
                // position. Withhold the ENTIRE word from the context.
                String[] units=history.split(" ");
                int start=-1;
                for(int i=2;i<units.length;i++) {
                    StringBuilder token=new StringBuilder();
                    for(int j=i;j<units.length;j++)token.append(units[j]);
                    token.append(target);
                    if(readings.containsKey(token.toString())){
                        start=i;target=token.toString();break;
                    }
                }
                if(start<0)continue;
                p2=units[start-1];p1=units[start-2]+p2;
                history=String.join("",java.util.Arrays.copyOf(units,start));
            }
            String reading=mask>=64?readings.get(target):PassportLayout.stripToAsciiLetters(target);
            if(reading==null || !reading.matches("[a-z]{3,12}"))continue;
            GestureTrace t=trace(keys,reading,random);
            List<String> base=List.copyOf(decoder.decodeTrace(t,p2,p1,false,false));
            List<String> resultWords=decoder.decodeInContext(t,p2,p1,history,false,false);
            if(base.size()!=resultWords.size() || !base.containsAll(resultWords) || !resultWords.containsAll(base))
                throw new AssertionError("Long context changed the Swipe candidate set");
            int rank=0;
            for(int j=0;j<resultWords.size();j++)if(target.equalsIgnoreCase(resultWords.get(j)))rank=j+1;
            result.append(rank);
        }
        System.out.println("RANKS "+result);
        System.exit(0);
    }
}
