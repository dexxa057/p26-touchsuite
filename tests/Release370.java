package com.zinwa.p26touch;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.nio.file.*;

public final class Release370 extends Editing {
    public static void main(String[] args) throws Exception {
        Prefs.learn=false;
        Prefs.autoCorrect=true;
        info.initialSelStart=info.initialSelEnd=0;
        info.inputType=InputType.TYPE_CLASS_TEXT;
        ime=new P26InputMethodService();
        GlideDecoder d=ime.decoder;
        for(int i=0;i<2000 && !d.isReady();i++) Thread.sleep(10);
        check(d.isReady(),"timeout");
        int mask=Integer.getInteger("mask");
        if(mask==511) {
            Prefs.scriptMode=CjkEngine.SCRIPT_ZH;
            start("xiexie "); expect("谢谢");
            start("nihaoma "); expect("你好吗");
            start("woaizhongguo "); expect("我爱中国");
            Prefs.scriptMode=CjkEngine.SCRIPT_JA;
            start("ikimasu "); expect("行きます");
            start("watashiha "); expect("私は");
            start("tabemashita "); expect("食べました");
            Prefs.scriptMode=CjkEngine.SCRIPT_KO;
            start("dkssudgktpdz "); expect("안녕하세요 ");
            start("rkatkgkqslek "); expect("감사합니다 ");
            start("dkssud"); expect("안녕");
            check("학교는".equals(ReadingIndex.korean("학교은")),"Korean particle");
            check("할 수 있어".equals(ReadingIndex.korean("할수있어")),"Korean spacing");
            check(d.predictPrefix("할수있어","","",true).contains("할 수 있어"),"Korean HUD");
        } else if(mask==8) {
            start("wir kommen morgen "); expect("Wir kommen morgen ");
            start("guten morgen "); expect("Guten Morgen ");
            start("das wochen ende "); expect("Das Wochenende ");
            start("ihr seid heute "); expect("Ihr seid heute ");
            start("seit gestern "); expect("Seit gestern ");
        } else if(mask==16) {
            start("di lo que piensas "); expect("Di lo que piensas ");
            start("esto es justo la cosa que necesitas "); expect("Esto es justo la cosa que necesitas ");
            start("que necesitas "); expect("Qué necesitas ");
            Prefs.marks=true;
            start("como estas"); ime.onInsertSymbol("?"); expect("¿Cómo estás?");
            back(); expect("Como estas");
            Prefs.marks=false;
            start("tu puedes "); expect("Tú puedes ");
            back(); expect("Tu puedes");
            type(" "); expect("Tu puedes ");
            start("tu casa "); expect("Tu casa ");
        } else if(mask==1) {
            start("je suis en ");
            check(ime.hudView.candidates.contains("train de"),"phrase HUD "+ime.hudView.candidates);
            ime.onPickPrediction(2,"train de"); expect("Je suis en train de ");
            Prefs.profile=0;
            start("bonjout "); expect("Bonjout ");
            start("tu es la"); ime.onInsertSymbol("!"); expect("Tu es la!");
            Prefs.profile=2;
            check("beaucoup".equals(d.extraCorrection("beaucoupx","","merci",false)),"intensive context");
            check(d.extraCorrection("beaucoup","","merci",false)==null,"replace valid word");
            Prefs.profile=1;
            start("bonjout "); expect("Bonjour ");
            Prefs.learn=true; Prefs.adaptive=true;
            info.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
            for(int i=0;i<5;i++) start("bonjout a");
            check(d.motor.bonus(0,"bonjout","bonjour")==0,"private profile change");
            info.imeOptions=0;
            for(int i=0;i<4;i++){ start("bonjout "); back(); }
            check(d.motor.bonus(0,"bonjout","bonjour")==0,"undo learned");
            // A refused correction stays disarmed until cleared. Isolate the acceptance test.
            d.clearAllLearning(ime); d.flushPendingIo();
            for(int i=0;i<5;i++) start("bonjout a");
            d.flushPendingIo();
            check(d.motor.bonus(0,"bonjout","bonjour")>0,"accepted correction not counted");
            check(Files.isRegularFile(Path.of("nobackup",MotorProfile.FILE)),"profile not saved");
            d.clearAllLearning(ime);
            d.flushPendingIo();
            check(!Files.exists(Path.of("nobackup",MotorProfile.FILE))
                    && d.motor.bonus(0,"bonjout","bonjour")==0,"profile survived purge");
            MotorProfile m=new MotorProfile();
            for(int i=0;i<5;i++){
                m.observe(0,"bonjout","bonjour",80);
                m.observe(0,"helllo","hello",75);
                m.observe(0,"thankyou","thank you",60);
                m.trace(0,.04f,-.02f);
            }
            Path dir=Files.createTempDirectory("motor");
            m.save(dir.toFile());
            MotorProfile restored=new MotorProfile(); restored.load(dir.toFile());
            check(restored.bonus(0,"bonjout","bonjour")>0 && restored.bonus(1,"bonjout","bonjour")==0,"layout");
            check(restored.bonus(0,"helllo","hello")>0 && restored.bonus(0,"thankyou","thank you")>0,"spacing");
            check(restored.offset(0,0)>0 && restored.offset(0,1)<0,"glide calibration");
            restored.clear();
            check(restored.bonus(0,"bonjout","bonjour")==0 && restored.offset(0,0)==0,"clear");
        }
        System.out.println("RELEASE_OK "+mask);
        System.exit(0);
    }
}
