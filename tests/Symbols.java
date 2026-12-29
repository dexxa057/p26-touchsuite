package com.zinwa.p26touch;

import android.os.SystemClock;
import android.text.InputType;
import android.view.KeyEvent;
import java.util.HashSet;

public final class Symbols extends Editing {
    static final long[] times = new long[64];
    static KeyEvent event(int scan, int repeat, int delay) {
        SystemClock.nowMs += delay;
        KeyEvent e = new KeyEvent(scan, repeat);
        e.downTime = times[scan];
        return e;
    }
    static void down(int scan) {
        times[scan] = SystemClock.nowMs + 50;
        ime.onKeyDown(KeyEvent.KEYCODE_A, event(scan,0,50));
    }
    static void up(int scan,int ms) { ime.onKeyUp(KeyEvent.KEYCODE_A, event(scan,0,ms)); }
    static void press(int scan,int ms) { down(scan); up(scan,ms); }

    static void holds() {
        start("x");
        press(30,349); expect("Xa");
        press(30,350); expect("XaA");
        down(31);
        ime.onKeyDown(KeyEvent.KEYCODE_A,event(31,1,420));
        ime.onKeyDown(KeyEvent.KEYCODE_A,event(31,2,70));
        up(31,20); expect("XaAS");
        down(30); press(31,40);
        ime.onKeyDown(KeyEvent.KEYCODE_A,event(30,1,440));
        up(30,30); expect("XaASas");
        down(30); down(30); up(30,10); up(30,500); expect("XaASasaa");
        start("x"); down(30);
        ime.conn.setSelection(1,1); ime.onUpdateSelection(2,2,1,1,-1,-1);
        up(30,460); expect("Xa");
        start("x"); down(30); ime.conn.reset("Xb"); up(30,450); expect("Xb");
        start("x"); down(30); KeyEvent cancel=event(30,0,500); cancel.canceled=true;
        ime.onKeyUp(KeyEvent.KEYCODE_A,cancel); expect("Xa");
        start("x"); down(30); KeyEvent other=event(30,0,400); other.device=2;
        ime.onKeyUp(KeyEvent.KEYCODE_A,other); expect("Xa");
        up(30,30); expect("XA");
        start("x"); down(30); SystemClock.nowMs+=100; start("xa"); up(30,500); expect("Xa");
        start("x"); ime.onToggleShift(); press(30,28); press(30,27); expect("XAa");
        ime.onToggleShift(); ime.onToggleShift(); type("ok"); expect("XAaOK");
        ime.onToggleShift(); type("ok"); expect("XAaOKok");
        ime.onHoldShift(); type("ok"); ime.onHoldShift(); type("go"); expect("XAaOKokOKgo");
        start(""); ime.onToggleShift(); press(30,20); expect("a");
        info.inputType=InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        start(""); press(30,500); expect("a"); ime.onToggleShift(); press(30,45); expect("aA");
        info.inputType=InputType.TYPE_CLASS_NUMBER;
        start(""); press(16,30); press(25,30); expect("10");
        info.inputType=InputType.TYPE_CLASS_TEXT;
    }

    static void alphabet() {
        int count=0;
        for(int layout=0;layout<3;layout++) for(boolean swap:new boolean[]{false,true}) {
            Prefs.layout=layout; Prefs.swapYz=swap;
            PassportLayout.KeySpec[] keys=PassportLayout.buildKeys(layout);
            for(int scan=1; scan<60; scan++) {
                int pos=PassportLayout.posForScanCode(scan,swap);
                if(pos<0 || !Character.isLetter(keys[pos].letter)) continue;
                start(""); ime.onToggleShift();
                press(scan,45); press(scan,390);
                char base=keys[pos].letter;
                expect(""+base+Character.toUpperCase(base));
                count++;
            }
        }
        check(count==156,"26 letters across six mappings");
        Prefs.layout=0; Prefs.swapYz=true;
        System.setProperty("mask","4");
        try {
            start("x"); press(23,50); press(23,410); expect("Xiİ");
        } finally { System.setProperty("mask","1"); }
        System.out.println("ALPHABET_OK pairs="+count+" Turkish i/İ");
    }

