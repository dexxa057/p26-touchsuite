package com.zinwa.p26touch;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/** Real model files, a deterministic editor and a simulated display callback. */
public final class Release381 extends Editing {
    static void editor(String before, boolean privateField) {
        ime.conn.reset(before);
        info.initialSelStart=info.initialSelEnd=before.length();
        info.inputType=InputType.TYPE_CLASS_TEXT;
        info.imeOptions=privateField?EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING:0;
        ime.onStartInput(info,false);
    }

    // Isolate the commit phase from ambiguity in the physical reading.
    static void insert(String before,String word,boolean restricted) throws Exception {
        editor(before,restricted);
        Method read=ime.getClass().getDeclaredMethod("readSentenceContext");
        read.setAccessible(true);
        Object context=read.invoke(ime);
        Method commit=ime.getClass().getDeclaredMethod("commitGlidedWord",
                String.class,context.getClass(),String.class);
        commit.setAccessible(true);
        check((boolean)commit.invoke(ime,word,context,before),"failed commit");
        expect(before+word);
    }

    static void editing() throws Exception {
        Prefs.learn=true;
        for(String[] triple:new String[][]{
            {"今天","世界","时间"},{"今朝は","京都","東京"},{"salut ","cher","chef"},
            {"🍎 avec ","un","une"}}){
            String before=triple[0],word=triple[1],other=triple[2];
            insert(before,word,true);
            ime.onPickPrediction(0,other);
            expect(before+other+(CjkEngine.needsTrailingSpace(other)?" ":""));
            back();
            expect(before+word);
            insert(before,word,true);
            String changed="X".repeat(before.length())+word;
            ime.conn.reset(changed);
            ime.onPickPrediction(2,other);
            expect(changed);
        }
        check(!ime.decoder.hasRefusals(),"incognito pick learned");
        insert("une ","fois",false);
        ime.onPickPrediction(2,"voix");
        back();
        expect("une fois");
        check(!ime.decoder.hasRefusals(),"undone swipe taught a refusal");
        Release374.drag("salut",false,null);
        check(ime.conn.buf.toString().equalsIgnoreCase("une fois salut"),"undo lost word boundary");
        insert("une ","fois",false);
        ime.onPickPrediction(2,"voix");
        expect("une voix ");
        type("p");
        check(ime.decoder.hasRefusals(),"explicit change ignored");
        ime.decoder.clearAllLearning(ime);
        ime.decoder.flushPendingIo();
        check(!ime.decoder.hasRefusals(),"refusal survived erase");
    }

    static void frames() {
        editor("",true);
        ime.conn.beforeReads=ime.conn.surroundingReads=0;
        Runnable[] old={null};
        Release374.drag("salut",false,()->{
            old[0]=ime.hudView.animation;
            check(old[0]!=null,"preview not queued");
        });
        String text=ime.conn.buf.toString();
        check("salut".equalsIgnoreCase(text),"swipe "+text);
        check(ime.conn.beforeReads==1 && ime.conn.surroundingReads==1,
                "editor reads "+ime.conn.beforeReads+"+"+ime.conn.surroundingReads);
        check(ime.hudView.animation==null,"stale animation");
        old[0].run();
        expect(text);
        editor("hello ",true);
        Release374.drag("salut",false,ime::onGlideCancel);
        expect("hello ");
        check(ime.hudView.animation==null,"preview survived cancellation");
        ime.decoder.decodeGlide(new float[0],new float[0],0);
        check(!ime.decoder.confidentGlide(),"empty stroke used old confidence");
    }

    static void models() throws Exception {
        Field work=WindowModel.class.getDeclaredField("work");
        work.setAccessible(true);
        String[] histories={"je veux","can you","ben de","ich habe","yo no","io sono","今天","나는 지금","今日は"};
        for(int i=0;i<9;i++){
            WindowModel m=WindowModel.load(ime,Prefs.LANG_CODES[i]);
            check(m!=null && m.bridge!=null,"missing model "+i);
            List<String> trio=m.predict(i,"","",histories[i],3);
            WindowModel.State w=(WindowModel.State)((ThreadLocal<?>)work.get(m)).get();
            check(trio.size()==3 && ((w.count==12 && w.bridge.size==0)
                    || (w.count==32 && w.bridge.size>=12 && w.bridge.size<=32)),"pool "+i);
            check(w.context==null,"history retained");
            check(trio.equals(m.predict(i,"","",histories[i],12).subList(0,3)),"unstable "+i);
            check(m.predict(i,"","","",3).isEmpty(),"empty context");
            m.predict(i,"","",histories[i],3,true);
            check(w.count==12,"partial pool");
        }
        check(ContextBridge.alternative(0,1,"where are you going")==0,"disabled language");
        check(ContextBridge.alternative(0,3,"where are you going")==1,"English route");
        check(ContextBridge.alternative(1,3,"je suis dans la maison")==0,"French route");
        check(ContextBridge.alternative(1,3,"bonjour")==1,"insufficient evidence");
    }
    public static void main(String[] args) throws Exception {
        Prefs.autoCorrect=true;
        ime=new P26InputMethodService();
        for(int i=0;i<2000 && !ime.decoder.isReady();i++)Thread.sleep(10);
        check(ime.decoder.isReady(),"dictionary timeout");
        models();
        frames();
        editing();
        System.out.println("BRIDGE_381_OK languages=9 pool<=32 tray=3 frames edits privacy");
        System.exit(0);
    }
}
