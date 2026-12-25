package com.zinwa.p26touch;
import android.view.inputmethod.EditorInfo;
import android.text.InputType;
import java.nio.file.*;
public class Probe {
    public static void main(String[] args) throws Exception {
        Prefs.learn = false;
        Prefs.autoCorrect = true;
        Prefs.layout = Integer.getInteger("layout",PassportLayout.LAYOUT_QWERTZ);
        Prefs.swapYz = Prefs.layout == PassportLayout.LAYOUT_QWERTZ;
        P26InputMethodService ime = new P26InputMethodService();
        for (int i=0; i<2000 && !ime.decoder.isReady(); i++) Thread.sleep(10);
        if (!ime.decoder.isReady()) throw new AssertionError("Decoder timeout");
        if (ime.decoder.getContextualTransitionCount()!=Integer.parseInt(args[2]))
            throw new AssertionError("Unexpected transition count");
        EditorInfo info = new EditorInfo();
        info.initialSelStart = info.initialSelEnd = 0;
        info.inputType = InputType.TYPE_CLASS_TEXT;
        java.util.List<String> phrases = Files.readAllLines(Paths.get(args[0]));
        java.util.List<String> input = new java.util.ArrayList<>(phrases);
        if (!"3".equals(System.getProperty("mask"))) input.addAll(Files.readAllLines(Paths.get(args[3])));
        for (String line : input) {
            String[] row = line.split("\t");
            if (!java.util.Arrays.asList(args[1].split(",")).contains(row[0])) continue;
            ime.conn.reset("");
            ime.onStartInput(info, false);
            TestV3.typeAsciiPhrase(ime, row[2] + " ");
            System.out.println((phrases.contains(line) ? line : "stress-" + line) + "\t" + ime.conn.buf.toString().stripTrailing());
        }
        for (String line : Files.readAllLines(Paths.get(args[0]))) {
            String[] row = line.split("\t");
            if (!java.util.Arrays.asList(args[1].split(",")).contains(row[0])) continue;
            String[] words = row[3].split(" ");
            for (int i=1;i<words.length;i++) {
                String prev = words[i-1], prev2 = i>1? words[i-2]:"";
                var guesses=ime.decoder.predictNextWords(prev2,prev,false);
                boolean hit=guesses.stream().anyMatch(words[i]::equalsIgnoreCase);
                System.out.println("HUD\t"+prev2+"\t"+prev+"\t"+words[i]+"\t"
                    + String.join(" | ", guesses)+"\t"+(hit?1:0));
            }
        }
    }
}
