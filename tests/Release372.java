package com.zinwa.p26touch;

import android.content.Context;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.nio.file.*;
import java.util.*;

public final class Release372 extends Editing {
    static void same(String expected,String actual) {
        check(expected.equals(actual),expected+" / "+actual);
    }

    static void personalization(GlideDecoder d) throws Exception {
        Path data=ime.getNoBackupFilesDir().toPath().resolve("user_bigrams.tsv");
        d.clearAllLearning(ime);
        d.flushPendingIo();
        check(!Files.exists(data),"reset");
        Prefs.learn=false;
        d.recordWordTransition(ime,"de","mon","projet","autour de mon");
        Prefs.learn=true;
        Context.unlocked=false;
        d.recordWordTransition(ime,"de","mon","projet","autour de mon");
        Context.unlocked=true;
        check(d.getLearnedBigramCount()==0,"blocked history");
        info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        start("ceci reste un secret ");
        info.imeOptions=0;
        check(d.getLearnedBigramCount()==0,"incognito history");
        for(int i=0;i<2;i++) {
            d.recordWordTransition(ime,"de","mon","projet","discussion autour de mon");
            d.recordWordTransition(ime,"mon","projet","local","autour de mon projet");
        }
        for(int i=0;i<4;i++)d.recordWordTransition(ime,"de","mon","travail","loin de mon");
        d.flushPendingIo();
        String stored=Files.readString(data);
        check(!stored.contains("discussion") && !stored.contains("secret"),"history too long");
        check(stored.contains("autour de mon\tprojet\t2"),"missing three-word key");
        List<String> pair=d.predictNextWords("de","mon",false,"autour de mon",true);
        check(pair instanceof NextRanker.Picks && pair.contains("projet local"),"learned phrase "+pair);
        same("projet",((NextRanker.Picks)pair).alternate);
        same("projet",d.predictNextWords("de","mon",false,"autour de mon",false).get(1));
        same("travail",d.predictNextWords("de","mon",false,"loin de mon",false).get(1));
        check(!d.predictNextWords("de","mon",false,"autour de mon",true,false).contains("projet local"),"private phrase");
        d.removePersonalWord(ime,"autour");
        d.flushPendingIo();
        check(!Files.readString(data).contains("autour"),"prefix purge");
        d.removePersonalWord(ime,"de");
        d.flushPendingIo();
        check(!Files.readString(data).contains(" de "),"middle purge");
        d.clearAllLearning(ime);
        d.recordWordTransition(ime,"","ancien","unique");
        java.lang.reflect.Field events=GlideDecoder.class.getDeclaredField("transitionsSinceDecay");
        events.setAccessible(true);
        events.setInt(d,1023);
        d.recordWordTransition(ime,"","nouveau","récent");
        d.flushPendingIo();
        same("#age\t0",Files.readAllLines(data).get(0));
        check(!Files.readString(data).contains("ancien") && d.getLearnedBigramCount()==1,"aging");
        d.clearAllLearning(ime);
        d.flushPendingIo();
        check(!Files.exists(data),"erase private phrases");
    }

    public static void main(String[] args) throws Exception {
        Prefs.learn=false;
        info.initialSelStart=info.initialSelEnd=0;
        info.inputType=InputType.TYPE_CLASS_TEXT;
        int mask=Integer.getInteger("mask");
        Prefs.scriptMode=mask==64?1:mask==256?3:0;
        ime=new P26InputMethodService();
        GlideDecoder d=ime.decoder;
        for(int i=0;i<2000 && !d.isReady();i++) Thread.sleep(10);
        check(d.areSuggestionsReady() && d.isReady(),"load timeout");
        for(String code:Prefs.LANG_CODES) {
            NextRanker.Index index=NextRanker.Index.load(ime,code);
            check(index!=null && index.trees!=null && index.trees.n==36,"trees "+code);
            check(Double.isFinite(index.trees.score(new double[21])),"score "+code);
        }
        if(mask==1) {
            same("avez parlé",Polyglot.pair(0,"vous","avez","parler"));
            same("doesn't work",Polyglot.pair(1,"it","dont","work"));
            same("geliyor musun",Polyglot.word(1,6,"","geliyormusun"));
            check(Polyglot.word(1,6,"","mayormu")==null,"foreign stem");
            same("kitaplar",Polyglot.word(2,4,"","kitapler"));
            same("günler",Polyglot.word(2,4,"","günlar"));
            same("seit gestern",Polyglot.pair(3,"schon","seid","gestern"));
            same("Cuándo vienes",Polyglot.pair(4,"","Cuando","vienes"));
            same("ho visto",Polyglot.pair(5,"io","o","visto"));
            same("먹을 수 있습니다",ReadingIndex.korean("먹을수있습니다"));
            same("서울로",ReadingIndex.korean("서울으로"));
            same("한국으로",ReadingIndex.korean("한국로"));
            check(ReadingIndex.korean("서울로")==null,"correct particle");
            personalization(d);
        } else {
            String h=mask==64?"今天":"日本";
            String expected=mask==64?"早上":"では";
            List<String> picks=d.predictNextWords(h.substring(1),h,false,h,true);
            check(picks instanceof NextRanker.Picks && picks.contains(expected),"lexical "+picks);
            check(!d.predictNextWords(h.substring(1),h,false,h,false).contains(expected),"phrase switch");
        }
        System.out.println("RELEASE_372_OK "+mask);
        System.exit(0);
    }
}
