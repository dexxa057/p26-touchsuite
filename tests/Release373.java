package com.zinwa.p26touch;

import android.os.SystemClock;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.util.*;

public final class Release373 extends Editing {
    static void same(String expected,String actual) {
        check(expected.equals(actual),expected+" / "+actual);
    }
    static void trace(GlideDecoder decoder) {
        GestureTrace g=new GestureTrace();
        g.start(.35f,.2f);
        for(int i=0;i<8;i++)g.move(.3502f,.20f,10);
        check(g.count==1 && g.pause[0]==80,"pause lost");
        for(int i=0;i<700;i++)g.move((i%10)*.09f,.1f,5);
        g.finish(.2f,.3f);
        check(g.count==512 && g.x[511]==.2f,"endpoint");
        PassportLayout.KeySpec[] keys=new PassportLayout.KeySpec[26];
        for(PassportLayout.KeySpec k:PassportLayout.buildKeys(0)) if(k.letter>='a'&&k.letter<='z')keys[k.letter-'a']=k;
        for(int dt:new int[]{4,12,24}) {
            String word="bonjour";
            for(int i=0;i<word.length();i++) {
                PassportLayout.KeySpec k=keys[word.charAt(i)-'a'];
                if(i==0)g.start(k.cx,k.cy);
                for(int j=0;j<4;j++)g.move(k.cx,k.cy,dt);
                if(i==word.length()-1)g.finish(k.cx,k.cy);
            }
            List<String> list=decoder.decodeTrace(g,"","",false);
            check(list.stream().anyMatch(word::equalsIgnoreCase),"speed "+dt+" "+list);
        }
    }

    public static void main(String[] args) throws Exception {
        Prefs.learn=false;
        info.initialSelStart=info.initialSelEnd=0;
        info.inputType=InputType.TYPE_CLASS_TEXT;
        ime=new P26InputMethodService();
        GlideDecoder decoder=ime.decoder;
        for(int n=0;n<2000 && !decoder.isReady();n++)Thread.sleep(10);
        check(decoder.isReady(),"dictionary timeout");
        for(String code:Prefs.LANG_CODES) {
            Dialogue model=Dialogue.load(ime,code);
            check(model!=null && model.network!=null,"missing "+code);
            check(Double.isFinite(model.network.score(new double[31])),"non-finite "+code);
        }
        check(Dialogue.load(ime,"xx")==null,"unknown language");
        same("messages",Polyglot.completion(0,"mes","message"));
        same("asked",Polyglot.completion(1,"have","ask"));
        same("kitaplar",Polyglot.completion(2,"","kitap"));
        same("günler",Polyglot.completion(2,"","gün"));
        same("Wochenende",Polyglot.completion(3,"am","wochen"));
        same("mandarme",Polyglot.completion(4,"puedes","mandar"));
        same("chiamarmi",Polyglot.completion(5,"puoi","chiamare"));
        same("는",Dialogue.form(7,"우리는"));
        same("도착하면 알려줘",Polyglot.phrase(7,"집에"));
        check(Polyglot.completion(0,"une","photo")==null,"agreement");
        trace(decoder);
        start("bon");
        ime.hudView.setCandidates(Arrays.asList("Bonheur","Bonjour","Bonsoir"));
        ime.onFlickStart(7);
        ime.hudView.setCandidates(Arrays.asList("Bon","Bonne","Bons"));
        ime.onFlickEnd(7,2);
        expect("Bonsoir ");
        back(); expect("Bon");
        ime.onFlickStart(8);
        type("j"); ime.onFlickEnd(8,1); expect("Bonj");
        ime.onFlickStart(9);
        SystemClock.nowMs+=600;
        ime.onFlickEnd(9,1); expect("Bonj");
        ime.onFlickStart(10);
        start("autre "); ime.onFlickEnd(10,1); expect("Autre ");
        ime.onFlickStart(11);
        ime.hudView.setClipboardChip("test","test");
        ime.onFlickEnd(11,0); expect("Autre ");
        ime.hudView.clearClipboardChip();
        Prefs.learn=true;
        decoder.clearAllLearning(ime);
        start("bonjour ");
        String chosen=ime.hudView.getCandidateAt(1);
        ime.onFlickStart(12); ime.onFlickEnd(12,1);
        back(); expect("Bonjour ");
        check(!chosen.equals(ime.hudView.getCandidateAt(1)),"unchanged after undo");
        for(int i=0;i<4;i++)decoder.recordWordTransition(ime,"","bonjour","zebratest");
        check(decoder.predictNextWords("","bonjour",false,"bonjour",false,true).contains("zebratest"),"positive learning");
        check(!decoder.predictNextWords("","bonjour",false,"bonjour",false,false).contains("zebratest"),"private transition");
        decoder.clearAllLearning(ime);decoder.flushPendingIo();
        check(!decoder.hasRefusals(),"purge");
        info.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
        start("abc");
        ime.onFlickStart(13);ime.onFlickEnd(13,1);expect("abc");
        System.out.println("RELEASE_373_OK");
        System.exit(0);
    }
}
