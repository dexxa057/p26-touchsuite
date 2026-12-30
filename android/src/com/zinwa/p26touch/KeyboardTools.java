package com.zinwa.p26touch;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** All transient tools are bound to one input session and one editor. */
final class KeyboardTools {
    private final TypingExtras.Clips clips=new TypingExtras.Clips();
    private final Handler timer=new Handler(Looper.getMainLooper());
    private AlertDialog popup;
    private OfflineVoice voice;

    void copy(String text) {
        if(clips.add(text,SystemClock.elapsedRealtime()))
            timer.postDelayed(()->clips.current(SystemClock.elapsedRealtime()),TypingExtras.Clips.TTL);
    }
    void clear(){clips.clear();timer.removeCallbacksAndMessages(null);close();}
    void close(){
        if(voice!=null){voice.cancel();voice=null;}
        if(popup!=null){popup.dismiss();popup=null;}
    }
    private void show(View view,AlertDialog d) {
        if(!view.isAttachedToWindow())return;
        Window w=d.getWindow();
        if(w==null)return;
        WindowManager.LayoutParams lp=w.getAttributes();
        lp.token=view.getWindowToken();
        lp.type=WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
        w.setAttributes(lp);
        w.addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        popup=d;
        d.setOnDismissListener(ignored->{
            if(popup==d){
                popup=null;
                if(voice!=null){voice.cancel();voice=null;}
            }
        });
        try {d.show();}
        catch(WindowManager.BadTokenException ended){close();}
    }

    private static Button add(LinearLayout list,String text,Runnable action) {
        Button b=new Button(list.getContext());
        b.setText(text);b.setMaxLines(2);b.setAllCaps(false);
        b.setOnClickListener(v->action.run());
        list.addView(b);
        return b;
    }

    void open(View view,String hint,int language,Consumer<String> insert) {
        close();
        Context c=view.getContext();
        if(!Prefs.isUserUnlocked(c))return;
        ScrollView scroll=new ScrollView(c);
        LinearLayout items=new LinearLayout(c);
        items.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(items);
        if(hint!=null)add(items,hint,()->{close();insert.accept(hint);});
        String lang=Prefs.LANG_CODES[Math.max(0,Math.min(8,language))];
        add(items,"🎙  "+c.getString(R.string.voice380)+" · "+lang.toUpperCase(java.util.Locale.ROOT),()->{
            close();
            if(!OfflineVoice.ready(c)||!OfflineVoice.permitted(c)){
                Toast.makeText(c,R.string.setup380,Toast.LENGTH_LONG).show();return;
            }
            dictate(view,lang,insert);
        });
        for(String rule:Prefs.getShortcuts(c).split("\n")){
            int p=rule.indexOf('=');
            if(p<2)continue;
            String value=rule.substring(p+1).trim();
            if(!value.isEmpty())add(items,"★  "+value,()->{close();insert.accept(value);});
        }
        List<String> history=Prefs.clipHistory(c)?clips.current(SystemClock.elapsedRealtime()):new ArrayList<>();
        for(String value:history){
            add(items,"📋  "+value,()->{
                close();
                if(Prefs.clipHistory(c) && clips.current(SystemClock.elapsedRealtime()).contains(value))
                    insert.accept(value);
            });
        }
        if(!history.isEmpty())add(items,c.getString(R.string.erase380),this::clear);
        AlertDialog dialog=new AlertDialog.Builder(c).setTitle(R.string.tools380)
                .setView(scroll).setNegativeButton(android.R.string.cancel,null).create();
        show(view,dialog);
        if(!history.isEmpty())timer.postDelayed(()->{if(popup==dialog)close();},
                Math.min(30000,clips.remaining(SystemClock.elapsedRealtime())));
    }

    private void dictate(View view,String lang,Consumer<String> insert){
        Context c=view.getContext();
        AlertDialog panel=new AlertDialog.Builder(c).setTitle(R.string.voice380).setMessage(R.string.listen380)
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(R.string.stop380,null).create();
        show(view,panel);
        if(!panel.isShowing())return;
        OfflineVoice session=new OfflineVoice();
        voice=session;
        Button button=panel.getButton(AlertDialog.BUTTON_POSITIVE);
        Runnable processing=()->{
            if(voice!=session)return;
            panel.setMessage(c.getString(R.string.working380));
            button.setEnabled(false);
        };
        button.setOnClickListener(v->{session.stop();processing.run();});
        session.record(c,lang,processing,text->{
            if(voice!=session || !panel.isShowing())return;
            panel.setMessage(text.isEmpty()?c.getString(R.string.failed380):text);
            button.setText(R.string.insert380);
            button.setEnabled(!text.isEmpty());
            button.setOnClickListener(v->{close();insert.accept(text);});
        });
    }
}
