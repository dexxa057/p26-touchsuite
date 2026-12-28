package com.zinwa.p26touch;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;

/** Exercise the IME part of the on-device walkthrough, independent of the physical sensor. */
public final class Release378 extends Editing {
    public static void main(String[] args) throws Exception {
        Prefs.learn = false;
        Prefs.autoCorrect = true;
        info.initialSelStart = info.initialSelEnd = 0;
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        ime = new P26InputMethodService();
        for (int i=0; i<2000 && !ime.decoder.isReady(); i++) Thread.sleep(10);
        check(ime.decoder.isReady(), "dictionaries");
        start("");
        Release374.drag("salut", false, null);
        check("salut".equalsIgnoreCase(ime.conn.buf.toString().trim()), "Swipe salut: "+ime.conn.buf);
        start("");
        ime.onPullDigitPreview(4); ime.onPullDigitCommit(4);
        expect("5");
        start("bon");
        String middle = ime.hudView.getCandidateAt(1);
        check(!middle.isBlank(),"missing central suggestion");
        ime.onFlickStart(11);
        ime.onFlickEnd(11,1);
        expect(middle+" ");
        start("bonjour");
        ime.onCursorStep(-3,0,false);
        check(ime.conn.cursor==4,"cursor");
        expect("Bonjour");
        start("paris lyon");
        ime.onWordDeleteStep(-1);
        expect("Paris ");
        ime.onWordDeleteStep(1);
        ime.onWordDeleteEnd();
        expect("Paris lyon");
        start("");
        ime.onFnKey(16);
        expect("1");
        System.out.println("GESTURE_IME_OK swipe=salut pull=5 flick="+middle+" cursor=4 restore=ok fn=1");
        System.exit(0);
    }
}
