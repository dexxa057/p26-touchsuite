package local.p26.validation;

import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowInsets;

/** Mixed display / physical input, exclusively in the disposable, non-learning editor. */
final class ContactTrials {
    private final Run run;
    private final UiAutomation automation;
    private int width, height, imeHeight;
    private int lettersHeight;
    private float dp;
    private int checked;
    private final boolean observe;
    private final String tapKeys, holdKeys;

    ContactTrials(Run run, boolean observe) {
        this.run=run;
        this.observe=observe;
        switch (run.params.getString("ribbon","classic")) {
            case "classic": tapKeys="1234567890"; holdKeys="@#€%&-+()/"; break;
            case "digits": tapKeys="1234567890"; holdKeys="@.-_!$*:/?"; break;
            case "symbols": tapKeys="@.-_!$*:/?"; holdKeys="1234567890"; break;
            default: throw new IllegalArgumentException("Unknown ribbon layout");
        }
        automation=run.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
    }

    private void geometry() {
        // restartInput can temporarily hide the IME insets. Wait for a real
        // frame, keeping assertion failures on the instrumentation thread.
        long until=SystemClock.uptimeMillis()+1200;
        String[] error={"Keyboard not visible"};
        do {
            run.runOnMainSync(()->readGeometry(error));
            if(error[0]==null)return;
            if(!"Keyboard not visible".equals(error[0]))break;
            SystemClock.sleep(16);
        } while(SystemClock.uptimeMillis()<until);
        throw new AssertionError(error[0]);
    }

    private void readGeometry(String[] error) {
        Field f=run.f;
        if(!f.hasWindowFocus() || !f.box.isFocused()){error[0]="Focus lost";return;}
        WindowInsets insets=f.box.getRootWindowInsets();
        if(insets==null || !insets.isVisible(WindowInsets.Type.ime()))return;
        Rect bounds=f.getWindowManager().getCurrentWindowMetrics().getBounds();
        width=bounds.width();
        height=bounds.height();
        imeHeight=insets.getInsets(WindowInsets.Type.ime()).bottom;
        dp=f.getResources().getDisplayMetrics().density;
        if(bounds.left!=0 || bounds.top!=0 || imeHeight<74*dp || width!=1440 || height!=1440)
            error[0]="Unexpected window "+bounds+" imeHeight="+imeHeight;
        else error[0]=null;
    }

    private void reset(String prefix) {
        run.runOnMainSync(()->{
            run.f.box.setText("");
            run.f.box.setSelection(0);
            run.f.imm.restartInput(run.f.box);
        });
        SystemClock.sleep(210);
        geometry();
        type(prefix);
    }

    private void type(String text) {
        for(char key:text.toCharArray()) run.press(key);
    }

    private void check(String label,String expected) {
        SystemClock.sleep(145);
        run.read();
        if(!run.f.hasWindowFocus())throw new AssertionError("Lost focus");
        run.log("CONTACT "+label+" actual=["+run.result+"] expected=["+expected+"]");
        if(!observe && !expected.equals(run.result))throw new AssertionError(label);
        checked++;
    }

    private void send(long start,int action,float x,float y) {
        if(!run.f.hasWindowFocus() || !run.f.box.isFocused() || y<=height-imeHeight || y>=height)
            throw new AssertionError("Outside test editor or IME");
        MotionEvent e=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x,y,0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try {
            if(!automation.injectInputEvent(e,false))throw new AssertionError("Touch injection failed");
        } finally { e.recycle(); }
    }

    // Target the printed digit, including for holds longer than Android's 400 ms.
    private float ribbon() { return height-imeHeight+63*dp; }

    private int lettersContent(int measured) {
        int choices=Math.round(48*dp);
        int edge=choices+Math.round(54*dp);
        return measured==edge ? edge : choices+Math.round(30*dp);
    }

    private void checkRibbonHeight() {
        int content=lettersContent(imeHeight);
        int dock=imeHeight-content;
        run.log("RIBBON height="+imeHeight+" content="+content+" dock="+dock);
        if(dock<0 || (dock>0 && dock<Math.round(34*dp)))
            throw new AssertionError("Unexpected bottom inset "+dock);
        String layout=run.params.getString("dock","auto");
        if(("compact".equals(layout) && (dock!=0 || imeHeight!=Math.round(48*dp)+Math.round(54*dp)))
                || ("visible".equals(layout) && dock==0))
            throw new AssertionError("Expected "+layout+" bottom controls, dock="+dock);
    }

