package local.p26.validation;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Optional on-device walkthrough. Stores pass bits, boot counters and uptime, never text or traces. */
public final class Hands extends Field {
    private static final String[] TASKS = {
        "Swipe · Sans appuyer, trace S → A → L → U → T en un seul geste. Lève le doigt.",
        "Chiffre · Glisse verticalement de T vers G sans appuyer. Le chiffre 5 doit apparaître.",
        "Suggestion · Tape bon puis glisse vite vers le haut au centre du clavier physique pour choisir la proposition du milieu.",
        "Curseur · Maintiens Espace puis, avec l’autre pouce, glisse de L vers F. Relâche Espace.",
        "Effacement · Pose le doigt sur ⌫ sans appuyer. Glisse vers la gauche puis reviens au départ sans lever le doigt pour restaurer le mot.",
        "Chiffre Fn · Maintiens Entrée et appuie sur Q, puis relâche les deux touches.",
        "Défilement · Glisse verticalement sur le clavier physique, hors saisie. Ne touche pas l’écran."
    };
    static final int ALL=(1<<TASKS.length)-1;
    // Keep on-cable gesture exercises entirely separate from reboot evidence.
    private boolean wired;
    static SharedPreferences prefs(Context c,boolean wired){
        return c.getSharedPreferences(wired?"walk_wired":"walk",MODE_PRIVATE);
    }
    static int boot(Context c){ return Settings.Global.getInt(c.getContentResolver(),Settings.Global.BOOT_COUNT,-1); }
    static int usb(Context c){
        Intent i=c.registerReceiver(null,new IntentFilter("android.hardware.usb.action.USB_STATE"));
        return i==null || !i.hasExtra("connected") ? -1 : i.getBooleanExtra("connected",false)?1:0;
    }
    static boolean keyboard(){
        for(int id:InputDevice.getDeviceIds()){
            InputDevice d=InputDevice.getDevice(id);
            if(d!=null && "p26-virtual-kbd".equals(d.getName()))return true;
        }
        return false;
    }
    static String result(Context c,boolean arm,boolean wired){
        SharedPreferences p=prefs(c,wired);
        if(arm){
            if(boot(c)<0 || !keyboard())throw new AssertionError("Cannot arm before a successful launch");
            p.edit().clear().putInt("before",boot(c)).commit();
        }
        return "before="+p.getInt("before",-1)+" now="+boot(c)+" usbNow="+usb(c)
            +" testedBoot="+p.getInt("boot",-1)+" usbTest="+p.getInt("usb",-2)
            +" passed="+p.getInt("bits",0)+"/"+ALL+" readyAt="+p.getLong("ready",0)
            +" doneAt="+p.getLong("last",0)+" virtual="+keyboard();
    }

