package com.zinwa.p26touch;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.nio.file.*;
import java.util.*;

public final class Release371 extends Editing {
    public static void main(String[] args) throws Exception {
        Prefs.learn=false;
        Prefs.autoCorrect=true;
        info.initialSelStart=info.initialSelEnd=0;
        info.inputType=InputType.TYPE_CLASS_TEXT;
        ime=new P26InputMethodService();
        GlideDecoder d=ime.decoder;
        for(int i=0;i<2000 && !d.isReady();i++) Thread.sleep(10);
        check(d.isReady(),"timeout");
        for(String code:Prefs.LANG_CODES) {
            check(NextRanker.Index.load(ime,code)!=null,"index "+code);
            check(ContextualLanguageModel.load(ime,"lm_"+code+".bin").getTransitionCount()>0,"lm "+code);
        }
        check(NextRanker.Index.load(ime,"unknown")==null,"unknown model");
        check(Polyglot.validShortcuts("rdv=rendez-vous\njarr=j'arrive"),"shortcut");
        check(!Polyglot.validShortcuts("abc=def\nABC=xyz") && !Polyglot.validShortcuts("abc="),"bad shortcut");
        Prefs.shortcuts="zzx=rendez vous";
        start("zzx "); expect("Rendez vous ");
        back(); expect("Zzx");
        type(" "); expect("Zzx ");
        info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        start("zzx "); expect("Zzx ");
        info.imeOptions=0;
        info.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
        start("zzx "); expect("zzx ");
        info.inputType=InputType.TYPE_CLASS_TEXT;
        start("merci "); ime.onInsertSymbol(","); expect("Merci,");
        start("merci abi a demain "); expect("Merci abi à demain ");
        back(); expect("Merci abi a demain");
        start("bonjour merci ");
        ime.onWordDeleteStep(-1); expect("Bonjour ");
        ime.onWordDeleteStep(1); expect("Bonjour merci ");
        ime.onWordDeleteEnd();
        for(int i=0;i<3;i++) {
            start("bonjour ");
            ime.hudView.setCandidates(Arrays.asList("une","deux","trois"));
            ime.onFlickUp(i);
            expect("Bonjour "+new String[]{"une","deux","trois"}[i]+" ");
        }
        Prefs.learn=true;
        start("je suis en ");
        int column=ime.hudView.candidates.indexOf("train de");
        check(column>=0,"missing phrase");
        ime.onFlickUp(column); expect("Je suis en train de ");
        back(); expect("Je suis en ");
        check(!ime.hudView.candidates.contains("train de"),"rejected phrase");
        d.clearAllLearning(ime); d.flushPendingIo();
        MotorProfile m=new MotorProfile();
        for(int i=0;i<5;i++){
            check(m.observe(0,"clavire","clavier",70),"transposition");
            m.trace(0,0,.2f,true,.04f,-.02f);
            m.trace(0,25,.8f,false,-.04f,.02f);
        }
        Path dir=Files.createTempDirectory("calibration");
        m.save(dir.toFile());
        MotorProfile restored=new MotorProfile();
        restored.load(dir.toFile());
        check(restored.bonus(0,"clavire","clavier")>0,"swap retention");
        check(restored.offset(0,0,.2f,true,0)>0 && restored.offset(0,25,.8f,false,0)<0,"zones");
        for(int i=0;i<512;i++) restored.observe(0,"helllo","hello",70);
        check(restored.bonus(0,"clavire","clavier")==0,"aging");
        restored.clear();
        check(restored.offset(0,25,.8f,false,0)==0,"zone erasure");
        check("arkadaşlarım".equals(Polyglot.word(2,4,"","arkadaslarim")),"Turkish");
        check("Hauptbahnhof".equals(Polyglot.pair(3,"der","haupt","bahnhof")),"German");
        check("have known".equals(Polyglot.pair(1,"should","of","known")),"English participle");
        check(Polyglot.pair(1,"should","of","course")==null,"English parenthesis");
        check(Polyglot.pair(4,"lo","que","piensas")==null,"Spanish relative");
        check(Polyglot.pair(4,"cosa","que","necesitas")==null,"Spanish relative clause");
        check("Qué necesitas".equals(Polyglot.pair(4,"","Que","necesitas")),"Spanish");
        check("Un'esperienza".equals(Polyglot.pair(5,"","Un","esperienza")),"Italian");
        check("갈 수 있어요".equals(ReadingIndex.korean("갈수있어요")),"Korean");
        ReadingIndex reading=new ReadingIndex(Collections.emptyList());
        check("明天去北京".equals(reading.convert("mingtianqubeijing",6,"",null)),"Chinese");
        check("今日から".equals(reading.convert("kyoukara",8,"",null)),"Japanese");
        System.out.println("RELEASE_371_OK");
        System.exit(0);
    }
}
