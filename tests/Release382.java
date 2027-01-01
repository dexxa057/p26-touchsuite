package com.zinwa.p26touch;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

/** Exercise the three-slot ribbon and learning with the actual IME. */
public final class Release382 extends Editing {
    static Object field(Object owner, String name) throws Exception {
        Field f=owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }
    static void ranking() throws Exception {
        // One deterministic TR82 row. No fixture is drawn from a measured series.
        java.nio.ByteBuffer table=java.nio.ByteBuffer.allocate(29);
        table.putInt(0x54523832).putInt(0).putInt(1);
        table.putLong(73).put((byte)240).put((byte)15).putShort((short)0);
        table.put((byte)4).putInt(0x74657374).flip();
        ContextBridge.Turns turns=new ContextBridge.Turns(table,0);
        ContextBridge.State state=new ContextBridge.State();
        List<String> start=List.of("un","deux","trois");
        List<String> list=new java.util.ArrayList<>(start);
        turns.find(state,74,2);
        turns.apply(state,list);
        check(list.equals(start),"unknown context");
        turns.find(state,73,2);
        turns.apply(state,list);
        check(list.subList(0,3).equals(List.of("un","test","deux")),"new form lacks a guard");
        Method vote=ContextBridge.class.getDeclaredMethod("remember",ContextBridge.State.class,
                String.class,int.class,int.class,int.class);
        vote.setAccessible(true);
        vote.invoke(null,state,"test",0,210,12);
        turns.apply(state,list);
        check(list.get(0).equals("un"),"one signal displaced centre");
        vote.invoke(null,state,"test",3,201,7);
        turns.apply(state,list);
        check(list.get(0).equals("test") && list.lastIndexOf("test")==0,"corroborated rerank");
        try {
            new ContextBridge.Turns(table,1);
            throw new AssertionError("wrong language accepted");
        } catch(IllegalArgumentException expected) {}
    }
    static void offer(String before,String word,String alternative) throws Exception {
        Release381.insert(before,word,false);
        Object ctx=field(ime,"swipeSentence");
        Method m=ime.getClass().getDeclaredMethod("offerFollowing",ctx.getClass(),String.class,List.class);
        m.setAccessible(true);
        m.invoke(ime,ctx,word,List.of(word,alternative,"test"));
        check(ime.hudView.postSwipe,"next choices missing");
    }
    static void ribbon() throws Exception {
        Prefs.learn=true;
        int offered=0;
        for(String text:new String[]{"salut","demain","bonjour","merci","maison","voiture","possible","reste"}){
            Release381.editor("",false);
            Release374.drag(text,false,null);
            String committed=ime.conn.buf.toString();
            if(ime.hudView.postSwipe){
                offered++;
                check(ime.decoder.clearGlide(),"ambiguous swipe promoted");
                check(ime.onSwipeAlternatives(),"real stroke restore");
                check(ime.hudView.getCandidateAt(1).equalsIgnoreCase(committed),"restored different word");
                expect(committed);
            }
        }
        check(offered>0,"no next-word ribbon on clean strokes");
        System.out.println("Post-swipe ribbon "+offered+"/8");
        for(String[] words:new String[][]{
            {"une ","fois","voix","encore"},{"今天","天气","环境","好"},{"私は","東京","京都","駅"}}){
            String before=words[0],word=words[1],other=words[2],next=words[3];
            offer(before,word,other);
            check(ime.onSwipeAlternatives(),"no restore");
            expect(before+word);
            check(!ime.hudView.postSwipe && !ime.onSwipeAlternatives(),"double restore");
            check(ime.hudView.getCandidateAt(1).equalsIgnoreCase(word),"old centre");
            ime.onPickPrediction(0,other);
            expect(before+other+(CjkEngine.needsTrailingSpace(other)?" ":""));
            back();
            expect(before+word);
            offer(before,word,other);
            ime.onPickPrediction(1,next);
            expect(before+word+(CjkEngine.needsTrailingSpace(word)?" ":"")+next+
                    (CjkEngine.needsTrailingSpace(next)?" ":""));
            back();
            expect(before+word);
            offer(before,word,other);
            String altered="*".repeat(before.length())+word;
            ime.conn.reset(altered);
            ime.onPickPrediction(1,next);
            expect(altered);
            check(!ime.hudView.postSwipe,"stale HUD");
        }
        offer("il ","fait","faut");
        Release381.editor("nouveau ",true);
        check(!ime.onSwipeAlternatives() && !ime.hudView.postSwipe,"field change");
        Release374.drag("salut",false,null);
        check(!ime.hudView.postSwipe,"private swipe");
        ime.decoder.clearAllLearning(ime);
        ime.decoder.flushPendingIo();
    }
    static void learning() throws Exception {
        Prefs.learn=true;
        GlideDecoder d=ime.decoder;
        Method m=d.getClass().getDeclaredMethod("recentWeight",String.class,String.class);
        m.setAccessible(true);
        d.recordWordTransition(ime,"","très","bien");
        check((int)m.invoke(d,"très","bien")==0,"a single exception");
        d.recordWordTransition(ime,"","très","bien");
        check((int)m.invoke(d,"très","bien")==3,"recent weight");
        for(int i=1;i<=110;i++){
            d.recordWordTransition(ime,"","bonjour","ami"+(char)('a'+i%26)+(char)('a'+i/26));
            if(i==9)check((int)m.invoke(d,"très","bien")==1,"decay");
            if(i==25)check((int)m.invoke(d,"très","bien")==0,"expiry");
        }
        Map<?,?> marks=(Map<?,?>)field(d,"recentTurns");
        check(marks.size()==96 && !marks.containsKey("bien"),"capacity");
        d.clearAllLearning(ime);
        d.flushPendingIo();
        check(marks.isEmpty(),"erase recency");
    }
    public static void main(String[] args) throws Exception {
        Prefs.autoCorrect=true;
        ime=new P26InputMethodService();
        for(int i=0;i<2000 && !ime.decoder.isReady();i++)Thread.sleep(10);
        check(ime.decoder.isReady(),"dictionary timeout");
        for(String lang:Prefs.LANG_CODES) {
            ContextBridge b=ContextBridge.load(ime,lang);
            check(b!=null && field(b,"turns")!=null,"missing "+lang);
        }
        int mask=Integer.getInteger("mask");
        if(mask==1){
            ranking();
            ribbon();
            learning();
            for(String[] test:new String[][]{{"deja tres content ","Déjà très content "},
                {"thank tou ","Thank tou "},{"your right about that ","Your right about that "}}){
                Release381.editor("",true);
                type(test[0]);
                expect(test[1]);
            }
        }
        if((mask&2)!=0) {
            check("don't".equals(ime.decoder.autoCorrectWord("dont","we","think",false)),"contraction "+mask);
            check("Monday".equals(ime.decoder.autoCorrectWord("monday","we","think",false)),"case "+mask);
        }
        System.out.println("TURNS_382_OK mask="+mask);
        System.exit(0);
    }
}
