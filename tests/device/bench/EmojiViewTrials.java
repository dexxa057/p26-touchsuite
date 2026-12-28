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
    private void draw() {
        Bitmap image=Bitmap.createBitmap(width,hud.getHeight(),Bitmap.Config.ARGB_8888);
        hud.draw(new Canvas(image));
        check(image.getPixel(width/2,hud.getHeight()/2)!=0,"painted view");
        image.recycle();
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

    public String run(int supported) {
        hud.setEmojiPolicy(true,true);
        measure();
        int initial=hud.getHeight();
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
        return "EMOJI_VIEW_OK "+checks+" selected="+picked+"\n";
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