    private TextView hint;
    private Button reset, skip;
    private int step, passed, testedBoot;
    private long acceptAfter;
    private boolean running, paused, deleted, moved, scrolling;
    private float beginY;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        wired=getIntent().getBooleanExtra("wired",false);
        LinearLayout l=(LinearLayout)box.getParent();
        l.setPadding(48,120,48,18);
        l.setFocusableInTouchMode(true);
        title.setTextSize(18);
        title.setTextColor(0xFF76ECD0);
        hint=new TextView(this);
        hint.setTextSize(16);
        hint.setTextColor(0xFFF0F7FF);
        hint.setPadding(0,16,0,14);
        l.addView(hint,1);
        box.setMinLines(1);
        box.setMaxLines(2);
        box.setLongClickable(false);
        box.setSaveEnabled(false);
        box.setOnTouchListener((v,e)->true);
        LinearLayout actions=new LinearLayout(this);
        reset=new Button(this);
        reset.setText("Réessayer");
        reset.setOnClickListener(v->show());
        skip=new Button(this);
        skip.setText("Passer");
        skip.setOnClickListener(v->{ if(step+1<TASKS.length)step++; else step=0; show(); });
        actions.addView(reset); actions.addView(skip);
        l.addView(actions);
        testedBoot=boot(this);
        if(prefs(this,wired).getInt("boot",-2)==testedBoot) passed=prefs(this,wired).getInt("bits",0);
        title.setText("P26 Gestes");
        box.setVisibility(View.GONE);
        actions.setVisibility(View.GONE);
        title.postDelayed(this::tick,350);
    }

    private void show(){
        if(!running)return;
        if(passed==ALL){
            title.setText("7/7  ·  Tous les gestes sont validés");
            if(wired)hint.setText("Signale la fin du test. Aucun texte n’a été enregistré.");
            else hint.setText("Tu peux rebrancher le câble et signaler la fin du test. Aucun texte n’a été enregistré.");
            box.setVisibility(View.GONE);
            ((View)reset.getParent()).setVisibility(View.GONE);
            imm.hideSoftInputFromWindow(box.getWindowToken(),0);
            return;
        }
        while((passed & (1<<step))!=0)step=(step+1)%TASKS.length;
        title.setText("P26 Gestes   ·   "+Integer.bitCount(passed)+"/7   ·   "+(wired?"USB":"Sans USB"));
        hint.setText(TASKS[step]);
        ((View)reset.getParent()).setVisibility(View.VISIBLE);
        box.setVisibility(step==6?View.GONE:View.VISIBLE);
        box.setText(step==3?"Bonjour":step==4?"Paris Lyon":"");
        box.setSelection(box.length());
        if(step==6){
            box.clearFocus();
            ((View)box.getParent()).requestFocus();
            imm.hideSoftInputFromWindow(box.getWindowToken(),0);
        }else{
            box.requestFocus();
            imm.restartInput(box);
            imm.showSoftInput(box,InputMethodManager.SHOW_IMPLICIT);
        }
        pre=direct=commits=edits=0;
        moved=deleted=scrolling=false;
        paused=false;
        acceptAfter=SystemClock.uptimeMillis()+350;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e){
        InputDevice source=e.getDevice();
        if(source!=null && "p26-virtual-touch".equals(source.getName())){
            if(running && step==6 && !paused){
                if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
                    beginY=e.getRawY(); scrolling=true;
                }else if(e.getActionMasked()==MotionEvent.ACTION_MOVE && scrolling &&
                        Math.abs(e.getRawY()-beginY)>45) moved=true;
            }
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    private void tick(){
        if(isFinishing() || isDestroyed() || passed==ALL && running)return;
        if(!hasWindowFocus()){ title.postDelayed(this::tick,350); return; }
        if(!running){
            int before=prefs(this,wired).getInt("before",-1);
            if(wired && (before!=testedBoot || usb(this)!=1)){
                hint.setText("Lance le contrôle USB sur le téléphone branché.");
            }else if(!wired && (before<0 || testedBoot<=before || usb(this)!=0)){
                hint.setText("Débranche le câble, redémarre le P26, déverrouille-le puis ouvre P26 Gestes.");
            }else if(!keyboard()){
                hint.setText("En attente du service tactile. Reste sur ton Wi-Fi. Si rien ne change après une minute, signale-le sans lancer le service manuellement.");
            }else{
                running=true;
                if(prefs(this,wired).getLong("ready",0)==0) prefs(this,wired).edit().putLong("ready",SystemClock.elapsedRealtime()).apply();
                show();
            }
            title.postDelayed(this::tick,500);
            return;
        }
        if(!paused && SystemClock.uptimeMillis()>=acceptAfter){
            String s=box.getText().toString();
            if(step==4 && edits>0)deleted=true;
            boolean ok;
            switch(step){
                case 0: ok=pre==0 && commits==1 && "salut".equalsIgnoreCase(s.trim()); break;
                case 1: ok=pre==0 && commits==1 && "5".equals(s); break;
                case 2: ok=edits>0 && commits>=4 && s.length()>=4 && s.endsWith(" ") && s.regionMatches(true,0,"bon",0,3); break;
                case 3: ok="Bonjour".equals(s) && box.getSelectionEnd()>=0 && box.getSelectionEnd()<s.length(); break;
                case 4: ok=deleted && pre==0 && commits>0 && "Paris Lyon".equals(s); break;
                case 5: ok=commits==1 && "1".equals(s); break;
                default: ok=moved;
            }
            int usbState=ok ? usb(this) : -1;
            if(ok && usbState==(wired?1:0) && keyboard() && testedBoot==boot(this)){
                passed|=1<<step;
                prefs(this,wired).edit().putInt("bits",passed).putInt("boot",testedBoot)
                        .putInt("usb",usbState).putLong("last",SystemClock.elapsedRealtime()).apply();
                paused=true;
                title.setText("✓  Geste reconnu   ·   "+Integer.bitCount(passed)+"/7");
                hint.setText("Lève les doigts avant le geste suivant.");
                title.postDelayed(this::show,950);
            }
        }
        title.postDelayed(this::tick,80);
    }
}