    private void contact(float y,int col,int ms,String overlap,boolean cancel) {
        contact(y,col,ms,overlap,cancel,62);
    }

    private void contact(float y,int col,int ms,String overlap,boolean cancel,int overlapAt) {
        float x=width*(col+.5f)/10;
        long start=SystemClock.uptimeMillis();
        send(start,MotionEvent.ACTION_DOWN,x,y);
        try {
            if(!overlap.isEmpty()) {
                SystemClock.sleep(overlapAt);
                type(overlap);
            }
            SystemClock.sleep(Math.max(0,ms-(SystemClock.uptimeMillis()-start)));
        } finally {send(start,cancel?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP,x,y);}
        SystemClock.sleep(70);
    }

    private void drag(float toX,float toY) {
        long start=SystemClock.uptimeMillis();
        float x=width*.55f, y=ribbon();
        send(start,MotionEvent.ACTION_DOWN,x,y);
        try {
            SystemClock.sleep(50);
            send(start,MotionEvent.ACTION_MOVE,toX,toY);
            SystemClock.sleep(100);
            send(start,MotionEvent.ACTION_MOVE,x,y);
            SystemClock.sleep(170);
        } finally {send(start,MotionEvent.ACTION_UP,x,y);}
    }

    private void tap(float x, float yDp, int ms) {
        float y=height-imeHeight+yDp*dp;
        long start=SystemClock.uptimeMillis();
        send(start,MotionEvent.ACTION_DOWN,x,y);
        SystemClock.sleep(ms);
        send(start,MotionEvent.ACTION_UP,x,y);
        SystemClock.sleep(85);
    }

    private void resize(boolean symbols) {
        SystemClock.sleep(290);
        geometry();
        int expected=lettersHeight;
        if(symbols)expected+=Math.round(159*dp)-lettersContent(lettersHeight);
        if(imeHeight!=expected)throw new AssertionError("Wrong IME height "+imeHeight+" expected "+expected);
    }

    private void key(int row,int col) { tap(width*(col+.5f)/10,36+(row+.5f)*41,45); }
    private void page(int tab) { tap(width*(tab+.5f)/8,18,45); }
    private void shift(int ms) { tap(25*dp,24,ms); }

    private void sendA(long start,int action,int repeat) {
        if(!run.f.hasWindowFocus() || !run.f.box.isFocused())throw new AssertionError("Focus lost");
        run.sendKeySync(new KeyEvent(start,SystemClock.uptimeMillis(),action,KeyEvent.KEYCODE_A,
                repeat,0,run.device,30,0,InputDevice.SOURCE_KEYBOARD));
    }

    private void holdA(String scenario) {
        long start=SystemClock.uptimeMillis();
        sendA(start,KeyEvent.ACTION_DOWN,0);
        try {
            SystemClock.sleep(95);
            if("overlap".equals(scenario)) run.press('s');
            if("move".equals(scenario)) run.runOnMainSync(()->run.f.box.setSelection(1));
            SystemClock.sleep(300);
            if("repeat".equals(scenario)) {
                sendA(start,KeyEvent.ACTION_DOWN,1);
                SystemClock.sleep(75);
                sendA(start,KeyEvent.ACTION_DOWN,2);
            }
        } finally { sendA(start,KeyEvent.ACTION_UP,0); }
        SystemClock.sleep(70);
    }

    // Optional visual check. Only export the IME region while our test editor is focused.
    private void sample(String name) {
        if(!run.params.containsKey("samples"))return;
        geometry();
        android.graphics.Bitmap screen=automation.takeScreenshot();
        geometry();
        if(screen==null || screen.getHeight()!=height || screen.getWidth()!=width)
            throw new AssertionError("Cannot sample keyboard");
        android.graphics.Bitmap crop=android.graphics.Bitmap.createBitmap(screen,0,height-imeHeight,width,imeHeight);
        java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();
        crop.compress(android.graphics.Bitmap.CompressFormat.PNG,100,data);
        crop.recycle();
        screen.recycle();
        String s=android.util.Base64.encodeToString(data.toByteArray(),android.util.Base64.NO_WRAP);
        for(int i=0;i<s.length();i+=4096)run.log("SAMPLE "+name+" "+s.substring(i,Math.min(i+4096,s.length())));
    }

