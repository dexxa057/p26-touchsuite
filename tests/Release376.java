package com.zinwa.p26touch;

import android.content.Context;
import android.text.InputType;
import java.util.List;

/** Routing must change immediately, without rebuilding a dictionary. */
public final class Release376 extends Editing {
    private static void toggle() {
        Context c = new Context();
        check(!Prefs.hybrid, "new profiles start in stable mode");
        String[] histories = {"je suis", "how are", "çok güzel", "ich habe", "voy a",
                              "ci vediamo", "我们明天", "우리 학교", "また明日"};
        for (int i=0; i<histories.length; i++) {
            WindowModel m = WindowModel.load(c, Prefs.LANG_CODES[i]);
            check(m != null, "model " + i);
            String h = histories[i];
            List<String> a = m.predict(i, "", "", h, 12);
            List<String> partial = m.predict(i, "", "", h, 12, true);
            Prefs.hybrid = true;
            List<String> b = m.predict(i, "", "", h, 12);
            check(!b.isEmpty() && a.get(0).equals(b.get(0)), "centre " + i);
            if (i<2 || i>5) check(a.equals(b), "unaffected profile " + i);
            check(partial.equals(m.predict(i, "", "", h, 12, true)), "partial " + i);
            Prefs.hybrid = false;
            check(a.equals(m.predict(i, "", "", h, 12)), "return to stable " + i);
        }
    }

    private static void french() {
        for (int layout : new int[]{PassportLayout.LAYOUT_QWERTZ, PassportLayout.LAYOUT_QWERTY,
                                    PassportLayout.LAYOUT_AZERTY}) {
            Prefs.layout = layout;
            Prefs.swapYz = layout == PassportLayout.LAYOUT_QWERTZ;
            start("je fais juste untest");
            center("un test", true);
            type(" ");
            expect("Je fais juste un test ");
            back();
            expect("Je fais juste untest");
            type(" ");
            expect("Je fais juste untest ");
            start("je fais juste un test ");
            expect("Je fais juste un test ");
            start("plusieurs unites ");
            expect("Plusieurs unités ");
        }
        check(ime.decoder.autoCorrectWord("unTest","","",true)==null, "identifier");
        check(ime.decoder.autoCorrectWord("UNTEST","","",true)==null, "acronym");
        check(ime.decoder.autoCorrectWord("Untest","je","vois",false)==null, "proper name");
        Prefs.autoCorrect = false;
        start("je fais juste untest ");
        expect("Je fais juste untest ");
        Prefs.autoCorrect = true;
        for (int variation : new int[]{InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,InputType.TYPE_TEXT_VARIATION_URI}) {
            info.inputType = InputType.TYPE_CLASS_TEXT | variation;
            start("untest ");
            expect("untest ");
        }
        info.inputType = InputType.TYPE_CLASS_TEXT;
        check(ime.decoder.addPersonalWord(ime,"untest"), "personal word");
        start("je fais juste untest ");
        expect("Je fais juste untest ");
        ime.decoder.removePersonalWord(ime,"untest");
        ime.decoder.flushPendingIo();
    }

    public static void main(String[] args) throws Exception {
        int i = Integer.numberOfTrailingZeros(Integer.getInteger("mask"));
        if (i==0) toggle();
        String[][][] examples = {
            {{"unessai","Un essai"},{"unechose","Une chose"},{"unexemple","Un exemple"},
             {"uniforme","Uniforme"},{"univers","Univers"},{"unite","Unité"}},
            {{"thestory","The story"},{"myname","My name"},{"therapist","Therapist"},{"theory","Theory"}},
            {{"birtest","Bir test"},{"birmesaj","Bir mesaj"},{"bugun","Bugün"}},
            {{"einfach","Einfach"},{"einkauf","Einkauf"}},
            {{"unlibro","Un libro"},{"unacasa","Una casa"},{"unico","Único"}},
            {{"untest","Un test"},{"unlibro","Un libro"},{"unito","Unito"},{"unica","Unica"}}
        };
        Prefs.learn = false;
        Prefs.autoCorrect = true;
        info.initialSelStart = info.initialSelEnd = 0;
        info.inputType = InputType.TYPE_CLASS_TEXT;
        ime = new P26InputMethodService();
        for (int n=0; n<2000 && !ime.decoder.isReady(); n++) Thread.sleep(10);
        check(ime.decoder.isReady(), "decoder timeout");
        for (boolean hybrid : new boolean[]{false,true}) {
            Prefs.hybrid = hybrid;
            for (String[] row : examples[i]) {
                start(row[0]+" ");
                expect(row[1]+" ");
            }
        }
        if (i==0) french();
        System.out.println("EDIT_376_OK " + Prefs.LANG_CODES[i] + " profiles=2");
    }
}