    static void pages() {
        HashSet<Character> characters=new HashSet<>();
        int count=0;
        for(int layout=0;layout<3;layout++) for(boolean swap:new boolean[]{false,true}) {
            Prefs.layout=layout; Prefs.swapYz=swap;
            PassportLayout.KeySpec[] keys=PassportLayout.buildKeys(layout);
            for(int page=0;page<SymbolPalette.TABS.length;page++) {
                start("x"); ime.onToggleSymbols();
                ime.hudView.setSymbolPage(page);
                StringBuilder expected=new StringBuilder("X");
                for(int pos=0; pos<29; pos++) {
                    if(keys[pos].letter<'a'|| keys[pos].letter>'z') continue;
                    char glyph=SymbolPalette.symbol(page,pos,false);
                    characters.add(glyph);
                    check(SymbolPalette.position(0,KeyEvent.KEYCODE_A+keys[pos].letter-'a',layout,swap)==pos,"fallback");
                    if(page==SymbolPalette.NUMBERS) check(glyph==keys[pos].symChar, "Fn mismatch");
                    int scan=1;
                    while(scan<60 && PassportLayout.posForScanCode(scan,swap)!=pos) scan++;
                    check(scan<60,"physical position");
                    check(SymbolPalette.position(scan,0,layout,swap)==pos, "scan position");
                    press(scan,500); expected.append(glyph); expect(expected.toString());
                    count++;
                }
                ime.onToggleSymbols(); check(!ime.hudView.isSymbolsMode(),"exit");
            }
        }
        for(char c=33; c<=126; c++) {
            if (!Character.isLetter(c)) check(characters.contains(c), "ASCII missing "+c);
        }
        check(SymbolPalette.cell(2,4)==24 && SymbolPalette.cell(2,5)==24 &&
                SymbolPalette.cell(2,6)==25 && SymbolPalette.cell(2,9)==28,"space geometry");
        Prefs.layout=0; Prefs.swapYz=true;
        start("x"); ime.onToggleSymbols(); press(20,35); press(44,55); expect("X{}");
        ime.hudView.setSymbolPage(SymbolPalette.ACCENTS);
        ime.onToggleShift(); press(16,45); press(16,45); expect("X{}Éé");
        ime.onInsertSymbol(" "); check(!ime.hudView.isSymbolsMode(),"space exits");
        Prefs.autoCorrect=true;
        start("bonjout"); ime.onToggleSymbols(); ime.hudView.setSymbolPage(SymbolPalette.CODE);
        ime.onInsertSymbol(";"); expect("Bonjout;");
        check(SymbolPalette.symbol(SymbolPalette.ACCENTS,18,true)=='ẞ',"sharp s");
        check(SymbolPalette.symbol(SymbolPalette.ACCENTS,8,true)=='Œ',"ligature");
        check(SymbolPalette.symbol(SymbolPalette.LATIN,12,true)=='I',"dotless i");
        check(SymbolPalette.symbol(SymbolPalette.LATIN,13,true)=='İ',"dotted i");
        System.out.println("SYMBOLS_OK mapped="+count+" distinct="+characters.size()+" ASCII=32/32");
    }
    static void ribbons() {
        check(RibbonLayout.from(null)==RibbonLayout.CLASSIC,"existing installs");
        check(RibbonLayout.from("unknown")==RibbonLayout.CLASSIC,"unknown setting");
        for (RibbonLayout row : RibbonLayout.values()) {
            check(RibbonLayout.from(row.name())==row,"saved layout");
            for (boolean held : new boolean[]{false,true}) {
                String expected = row==RibbonLayout.CLASSIC && held ? "@#€%&-+()/"
                        : (row==RibbonLayout.SYMBOLS) != held ? "@.-_!$*:/?" : "1234567890";
                check(expected.equals(held ? row.hold : row.tap),"ribbon labels");
                start("");
                for (int i=0; i<10; i++) {
                    ime.onInsertSymbol(row.key(i,held));
                    expect(expected.substring(0,i+1));
                }
            }
        }
        System.out.println("RIBBONS_OK 3 layouts, 60 taps and holds");
    }

