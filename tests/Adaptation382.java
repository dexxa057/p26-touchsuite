package com.zinwa.p26touch;

import android.content.Context;
import java.util.List;

/** Synthetic change of habit. The control is the same context and the old
 * continuation. There are no examples from user dictionaries in this test. */
public final class Adaptation382 {
    private static final String[] scenarios={
        "on se voit demain jeudi lundi","we will meet tomorrow thursday monday",
        "bir kahve içelim alalım yapalım","wir treffen uns morgen donnerstag montag",
        "nos vemos mañana jueves lunes","ci vediamo domani giovedì lunedì",
        "我 想 吃 喝 买","우리 내일 만나자 가자 보자","私 は 明日 今日 昨日"
    };
    public static void main(String[] args) throws Exception {
        int lang=Integer.numberOfTrailingZeros(Integer.getInteger("mask"));
        Prefs.learn=true;
        Prefs.scriptMode=lang<6?0:lang-5;
        Context c=new Context();
        GlideDecoder d=GlideDecoder.get(c);
        for(int i=0;i<2000 && !d.isReady();i++)Thread.sleep(10);
        if(!d.isReady())throw new AssertionError("dictionary");
        String[] parts=scenarios[lang].split(" ");
        int n=parts.length;
        String a=parts[n-5],b=parts[n-4];
        String h=(lang==6 || lang==8)?a+b:a+" "+b;
        int old=0,recent=0,stays=0,trio=0;
        for(int trial=0;trial<3;trial++){
            d.clearAllLearning(c);
            String original=parts[n-3+trial],other=parts[n-3+(trial+1)%3];
            for(int i=0;i<3;i++)d.recordWordTransition(c,a,b,original,h);
            List<String> learned=d.predictNextWords(a,b,false,h,false,true);
            if(original.equalsIgnoreCase(learned.get(1)))old++;
            for(int i=0;i<26;i++)d.recordWordTransition(c,"","pause","test","");
            d.recordWordTransition(c,a,b,other,h);
            List<String> once=d.predictNextWords(a,b,false,h,false,true);
            if(original.equalsIgnoreCase(once.get(1)))stays++;
            d.recordWordTransition(c,a,b,other,h);
            List<String> after=d.predictNextWords(a,b,false,h,false,true);
            if(other.equalsIgnoreCase(after.get(1)))recent++;
            if(after.stream().anyMatch(original::equalsIgnoreCase) && after.stream().anyMatch(other::equalsIgnoreCase))trio++;
        }
        System.out.printf("%d,%d,%d,%d%n",old,recent,stays,trio);
        d.clearAllLearning(c);
        d.flushPendingIo();
        System.exit(0);
    }
}
