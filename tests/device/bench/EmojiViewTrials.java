package com.zinwa.p26touch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import java.util.Arrays;

/** Detached production view with a local listener. No window, screen capture or system input. */
public final class EmojiViewTrials implements HudCandidateView.ActionListener {
    private final HudCandidateView hud;
    private final EmojiCatalog entries;
    private final float dp;
    private final int width;
    private int checks;
    private String text="";
    private int choice=-1;
    private boolean symbols;

    public EmojiViewTrials(Context c) throws Exception {
        dp=c.getResources().getDisplayMetrics().density;
        width=Math.round(554*dp);
        Prefs.setDigitBarMode(c, Prefs.DIGIT_BAR_TACTILE);
        Prefs.setHideSysImeBar(c,true);
        Prefs.setRibbonLayout(c, RibbonLayout.SYMBOLS);
        hud=new HudCandidateView(c,this);
        hud.setImeNavFrameHidden(true);
        // No attached window to handle View.post. Exercise a warm palette
        // loaded from the exact assets and system font of this test APK.
        EmojiPanel panel=new EmojiPanel(hud,this,dp);
        Paint glyph=new Paint(Paint.ANTI_ALIAS_FLAG);
        java.lang.reflect.Field catalog=EmojiPanel.class.getDeclaredField("catalog");
        catalog.setAccessible(true);
        entries=new EmojiCatalog(c.getAssets().open("emoji.txt"),glyph::hasGlyph);
        catalog.set(panel,entries);
        java.lang.reflect.Field picker=HudCandidateView.class.getDeclaredField("emojiPanel");
        picker.setAccessible(true);
        picker.set(hud,panel);
        hud.setCandidates(Arrays.asList("Salut","Bonjour","Merci"));
    }

    private void measure() {
        hud.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        hud.layout(0,0,width,hud.getMeasuredHeight());
    }
    private void check(boolean value, String test) {
        if(!value)throw new AssertionError(test);
        checks++;
    }
    private void event(int action, float x, float y, long time, int delay) {
        MotionEvent e=MotionEvent.obtain(time,time+delay,action,x*dp,y*dp,0);
        e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        try { hud.onTouchEvent(e); } finally { e.recycle(); }
    }
    private void tap(float x,float y,int ms) {
        long t=SystemClock.uptimeMillis();
        event(MotionEvent.ACTION_DOWN,x,y,t,0);
        event(MotionEvent.ACTION_UP,x,y,t,ms);
        measure();
    }
    private void tap(float x,float y) { tap(x,y,45); }
    private Bitmap frame() {
        Bitmap image=Bitmap.createBitmap(width,hud.getHeight(),Bitmap.Config.ARGB_8888);
        hud.draw(new Canvas(image));
        return image;
    }
    private void draw() {
        Bitmap image=frame();
        check(image.getPixel(width/2,hud.getHeight()/2)!=0,"painted view");
        image.recycle();
    }

    private void swipe(float x, float end, float dy, boolean cancel) {
        long start=SystemClock.uptimeMillis();
        event(MotionEvent.ACTION_DOWN,x,62,start,0);
        event(MotionEvent.ACTION_MOVE,(x+end)/2,62+dy/2,start,46);
        event(cancel ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP,end,62+dy,start,102);
        if(!text.isEmpty()) throw new AssertionError("Swipe inserted "+text);
    }

    private void expectFirst(String expected) {
        tap(27,61);
        if(!text.equals(expected)) throw new AssertionError("Expected "+expected+", got "+text);
        text="";
    }

    private int scrollTrials() {
        hud.setEmojiPolicy(true,false);
        tap(479,23);
        text="";
        java.util.List<String> first=new java.util.ArrayList<>();
        first.add(entries.home("").get(0)[0]);
        for(int tab=1;tab<EmojiCatalog.TABS.length;tab++) {
            java.util.List<String[]> rows=entries.category(tab);
            for(int i=0;i<rows.size();i+=30) first.add(rows.get(i)[0]);
        }
        swipe(108,410,0,false); // first-page edge
        swipe(290,270,0,false); // horizontal drag below the page threshold
        swipe(290,285,73,false); // vertical drag
        swipe(400,110,0,true); // interrupted by Android
        expectFirst(first.get(0));
        // A drag starting near a cell boundary must track the finger before UP.
        Bitmap still=frame();
        long t=SystemClock.uptimeMillis();
        event(MotionEvent.ACTION_DOWN,389,62,t,0);
        event(MotionEvent.ACTION_MOVE,386,62,t,12);
        event(MotionEvent.ACTION_MOVE,240,62,t,72);
        Bitmap moving=frame();
        check(!moving.sameAs(still),"live horizontal motion");
        moving.recycle();
        event(MotionEvent.ACTION_MOVE,389,62,t,111);
        event(MotionEvent.ACTION_UP,389,62,t,142);
        Bitmap back=frame();
        check(back.sameAs(still) && text.isEmpty(),"return to origin");
        back.recycle();
        still.recycle();
        for(int i=1;i<first.size();i++) {
            swipe(407,130,6,false);
            expectFirst(first.get(i));
        }
        swipe(407,130,0,false);
        expectFirst(first.get(first.size()-1));
        for(int i=first.size()-2;i>=0;i--) {
            swipe(130,407,-7,false);
            expectFirst(first.get(i));
        }
        tap(305,191); expectFirst(first.get(1));
        tap(138,191); expectFirst(first.get(0));
        hud.closeEmoji();
        return 2*(first.size()-1);
    }