    static void emojis() throws Exception {
        EmojiCatalog catalog = new EmojiCatalog(new java.io.FileInputStream("android/assets/emoji.txt"), s -> true);
        HashSet<String> all = new HashSet<>();
        for (int i=1;i<EmojiCatalog.TABS.length;i++) {
            check(!catalog.category(i).isEmpty(), "empty emoji group");
            for (String[] row:catalog.category(i)) {
                check(row.length>0 && row.length<=EmojiCatalog.PAGE, "tone menu");
                for (String form:row) check(all.add(form), "duplicate emoji");
            }
        }
        check(all.size()==3944, "incomplete catalogue");
        check(catalog.firstPage(0)==0 && catalog.tabForPage(0)==0 && catalog.pageCount()==69,
                "recents followed by the complete catalogue");
        int page=1;
        for (int tab=1;tab<EmojiCatalog.TABS.length;tab++) {
            check(catalog.firstPage(tab)==page,"tab jumps to first page");
            java.util.List<String[]> rows=catalog.category(tab);
            for(int start=0; start<rows.size(); start+=EmojiCatalog.PAGE) {
                check(catalog.tabForPage(page)==tab,"page highlights its own category");
                check(catalog.page(page).equals(rows.subList(start,Math.min(start+EmojiCatalog.PAGE,rows.size()))),
                        "no duplicate or missing emoji at a page boundary");
                page++;
            }
        }
        check(page==catalog.pageCount(), "no trailing empty page");
        String recents = "";
        for (String form:EmojiCatalog.COMMON) recents=catalog.remember(recents,form);
        recents=catalog.remember(recents,"👍🏾");
        check(catalog.home(recents).get(0)[0].equals("👍🏾"),"preferred tone");
        check(catalog.home(recents).size()==30 && recents.split(" ").length==30,"bounded recents");
        check(catalog.remember(recents,"plain").equals(recents),"only known emoji");
        EmojiCatalog limited = new EmojiCatalog(new java.io.FileInputStream("android/assets/emoji.txt"),
                s -> s.equals("👍🏽") || s.equals("😂"));
        check(limited.category(2).size()==1 && limited.category(2).get(0)[0].equals("👍🏽"),"glyph check");
        EmojiCatalog sparse = new EmojiCatalog(new java.io.FileInputStream("android/assets/emoji.txt"),
                s -> s.equals("👋") || s.equals("🏁"));
        check(sparse.pageCount()==3 && sparse.firstPage(1)==-1 && sparse.tabForPage(1)==2
                && sparse.tabForPage(2)==9 && sparse.firstPage(9)==2,"skip unsupported categories");
        info.inputType=InputType.TYPE_CLASS_TEXT;
        info.imeOptions=android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        start("x");
        check(ime.hudView.emojiAllowed && !ime.hudView.rememberEmoji,"private editor");
        for(String s:new String[]{"😊","❤️","👍🏾","🇫🇷","👩🏿‍💻","👨‍👩‍👧‍👦","1️⃣","🏳️‍🌈"}) {
            check(ime.onInsertEmoji(s),"insert");
            expect("X"+s);
            ime.onEmojiBackspace(); expect("X");
            ime.onInsertEmoji(s); back(); expect("X");
            ime.onInsertEmoji(s); ime.onWordDeleteStep(-1); expect("X");
            ime.onWordDeleteStep(1); expect("X"+s);
            ime.onEmojiBackspace(); expect("X");
        }
        ime.onInsertEmoji("😂"); ime.onInsertEmoji("❤️"); expect("X😂❤️");
        ime.conn.setSelection(1,3); ime.onInsertEmoji("😊"); expect("X😊❤️");
        ime.conn.setSelection(1,3); ime.onEmojiBackspace(); expect("X❤️");
        for (int field : new int[]{InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
                InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI}) {
            info.inputType=field;
            start("");
            check(!ime.hudView.emojiAllowed && !ime.onInsertEmoji("😀"), "restricted field");
            expect("");
        }
        info.inputType=InputType.TYPE_CLASS_TEXT;
        info.imeOptions=0;
        System.out.println("EMOJI_OK 3944 sequences, recents, glyphs, privacy, insertion, selection and deletion");
    }

    public static void main(String[] args) throws Exception {
        Prefs.learn=false;
        info.initialSelStart=info.initialSelEnd=0;
        info.inputType=InputType.TYPE_CLASS_TEXT;
        ime=new P26InputMethodService();
        for(int i=0;i<2000&&!ime.decoder.isReady();i++) Thread.sleep(10);
        check(ime.decoder.isReady(),"decoder");
        holds(); alphabet(); pages(); ribbons(); emojis();
    }
}