    void symbols() {
        reset("xa");
        lettersHeight=imeHeight;
        checkRibbonHeight();
        check("tap","Xa");
        sample("letters");
        holdA("release"); check("hold","XaA");
        holdA("repeat"); check("repeat-once","XaAA");
        holdA("overlap"); check("overlap","XaAAas");
        reset("x"); holdA("move"); check("moved","Xa");
        reset("x");
        shift(45); type("ab"); check("shift","XAb");
        shift(45); shift(45); type("ok"); check("lock","XAbOK");
        shift(45); type("ok"); check("unlock","XAbOKok");
        shift(405); type("ab"); check("hold-shift","XAbOKokAB");
        shift(45); type("ab"); check("unlock-hold","XAbOKokABab");
        reset("x");
        tap(width-25*dp,24,45); resize(true);
        sample("palette");
        type("tz"); check("braces-physical","X{}");
        key(0,4); key(0,5); check("braces-touch","X{}{}");
        page(2); key(0,8); key(0,9); key(1,7);
        String text="X{}{}\\|\u0060";
        check("code",text);
        page(5); key(1,9); key(0,0); type("q"); check("accents",text+="Éé");
        page(1); type("qp"); check("digits",text+="10");
        page(3); key(0,2); key(1,6); check("math",text+="£≥");
        page(4); key(0,0); key(0,1); check("type",text+="«»");
        page(6); key(0,6); check("latin",text+="ñ");
        page(7); key(1,2); key(1,3); check("cjk",text+="【】");
        key(2,9); resize(false); type("s"); check("abc",text+"s");
        reset("x"); tap(width-25*dp,24,45); resize(true);
        key(0,4); key(2,5); resize(false); type("x"); check("space","X{ x");
        reset("bonjout"); tap(width-25*dp,24,45); resize(true);
        page(2); key(2,8); check("code-literal","Bonjout;");
        run.log("SYMBOL_TRIALS_OK "+checked);
    }

    void execute() {
        reset("je");
        run.log("GEOMETRY width="+width+" height="+height+" density="+dp+" IME="+imeHeight);
        float edge=height-15*dp;
        contact(edge,5,345," ",false);
        type("fais");
        contact(edge,5,345," ",false);
        type("juste untest ");
        check("edge-and-missing-space","Je fais juste un test ");
        reset("je fais juste untest ");
        check("missing-space","Je fais juste un test ");
        reset("je fais juste un test ");
        check("clean","Je fais juste un test ");
        if(observe)return;
        checkRibbonHeight();
        reset("je");
        SystemClock.sleep(310);
        contact(ribbon(),5,365," ",false);
        type("fais");
        contact(ribbon(),5,345," ",false);
        type("juste un ");
        type("test ");
        check("overlapping-long-press","Je fais juste un test ");
        reset("je");
        SystemClock.sleep(320);
        contact(ribbon(),7,130,"u",false);
        check("overlapping-short-press","Jeu");
        reset("je ");
        contact(ribbon(),5,345,"",false);
        check("after-space-brush","Je ");
        reset("je ");
        contact(ribbon(),5,100,"",true);
        check("cancel","Je ");
        reset("je");
        SystemClock.sleep(310);
        contact(ribbon(),5,465," ",false,340);
        check("key-after-hold-threshold","Je ");
        reset("");
        contact(ribbon(),5,400,"",true);
        check("cancel-after-hold","");
        drag(width*.65f,ribbon());
        check("other-digit-and-back","");
        drag(width*.55f,height-imeHeight+23*dp);
        check("other-row-and-back","");
        // Visit the actual bottom edge and return to the same button.
        drag(width*.55f,height-1);
        check("bottom-edge-and-back","");
        reset("");
        SystemClock.sleep(410);
        contact(ribbon(),5,80,"",false);
        check("intentional-tap",tapKeys.substring(5,6));
        contact(ribbon(),5,410,"",false);
        check("intentional-hold",tapKeys.substring(5,6)+holdKeys.charAt(5));
        reset("je fais juste untest ");
        type("<");
        check("undo","Je fais juste untest");
        type(" ");
        check("refused","Je fais juste untest ");
        reset("plusieurs unites ");
        check("actual-plural","Plusieurs unités ");
        run.log("CONTACTS_OK "+checked);
    }

