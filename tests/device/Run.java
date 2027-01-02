package local.p26.validation;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.provider.Settings;
import android.view.inputmethod.EditorInfo;
import android.text.InputType;
import java.io.*;
import java.util.*;

public class Run extends Instrumentation {
    Bundle params;
    Field f;
    int device=-1,delay,number,keys;
    String result;
    int actions, received;
    String submitted;
    void log(String s) {
        Bundle b=new Bundle();
        b.putString("stream",s+"\n");
        sendStatus(0,b);
    }
    public void onCreate(Bundle b) {super.onCreate(b);params=b;start();}
    void press(char c) {
        String map="qwertyuiop....asdfghjkl.....zxcvbnm";
        int code,scan;
        if(c==' '){code=KeyEvent.KEYCODE_SPACE; scan=57;}
        else if(c=='<'){code=KeyEvent.KEYCODE_DEL;scan=14;}
        else if(c=='~'){code=KeyEvent.KEYCODE_ENTER;scan=28;}
        else if(c>='a'&&c<='z'){code=KeyEvent.KEYCODE_A+c-'a';scan=16+map.indexOf(c);}
        else throw new IllegalArgumentException();
        if(!f.hasWindowFocus() || !f.box.isFocused())throw new IllegalStateException("Focus lost");
        long start=SystemClock.uptimeMillis();
        for(int a=0;a<=1;a++){
            if (a==1 && c=='~') SystemClock.sleep(Integer.parseInt(params.getString("hold","0")));
            sendKeySync(new KeyEvent(start,SystemClock.uptimeMillis(),a,code,0,0,device,
                params.containsKey("fallback")?0:scan,0,InputDevice.SOURCE_KEYBOARD));
        }
        keys++;
        SystemClock.sleep(delay);
    }
    void read() {runOnMainSync(()->result=f.box.getText().toString());}
    void test(String group,String phrase,int mode) {
        int n=++number;
        int previous=f.connections;
        runOnMainSync(()->{
            f.title.setText("P26 • Saisie sans apprentissage • "+n+"   "+group);
            if(f.box.getInputType()!=mode) f.box.setInputType(mode);
            f.box.setText("");
            f.box.setSelection(0);
            f.imm.restartInput(f.box);
        });
        for(int i=0;i<50&&f.connections==previous;i++)SystemClock.sleep(10);
        if(f.connections==previous)throw new IllegalStateException("No input connection");
        SystemClock.sleep(group.equals("multi") ? 50 : 95);
        f.pre=f.direct=f.commits=f.edits=keys=0;
        long begin=SystemClock.elapsedRealtime();
        for(char c:phrase.toCharArray()) {
            if(c=='|'){
                SystemClock.sleep(80);
                runOnMainSync(()->f.box.setSelection(1));
                SystemClock.sleep(110);
                runOnMainSync(()->f.box.setSelection(f.box.length()));
                SystemClock.sleep(110);
            } else if(c=='#') {
                SystemClock.sleep(80);
                runOnMainSync(()->f.box.getText().replace(0,4,"They"));
                SystemClock.sleep(110);
            } else press(c);
        }
        long elapsed=SystemClock.elapsedRealtime()-begin;
        SystemClock.sleep(group.equals("multi") ? 70 : 115);
        read();
        log("ROW\t"+group+"\t"+phrase+"\t"+result.replace("\n","\\n")+"\t"+keys+"\t"+f.pre+"\t"+f.direct+"\t"+f.commits+"\t"+f.edits+"\t"+elapsed);
        if(f.commits==0) throw new IllegalStateException("No IME commits");
    }
    public void onStart(){
        Bundle out=new Bundle();
        int rc=Activity.RESULT_CANCELED;
        try{
            Context ctx=getTargetContext();
            delay=Integer.parseInt(params.getString("delay","25"));
            String mode=params.getString("mode","smoke");
            if(mode.equals("hands-arm") || mode.equals("hands-report")){
                out.putString("stream","HANDS "+Hands.result(ctx, mode.equals("hands-arm"), "1".equals(params.getString("wired")))+"\n");
                rc=Activity.RESULT_OK;
                return;
            }
            String ime=Settings.Secure.getString(ctx.getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
            if(ime==null||!ime.startsWith("com.zinwa.p26touch/"))throw new IllegalStateException("Inactive P26 IME");
            boolean chatRaw=mode.equals("chat-direct");
            // Screen paging is independent of the keyboard's capacitive sensor.
            // Allow this trial to run before Shizuku has started the virtual keyboard.
            boolean physical=chatRaw || ((mode.equals("emoji") || mode.equals("search")) && "1".equals(params.getString("physical")));
            for(int id:InputDevice.getDeviceIds()){
                InputDevice d=InputDevice.getDevice(id);
                if(d==null) continue;
                String name=d.getName();
                if(physical ? !d.isExternal() && !d.isVirtual() &&
                        ("P26-keyboard".equals(name) || "qpnp_keypad".equals(name))
                        : "p26-virtual-kbd".equals(name)) {
                    if(device>=0)throw new IllegalStateException("Ambiguous P26 keyboard");
                    device=id;
                }
            }
            if(device<0)throw new IllegalStateException("No P26 keyboard");
            log("RUN "+mode+" IME="+ime+" device="+device+" delay="+delay+" physical="+physical);
            f=(Field)startActivitySync(new Intent(ctx,Field.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
            SystemClock.sleep(1200);
            int normal=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
            if(chatRaw || mode.equals("chat")){
                new ChatTrials(this,chatRaw).execute();
            } else if(mode.equals("tools")) {
                new ContactTrials(this,false).toolsTrials();
            } else if(mode.equals("symbols")) {
                new ContactTrials(this,false).symbols();
            } else if(mode.equals("ribbon")) {
                new ContactTrials(this,false).ribbonTrials();
            } else if(mode.equals("search")) {
                new ContactTrials(this,false).searchTrials();
            } else if(mode.equals("emoji")) {
                new ContactTrials(this,false).emojiTrials();
            } else if(mode.equals("contacts") || mode.equals("observe")) {
                new ContactTrials(this,mode.equals("observe")).execute();
            } else if(mode.equals("actions")){
                for (int action : new int[]{EditorInfo.IME_ACTION_SEND, EditorInfo.IME_ACTION_SEARCH}) {
                    runOnMainSync(()->{
                        f.box.setSingleLine(true);
                        f.box.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                                | EditorInfo.IME_FLAG_NO_EXTRACT_UI | action);
                        f.box.setOnEditorActionListener((view,id,event)->{
                            actions++;
                            received=id;
                            submitted=view.getText().toString();
                            return true;
                        });
                    });
                    for (String phrase : new String[]{"bonjout~", "tu es la~"}) {
                        runOnMainSync(()->{actions=0; received=-1; submitted=null;});
                        test("action"+action,phrase,normal & ~InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                        String expected = phrase.startsWith("bon") ? "Bonjour" : "Tu es là";
                        if(actions!=1 || received!=action || !expected.equals(submitted) || !expected.equals(result))
                            throw new AssertionError("Action "+action+" count="+actions+" id="+received+" text="+submitted);
                    }
                }
            }else if(mode.equals("full") || mode.equals("new") || mode.equals("right") || mode.equals("multi") || mode.equals("east")){
                for(String file:!mode.equals("full") ? new String[]{mode} : new String[]{"phrases","holdout"}){
                    try(BufferedReader br=new BufferedReader(new InputStreamReader(ctx.getAssets().open(file+".tsv"),"UTF-8"))){
                        br.readLine(); String line;
                        while((line=br.readLine())!=null) {
                            String[] row=line.split("\t");
                            if(!params.containsKey("lang") || params.getString("lang").equals(row[0]))
                                test(file,row[2]+" ",normal);
                        }
                    }
                }
            }else if(mode.equals("enter")){
                for(String t:new String[]{"tu es la~","salut~","bonjout~","tu es la~","bien sur~","your right~","tu es la~","je suis la~","bonjout~","tu es la~"} )test(mode,t,normal);
            }else if(mode.equals("french")){
                for(String t:new String[]{"salut~","tu es la~","bonjout~","tu es la ~","bonjout ~","tu es la  ~","bonjout  ~","tu es la  ~","bien sur  ~","tu aurais du venir ~","tu aurais du venir~","tu es la~"})test(mode,t,normal);
            }else if(mode.equals("smoke")){
                for(String t:new String[]{"bonjout ","tu aurais du temps ","tu aurais du venir ","thank tou ","your right about that "})test(mode,t,normal);
            }else{
                for(String t:new String[]{"your right ","your right about ","your right about <","your right about < ","its working  ","its working  <","tu aurais du ","tu aurais du le faire ","tu aurais du le faire <","tu aurais du le faire < ","a cote ","a cote <","a cote < ","bonjout < ","your right |about ","your right #about ","bien sur  ","tu es la~","merci abi ","merci abi a demain ","une update ","le build ","qwertzuiop asdfghjkl yxcvbnm "})test(mode,t,normal);
                test("password","bonjout ",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
                test("email","bonjout ",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            }
            out.putString("stream","DONE "+number+"\n"); rc=Activity.RESULT_OK;
        }catch(Throwable e){out.putString("stream","ERROR "+android.util.Log.getStackTraceString(e));}
        finally{
            if(f!=null)runOnMainSync(()->f.finishAndRemoveTask());
            finish(rc,out);
        }
    }
}
