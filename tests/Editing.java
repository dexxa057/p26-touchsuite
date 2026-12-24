package com.zinwa.p26touch;

import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import java.nio.file.Files;
import java.nio.file.Path;

public class Editing {
    static final EditorInfo info = new EditorInfo();
    static P26InputMethodService ime;
    static void start(String phrase) {
        ime.conn.reset("");
        ime.onStartInput(info, false);
        type(phrase);
    }
    static void type(String phrase) { TestV3.typeAsciiPhrase(ime, phrase); }
    static void back() { ime.onKeyDown(KeyEvent.KEYCODE_DEL, new KeyEvent(14)); }
    static void expect(String text) { TestV3.assertEq(ime.conn.buf.toString(), text, "editor"); }
    static void center(String text, boolean armed) {
        TestV3.assertEq(ime.hudView.getCandidateAt(1), text, "HUD");
        TestV3.assertEq(ime.hudView.autoCorrectArmed, armed, "auto");
    }
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    public static void main(String[] args) throws Exception {
        Prefs.learn = false;
        Prefs.autoCorrect = true;
        info.initialSelStart = info.initialSelEnd = 0;
        info.inputType = InputType.TYPE_CLASS_TEXT;
        ime = new P26InputMethodService();
        for (int i=0; i<2000 && !ime.decoder.isReady(); i++) Thread.sleep(10);
        check(ime.decoder.isReady(), "decoder timeout");
        GlideDecoder decoder = ime.decoder;
        Path file = Path.of("nobackup/refusals.tsv");
        if (args.length > 0) {
            Prefs.learn = true;
            check(decoder.hasRefusals(), "missing refusal on restart");
            start("your right about ");
            expect("Your right about ");
            start("your right to ");
            expect("Your right to ");
            type("ask ");
            expect("You're right to ask ");
            start("your right about");
            center("You're right about", false);
            ime.onPickPrediction(1, ime.hudView.getCandidateAt(1));
            expect("You're right about ");
            type("a");
            check(!decoder.hasRefusals(), "explicit choice did not reset refusal");
            start("your right about ");
            expect("You're right about ");
            back();
            decoder.flushPendingIo();
            check(decoder.hasRefusals(), "refusal not recorded again");
            decoder.clearAllLearning(ime);
            decoder.flushPendingIo();
            check(!Files.exists(file) && !decoder.hasRefusals(), "history survived purge");
            System.out.println("EDIT_RESTART_OK");
            return;
        }

        for (int layout : new int[]{PassportLayout.LAYOUT_QWERTZ, PassportLayout.LAYOUT_QWERTY, PassportLayout.LAYOUT_AZERTY}) {
            Prefs.layout = layout;
            Prefs.swapYz = layout == PassportLayout.LAYOUT_QWERTZ;
            start("thank tou ");
            expect("Thank you ");
        }
        Prefs.layout = PassportLayout.LAYOUT_QWERTZ;
        Prefs.swapYz = true;
        start("your right to ");
        expect("Your right to ");
        center("You're right to", false);
        type("vote matters ");
        expect("Your right to vote matters ");
        start("your right to privacy matters ");
        expect("Your right to privacy matters ");
        start("your right to choose is protected ");
        expect("Your right to choose is protected ");
        start("your right to ask ");
        expect("You're right to ask ");
        back();
        expect("Your right to ask");
        info.inputType |= InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION | EditorInfo.IME_ACTION_SEND;
        for (String[] row : new String[][]{{"tu es la","Tu es là"},{"tu es la ","Tu es là"},
                {"your right","You're right"},{"bonjout","Bonjour"},{"bien sur","Bien sûr"}}) {
            start(row[0]);
            check(ime.onKeyDown(KeyEvent.KEYCODE_ENTER, new KeyEvent(28)), "Enter must be consumed");
            check(ime.onKeyUp(KeyEvent.KEYCODE_ENTER, new KeyEvent(28)), "Enter up leaked");
            expect(row[1]+"\n");
            check(ime.conn.actions==0, "unexpected send");
        }
        info.inputType = InputType.TYPE_CLASS_TEXT;
        for (int action : new int[]{EditorInfo.IME_ACTION_SEND, EditorInfo.IME_ACTION_SEARCH}) {
            info.imeOptions = action;
            start("bonjout");
            int count = ime.conn.actions;
            ime.onKeyDown(KeyEvent.KEYCODE_ENTER, new KeyEvent(28));
            ime.onKeyUp(KeyEvent.KEYCODE_ENTER, new KeyEvent(28));
            expect("Bonjour");
            check(ime.conn.actions==count+1 && ime.conn.lastAction==action
                    && "Bonjour".equals(ime.conn.submitted), "incorrect editor action");
        }
        info.imeOptions = 0;
        start("your right");
        center("You're right", false);
        type(" ");
        expect("Your right ");
        center("You're right", false);
        ime.onPickPrediction(1, ime.hudView.getCandidateAt(1));
        expect("You're right ");
        back();
        expect("Your right");
        type(" ");
        expect("Your right ");
        start("its working ");
        ime.onInsertSymbol(".");
        expect("It's working.");
        back();
        expect("Its working");
        start("its working");
        ime.onInsertSymbol("!");
        expect("It's working!");
        back();
        expect("Its working");
        start("it is your right");
        ime.onInsertSymbol(".");
        expect("It is your right.");
        start("il aurait du bon vin ");
        expect("Il aurait du bon vin ");
        start("tu aurais du ");
        center("dû", false);
        type("le faire ");
        expect("Tu aurais dû le faire ");
        back();
        expect("Tu aurais du le faire");
        type(" ");
        expect("Tu aurais du le faire ");
        start("tu aurais du");
        ime.onInsertSymbol(".");
        expect("Tu aurais dû.");
        start("je suis bien sur ");
        type("la route ");
        expect("Je suis bien sur la route ");
        start("bien sur");
        ime.onInsertSymbol(",");
        expect("Bien sûr,");
        start("did she have time ");
        expect("Did she have time ");
        start("merci abi ");
        expect("Merci abi ");
        start("une update ");
        expect("Une update ");
        start("le build ");
        expect("Le build ");
        start("your right ");
        ime.onUpdateSelection(11, 11, 8, 8, -1, -1);
        ime.onUpdateSelection(8, 8, 11, 11, -1, -1);
        type("about ");
        expect("Your right about ");
        start("your right ");
        ime.conn.buf.replace(0,4,"They");
        type("about ");
        expect("They right about ");
        start("your right ");
        ime.conn.buf.append("text");
        ime.conn.setSelection(11,15);
        ime.onPickPrediction(1, ime.hudView.getCandidateAt(1));
        expect("Your right text");
        start("your right ");
        ime.conn.reset("Your right Your right ");
        ime.onPickPrediction(1, ime.hudView.getCandidateAt(1));
        expect("Your right Your right ");
        start("your right ");
        ime.onFinishInput();
        start("about ");
        expect("About ");
        start("your right about ");
        expect("You're right about ");
        back();
        expect("Your right about");
        type(" ");
        expect("Your right about ");
        check(!decoder.hasRefusals(), "learning off");
        Prefs.learn = true;
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        start("your right about ");
        expect("You're right about ");
        back();
        check(!decoder.hasRefusals(), "private field learned");
        info.imeOptions = 0;
        start("your right about ");
        expect("You're right about ");
        back();
        expect("Your right about");
        decoder.flushPendingIo();
        check(Files.readString(file).matches("[a-f0-9]{64}\\t1\\n"), "unexpected refusal file");
        start("your right about ");
        expect("Your right about ");
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        start("your right about ");
        expect("You're right about ");
        System.out.println("EDIT_OK");
    }
}
