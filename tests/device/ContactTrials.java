package local.p26.validation;

import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.WindowInsets;

/** Mixed display / physical input, exclusively in the disposable, non-learning editor. */
final class ContactTrials {
    private final Run run;
    private final UiAutomation automation;
    private int width, height, imeHeight;
    private float dp;
    private int checked;
    private final boolean observe;

    ContactTrials(Run run, boolean observe) {
        this.run=run;
        this.observe=observe;
        automation=run.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
    }

    private void geometry() {
        run.runOnMainSync(()->{
            Field f=run.f;
            if(!f.hasWindowFocus() || !f.box.isFocused())throw new AssertionError("Focus lost");
            WindowInsets insets=f.box.getRootWindowInsets();
            if(insets==null || !insets.isVisible(WindowInsets.Type.ime()))
                throw new AssertionError("Keyboard not visible");
            Rect bounds=f.getWindowManager().getCurrentWindowMetrics().getBounds();
            width=bounds.width();
            height=bounds.height();
            imeHeight=insets.getInsets(WindowInsets.Type.ime()).bottom;
            dp=f.getResources().getDisplayMetrics().density;
            if(bounds.left!=0 || bounds.top!=0 || imeHeight<74*dp || width!=1440 || height!=1440)
                throw new AssertionError("Unexpected window "+bounds+" imeHeight="+imeHeight);
        });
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

    private float ribbon() { return height-imeHeight+63*dp; }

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
        if(imeHeight<110*dp)throw new AssertionError("Missing gesture margin");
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
        drag(width*.55f,edge);
        check("bottom-edge-and-back","");
        reset("");
        SystemClock.sleep(410);
        contact(ribbon(),5,80,"",false);
        check("intentional-six","6");
        contact(ribbon(),5,410,"",false);
        check("intentional-hyphen","6-");
        reset("je fais juste untest ");
        type("<");
        check("undo","Je fais juste untest");
        type(" ");
        check("refused","Je fais juste untest ");
        reset("plusieurs unites ");
        check("actual-plural","Plusieurs unités ");
        run.log("CONTACTS_OK "+checked);
    }
}
