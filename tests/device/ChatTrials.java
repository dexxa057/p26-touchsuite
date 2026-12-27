package local.p26.validation;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Local chat layout. No accounts, network, clipboard, or send action. */
final class ChatTrials {
    private final Run run;
    private ScrollView history;
    private volatile int bottom, offset;
    private volatile boolean keyboard;
    private final boolean direct;

    ChatTrials(Run run, boolean direct) { this.run=run; this.direct=direct; }
    private static native int replay(int[] points, boolean editing, int state);
    private void type(String letters) {
        for(char key:letters.toCharArray()) run.press(key);
    }
    private void sample() {
        run.runOnMainSync(()->{
            offset=bottom-history.getScrollY();
            keyboard=run.f.box.getRootWindowInsets().isVisible(WindowInsets.Type.ime());
        });
        run.read();
    }
    private void brush(int[] points) {
        // Only dispatch to this test's scroll view, never Android's global input queue.
        long down=SystemClock.uptimeMillis();
        for(int i=0;i<points.length;i+=2){
            int action=i==0?MotionEvent.ACTION_DOWN:i+2==points.length?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE;
            float x=points[i]*history.getWidth()/3232f, y=points[i+1]*history.getHeight()/906f;
            MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try {run.runOnMainSync(()->history.dispatchTouchEvent(e));}
            finally {e.recycle();}
            SystemClock.sleep(16);
        }
    }

    void execute() {
        System.loadLibrary("chat_replay");
        Field f=run.f;
        run.runOnMainSync(()->{
            LinearLayout parent=(LinearLayout)f.box.getParent();
            history=new ScrollView(f);
            TextView messages=new TextView(f);
            StringBuilder rows=new StringBuilder();
            for(int i=1;i<=90;i++)rows.append("Message ").append(i).append('\n');
            messages.setText(rows);
            messages.setTextSize(20);
            history.addView(messages);
            parent.addView(history,1,new LinearLayout.LayoutParams(-1,0,1));
            f.box.requestFocus();
            f.imm.showSoftInput(f.box,0);
        });
        SystemClock.sleep(480);
        run.runOnMainSync(()->{
            history.scrollTo(0,100000);
            bottom=history.getScrollY();
            if(bottom<400)throw new AssertionError("Missing chat history");
            // Emulate the reported chat UI's dismiss-on-scroll behavior.
            history.setOnScrollChangeListener((v,x,y,oldX,oldY)->{
                if(bottom-y>18)f.imm.hideSoftInputFromWindow(f.box.getWindowToken(),0);
            });
        });
        type("rega");
        sample();
        if(!keyboard || offset!=0 || !"Rega".equals(run.result))throw new AssertionError("Initial composer "+run.result);
        int[] points={1380,254,1382,272,1382,308,1383,343,1380,384,1382,426,1380,460,1380,460};
        int scroll=replay(points,false,0);
        if(scroll<=0)throw new AssertionError("Unfocused control failed");
        int editing=replay(points,true,0);
        int blurred=replay(points,true,1);
        int disconnected=replay(points,true,2);
        run.log("CHAT native nav="+scroll+" editing="+editing+" focusGap="+blurred+" reconnect="+disconnected);
        if(direct)brush(points);
        else if(editing!=0||blurred!=0||disconnected!=0)throw new AssertionError("Navigation during input");
        type("rde");
        SystemClock.sleep(560);
        sample();
        run.log("CHAT direct="+direct+" offset="+offset+" visible="+keyboard+" text=["+run.result+"]");
        if(!"Regarde".equals(run.result) || (direct?(offset<18||keyboard):(offset!=0||!keyboard)))
            throw new AssertionError("Unexpected chat state");
        if(!direct) {
            type(" comment");
            SystemClock.sleep(250);
            sample();
            if(!"Regarde comment".equals(run.result) || !keyboard || offset!=0)
                throw new AssertionError("Composer "+run.result);
            // A real display gesture must still be able to scroll the test conversation.
            brush(points);
            SystemClock.sleep(520);
            sample();
            if(offset<18 || keyboard)throw new AssertionError("Deliberate screen gesture failed");
            run.log("CHAT protected text=["+run.result+"] displayScroll="+offset);
        }
        run.log("CHAT_OK");
    }
}
