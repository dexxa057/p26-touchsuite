package com.zinwa.p26touch;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;

/** Exercise the recovery directory, time-local learning and focus isolation. */
public final class Release383 extends Editing {
    static void ribbon() throws Exception {
        RibbonSession session=new RibbonSession();
        List<String> options=List.of("demain","ici","ensemble");
        for(int i=0;i<2;i++){
            check(options.equals(session.next("viens",options,true)),"demotion too early");
            session.commit("viens","demain");
            session.commit("demain","avec");
            session.commit("avec","moi");
        }
        List<String> result=session.next("viens",options,true);
        check(result.size()==3 && result.get(1).equals("demain avec moi"),"three words "+result);
        check(((NextRanker.Picks)result).alternate.equals("demain"),"hold");
        check(session.next("viens",options,false).get(1).equals("demain"),"phrase switch");
        check(session.next("vais",options,true).equals(options),"context isolation");
        session.commit("viens","ici");
        check(session.next("viens",options,false).equals(options),"changed habit");
        List<String> a=List.of("matin","mari","main");
        List<String> b=List.of("main","maison","matin");
        session.stable("le","m",a);
        check(session.stable("le","ma",b).equals(List.of("matin","maison","main")),"stable sides");
        check(session.stable("une","mai",b)==b,"different context");
        session.clear();
        session.commit("adresse","123456");
        check(((Map<?,?>)Release382.field(session,"pairs")).isEmpty(),"number retained");
        for(int i=0;i<90;i++)session.commit("lettre"+(char)('a'+i%26)+(char)('a'+i/26),"ok");
        check(((Map<?,?>)Release382.field(session,"pairs")).size()==64,"capacity");
        for(String word:new String[]{"demain","morgen","yarın","mañana","domani","tomorrow","明天","내일","明日"}){
            session.clear();
            List<String> trio=List.of(word,"ici","ensemble");
            for(int i=0;i<2;i++){
                session.next("bonjour",trio,false);
                session.commit("bonjour",word);
            }
            check(session.next("bonjour",trio,false).get(1).equals(word),"session "+word);
        }
    }

    static void recovery(){
        byte[] text="bateau".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        ByteBuffer b=ByteBuffer.allocate(26+text.length);
        b.putInt(0x52533833).putInt(0).putInt(1);
        b.putLong(ResidualModel.key(1,9,10)).put((byte)180).put((byte)8);
        b.put((byte)0x20).putShort((short)0).put((byte)text.length).put(text).flip();
        ResidualModel r=new ResidualModel(b,0);
        ResidualModel.State s=new ResidualModel.State();
        long[] keys={10,9};
        r.contexts(s,keys,2);
        check(s.extend && s.size==1,"extension");
        check("bateau".equals(r.completion(keys,2,"ba")) && r.completion(keys,2,"bou")==null,"prefix");
        s.clear();
        r.contexts(s,new long[]{9,10},2);
        check(!s.extend && s.size==0,"stale extension");
        b.putInt(8,999999);
        try{new ResidualModel(b,0); throw new AssertionError("bad header");}
        catch(IllegalArgumentException expected){}
    }

    static void endpoints(MotorProfile profile){
        for(int i=0;i<3;i++)profile.acceptEnd(0,5,true,.04f,-.04f);
        check(profile.endOffset(0,5,true,0,.01f)==.01f,"too early");
        profile.acceptEnd(0,5,true,.04f,-.04f);
        check(profile.endOffset(0,5,true,0,0)==.02f,"end correction");
        check(profile.endOffset(0,5,false,0,0)==0 && profile.endOffset(2,5,true,1,0)==0,"wrong group");
        profile.forgetEnds();
        check(profile.endOffset(0,5,true,0,0)==0,"end retained");
    }

    public static void main(String[] args) throws Exception {
        recovery();
        ribbon();
        Prefs.learn=true;
        ime=new P26InputMethodService();
        for(int i=0;i<2000 && !ime.decoder.isReady();i++)Thread.sleep(10);
        check(ime.decoder.isReady(),"timeout");
        for(String code:Prefs.LANG_CODES){
            ContextBridge bridge=ContextBridge.load(ime,code);
            check(bridge!=null && Release382.field(bridge,"residual")!=null,code);
        }
        endpoints(ime.decoder.motor);
        RibbonSession session=(RibbonSession)Release382.field(ime,"ribbon");
        session.commit("bonjour","papa");
        Release381.editor("",true);
        type("bonjour maman ");
        check(((Map<?,?>)Release382.field(session,"pairs")).isEmpty(),"private learning");
        ime.onFinishInput();
        System.out.println("SESSION_383_OK");
        System.exit(0);
    }
}