    private void emojiHeight(boolean open) {
        SystemClock.sleep(300);
        geometry();
        int expected = lettersHeight;
        if (open) expected += Math.round(214*dp)-lettersContent(lettersHeight);
        if (imeHeight != expected) throw new AssertionError("Emoji height "+imeHeight+", expected "+expected);
    }

    private void emojiSwipe(float from, float to, boolean cancel, String capture) {
        long start=SystemClock.uptimeMillis();
        float y=height-imeHeight+66*dp;
        send(start,MotionEvent.ACTION_DOWN,width*from,y);
        try {
            for(int i=1;i<=5;i++) {
                SystemClock.sleep(28);
                send(start,MotionEvent.ACTION_MOVE,width*(from+(to-from)*i/5f),y);
            }
            if(capture!=null && run.params.containsKey("samples")) {
                SystemClock.sleep(95);
                sample(capture);
            }
        } finally {
            send(start,cancel ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP,width*to,y);
        }
        SystemClock.sleep(220);
    }

    private void firstEmoji(String label, String emoji) {
        tap(width*.05f,61,55);
        check(label,"Xa"+emoji);
        tap(width*.90f,191,55);
    }

    private void emojiPaging() {
        emojiSwipe(.25f,.75f,false,null);
        firstEmoji("left-edge","😂");
        emojiSwipe(.75f,.25f,false,"emoji-slide");
        check("advance-without-inserting","Xa");
        firstEmoji("recents-to-smileys","😀");
        emojiSwipe(.75f,.25f,false,null);
        firstEmoji("smileys-second-page","🤭");
        emojiSwipe(.25f,.75f,false,null);
        firstEmoji("smileys-back","😀");
        emojiSwipe(.25f,.75f,false,null);
        firstEmoji("smileys-to-recents","😂");
        emojiSwipe(.75f,.71f,false,null);
        firstEmoji("short-drag","😂");
        emojiSwipe(.75f,.25f,true,null);
        firstEmoji("cancelled-drag","😂");
        tap(width*.55f,191,55);
        firstEmoji("next-from-recents","😀");
        tap(width*.25f,191,55);
        firstEmoji("previous-to-recents","😂");
        tap(width*.25f,20,55);
        emojiSwipe(.25f,.75f,false,null);
        firstEmoji("people-to-last-smileys","🩵");
        emojiSwipe(.75f,.25f,false,null);
        firstEmoji("last-smileys-to-people","👋");
        tap(width*.05f,20,55);
        check("return-to-recents","Xa");
    }

    private boolean toolsVisible() {
        android.view.accessibility.AccessibilityNodeInfo node=automation.getRootInActiveWindow();
        return node!=null && "com.zinwa.p26touch".contentEquals(String.valueOf(node.getPackageName()))
                && !node.findAccessibilityNodeInfosByText("🎙").isEmpty();
    }