    // Visit every displayed page and tone via the same contact path as a tap.
    // Keep the synthetic editor separate from the keyboard's personal history.
    private int allPages() {
        int picked=0;
        hud.setEmojiPolicy(true,false);
        tap(479,23);
        for (int group=1;group<EmojiCatalog.TABS.length;group++) {
            tap((group+.5f)*55.4f,20);
            int row=0;
            for (String[] family:entries.category(group)) {
                if (row!=0 && row%30==0) tap(305,191);
                float x=(row%10+.5f)*55.4f, y=61+(row%30/10)*43;
                for(int v=0;v<family.length;v++) {
                    text="";
                    if(v==0) tap(x,y);
                    else {
                        tap(x,y,420);
                        tap((v%10+.5f)*55.4f,61+(v/10)*43);
                    }
                    if(!text.equals(family[v]))
                        throw new AssertionError("Wrong selection in group "+group+" row "+row+" variant "+v);
                    picked++;
                }
                row++;
            }
        }
        hud.closeEmoji();
        return picked;
    }

    private boolean hasTools() {
        try {Class.forName("com.zinwa.p26touch.TypingExtras");return true;}
        catch(ClassNotFoundException old){return false;}
    }
    private String tools;
    public void onOpenTools(String hint) { tools=hint; }
    private void toolsTrial() {
        hud.hint("🙏");
        tap(479,23,android.view.ViewConfiguration.getLongPressTimeout()+1);
        check("🙏".equals(tools) && !hud.isEmojiMode(),"hold emoji opens tools");
        tools=null;
        long t=SystemClock.uptimeMillis();
        event(MotionEvent.ACTION_DOWN,479,23,t,0);
        event(MotionEvent.ACTION_MOVE,239,23,t,400);
        event(MotionEvent.ACTION_UP,239,23,t,1500);
        check(tools==null && !hud.isEmojiMode(),"no tools after drag");
        hud.hint(null);
        Context c=hud.getContext();
        int strip=hud.getHeight()-Math.round(48*dp);
        for(int i=0;i<3;i++) {
            int height=new int[]{44,62,48}[i];
            Prefs.optionSave(c,"row",height);
            Prefs.optionSave(c,"theme",(i+1)%3);
            Prefs.optionSave(c,"typeSize",new int[]{13,20,15}[i]);
            hud.applyUiPrefs(Prefs.DIGIT_BAR_TACTILE,true);
            measure();
            check(hud.getHeight()==Math.round(height*dp)+strip,"custom row");
            draw();
        }
    }

    public String run(int supported) {
        hud.setEmojiPolicy(true,true);
        measure();
        int initial=hud.getHeight();
        if (hasTools()) toolsTrial();
        draw();
        for(int i=0;i<3;i++) {
            tap(115+135*i,23);
            check(choice==i,"candidate "+i);
        }
        tap(530,23); check(symbols,"symbols still reachable");
        long t=SystemClock.uptimeMillis();
        event(MotionEvent.ACTION_DOWN,479,23,t,0);
        event(MotionEvent.ACTION_CANCEL,479,23,t,35);
        event(MotionEvent.ACTION_UP,479,23,t,45);
        check(!hud.isEmojiMode(),"cancel");
        tap(479,23);
        check(hud.isEmojiMode() && hud.getHeight()==Math.round(214*dp),"open");
        draw();
        tap(139,20); tap(27,61,420); draw();
        check(text.isEmpty(),"hold");
        tap(194,61); check(text.equals("👋🏽"),"skin tone");
        tap(55,191); check(!hud.isEmojiMode() && hud.getHeight()==initial,"close");
        tap(479,23); tap(27,61);
        check(text.equals("👋🏽👋🏽"),"recent tone");
        hud.setEmojiPolicy(true,false);
        tap(479,23); tap(27,61);
        check(text.endsWith("😂"),"private history hidden");
        tap(83,20); tap(27,61);
        check(text.endsWith("😀"),"smileys");
        tap(305,191); tap(27,61);
        check(!text.endsWith("😀"),"next page");
        tap(138,191); tap(27,61);
        check(text.endsWith("😀"),"previous page");
        hud.closeEmoji();
        hud.setEmojiPolicy(true,true);
        tap(479,23); tap(27,61);
        check(text.endsWith("👋🏽"),"private history unchanged");
        tap(53,191);
        hud.setEmojiPolicy(false,false);
        tap(479,23); check(!hud.isEmojiMode(),"hidden in restricted editor");
        int transitions=scrollTrials();
        int picked=allPages();
        if (picked!=supported) throw new AssertionError("Selected "+picked+" of "+supported);
        hud.setScriptState(true,CjkEngine.SCRIPT_ZH);
        for(int mode=0;mode<=2;mode++) {
            hud.setDigitBarMode(mode);
            measure();
            draw();
            tap(479,23);
            check(hud.isEmojiMode(),"emoji mode "+mode);
            hud.resetContact();
            check(!hud.isEmojiMode(),"reset "+mode);
        }
        return "EMOJI_VIEW_OK "+checks+" selected="+picked+" transitions="+transitions+"\n";
    }

    public boolean onInsertEmoji(String s) { text+=s; return true; }
    public void onPickPrediction(int col,String word) { choice=col; }
    public void onToggleSymbols() { symbols=true; }
    public void onToggleShift() {}
    public void onHoldShift() {}
    public void onShowImePicker() {}
    public void onPasteClipboard(String s) {}
    public void onEmojiBackspace() {}
    public void onInsertSymbol(String s) {}
}