    void toolsTrials() {
        reset("");
        int hold=android.view.ViewConfiguration.getLongPressTimeout()+180;
        tap(width-74*dp,24,hold);
        SystemClock.sleep(350);
        if(toolsVisible())throw new AssertionError("Tools open in private editor");
        check("private-hold","");
        run.runOnMainSync(()->run.f.toolsField=true);
        reset("");
        checkRibbonHeight();
        tap(width-74*dp,24,hold);
        for(int i=0;i<20 && !toolsVisible();i++)SystemClock.sleep(100);
        if(!toolsVisible())throw new AssertionError("Tools popup missing");
        run.log("TOOLS_VISIBLE");
        if(!automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            throw new AssertionError("Cannot close tools");
        SystemClock.sleep(500);
        check("tools-dismiss","");
        run.runOnMainSync(()->run.f.toolsField=false);
        reset("");
        run.log("TOOLS_OK "+checked);
    }

    private void search(String text) {
        tap(width*.40f,191,55);
        SystemClock.sleep(120);
        type(text);
    }

    void searchTrials() {
        reset("xa");
        lettersHeight=imeHeight;
        checkRibbonHeight();
        tap(width-74*dp,24,55);
        emojiHeight(true);
        search("sun");
        SystemClock.sleep(850);
        sample("emoji-query");
        check("query-is-local","Xa");
        type("~");
        check("sun-enter","Xa☀️");
        search("soleix<l");
        check("correct-query","Xa☀️");
        tap(width*.05f,61,55);
        check("soleil-touch","Xa☀️☀️");
        search("<");
        tap(width*.90f,191,55);
        check("empty-backspace","Xa☀️☀️");
        type("xxqqqqx~");
        check("empty-enter","Xa☀️☀️");
        tap(width*.95f,20,55);
        search("gunes~");
        check("gunes","Xa☀️☀️☀️");
        search("a");
        emojiSwipe(.75f,.25f,false,null);
        emojiSwipe(.25f,.75f,false,null);
        check("page-without-commit","Xa☀️☀️☀️");
        tap(width*.95f,20,55);
        search("waving hand");
        tap(width*.05f,61,480);
        check("search-hold","Xa☀️☀️☀️");
        tap(width*.35f,61,55);
        check("search-tone","Xa☀️☀️☀️👋🏽");
        search("mdr~");
        check("alias","Xa☀️☀️☀️👋🏽😂");
        search("sun");
        run.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
        emojiHeight(true);
        check("cancel-query","Xa☀️☀️☀️👋🏽😂");
        search("soleil");
        reset("");
        emojiHeight(false);
        type("abc");
        check("forget-after-restart","Abc");
        run.log("SEARCH_OK "+checked);
    }

    void emojiTrials() {
        reset("xa");
        lettersHeight=imeHeight;
        checkRibbonHeight();
        check("before-emoji","Xa");
        sample("emoji-key");
        tap(width-74*dp,24,55);
        emojiHeight(true);
        SystemClock.sleep(600);
        sample("emoji-home");
        check("open-emoji","Xa");
        emojiPaging();
        tap(width*.05f,61,55);
        tap(width*.15f,61,55);
        check("two-emoji","Xa😂❤️");
        tap(width*.90f,191,55);
        check("erase-heart","Xa😂");
        type("<");
        check("hardware-erase","Xa");
        tap(width*.25f,20,55);
        tap(width*.05f,61,480);
        sample("emoji-tones");
        check("hold-without-insert","Xa");
        tap(width*.35f,61,55);
        check("skin-tone","Xa👋🏽");
        type("<");
        check("erase-tone","Xa");
        tap(width*.15f,20,55);
        tap(width*.55f,191,55);
        tap(width*.05f,61,55);
        SystemClock.sleep(140);
        run.read();
        if(!run.result.startsWith("Xa") || run.result.equals("Xa") || run.result.equals("Xa😀"))
            throw new AssertionError("Page did not change");
        checked++;
        tap(width*.90f,191,55);
        emojiSwipe(.28f,.71f,false,null);
        check("swipe-cancel","Xa");
        tap(width*.05f,61,55);
        check("first-page","Xa😀");
        tap(width*.95f,20,55);
        tap(width*.05f,61,55);
        check("flags","Xa😀🏁");
        tap(width*.70f,191,55);
        check("emoji-space","Xa😀🏁 ");
        tap(width*.10f,191,55);
        emojiHeight(false);
        check("abc","Xa😀🏁 ");
        tap(width-74*dp,24,55);
        emojiHeight(true);
        tap(width*.05f,61,55);
        check("no-history-in-private-editor","Xa😀🏁 😂");
        type("a");
        emojiHeight(false);
        check("typing-closes-emoji","Xa😀🏁 😂a");
        reset("");
        tap(width-74*dp,24,55);
        emojiHeight(true);
        reset("");
        emojiHeight(false);
        check("new-editor","");
        run.log("EMOJI_OK "+checked);
    }

    void ribbonTrials() {
        reset("");
        checkRibbonHeight();
        sample("ribbon");
        contact(height-1,5,85,"",false);
        check("edge-tap","");
        contact(height-1,5,375,"",false);
        check("edge-hold","");
        for(int i=0;i<10;i++) {
            contact(ribbon(),i,85,"",false);
            check("tap-column-"+i,tapKeys.substring(0,i+1));
        }
        reset("");
        for(int i=0;i<10;i++) {
            contact(ribbon(),i,550,"",false);
            check("hold-column-"+i,holdKeys.substring(0,i+1));
        }
        reset("");
        for(int i=0;i<10;i++)contact(height-imeHeight+lettersContent(imeHeight)-10*dp,i,75,"",false);
        check("lower-button-taps",tapKeys);
        run.log("RIBBON_OK "+checked);
    }
}
