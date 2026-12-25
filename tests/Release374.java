package com.zinwa.p26touch;

import android.text.InputType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;

public final class Release374 extends Editing {
    static void dictionaries() throws Exception {
        byte[] raw=new byte[32769];
        raw[32768]=52;
        ByteBuffer copy=ModelData.dictionary(new java.io.ByteArrayInputStream(raw));
        check(copy.isDirect() && copy.isReadOnly() && copy.position()==0 &&
                copy.remaining()==raw.length && copy.get(32768)==52,"direct dictionary");
        for(int declared:new int[]{7,raw.length-1,raw.length+1,8*1024*1024+1}) {
            try {
                ModelData.dictionary(new java.io.ByteArrayInputStream(raw) {
                    public int available(){return declared;}
                });
                throw new AssertionError("incorrect dictionary length "+declared);
            } catch(java.io.IOException expected) {}
        }
    }

    static void phrases(boolean wb) {
        int start=16+4097*4;
        ByteBuffer b=ByteBuffer.allocate(start+12+6+2).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(wb?0x34374257:0x34374350).putInt(12).putInt(2).putInt(13);
        for(int i=0;i<4097;i++)b.putInt(i==0?0:2);
        for(int id:new int[]{5,12})b.put(new byte[]{1,0,0}).putShort((short)id).put((byte)0x8c);
        b.put(new byte[]{0,0,0,2,0,0,(byte)0xc3,(byte)0xa9}).flip();
        WindowModel.PhraseIndex pc=new WindowModel.PhraseIndex(b,12,wb);
        check(pc.word(12).equals("é"),"new UTF-8 word");
        for(int pos:new int[]{0,4,8,12,start-4,start+12,start+15}) {
            int before=b.getInt(pos);
            b.putInt(pos,before+1);
            try {
                new WindowModel.PhraseIndex(b,12,wb);
                throw new AssertionError("bad phrase index "+pos);
            } catch(IllegalArgumentException expected) {}
            b.putInt(pos,before);
        }
        try {
            new WindowModel.PhraseIndex(b.limit(b.limit()-1),12,wb);
            throw new AssertionError("truncated phrase strings");
        } catch(IllegalArgumentException expected) {}
    }

    static void ranking() {
        check(ShortlistRanker.load(ime)!=null,"missing twelve-candidate model");
        ByteBuffer b=ByteBuffer.allocate(35).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x34375253).putInt(64).putInt(1).putInt(3).put((byte)3);
        b.put((byte)0).put((byte)2).putFloat(.5f);
        b.put((byte)-1).put((byte)0).putFloat(-1f);
        b.put((byte)-1).put((byte)0).putFloat(1f);
        b.flip();
        ShortlistRanker ranker=new ShortlistRanker(b);
        float[][] rows=new float[12][ShortlistRanker.WIDTH];
        List<String> words=new ArrayList<>();
        for(int i=0;i<12;i++) {
            words.add("w"+i);
            rows[i][19]=1;
            rows[i][0]=.5f;
        }
        rows[11][0]=Math.nextUp(.5f);
        List<String> originalOrder=new ArrayList<>(words);
        int[] permutation=new int[12];
        ranker.order(words,rows,new float[12],permutation);
        for(int i=0;i<12;i++)if(!words.get(i).equals(originalOrder.get(permutation[i])))
            throw new AssertionError("incorrect tree-to-input mapping");
        check(words.get(0).equals("w11") && words.get(1).equals("w0") &&
                words.get(11).equals("w10"),"promote twelfth and preserve ties");
        b.put(18,(byte)3);
        try { new ShortlistRanker(b);throw new AssertionError("invalid branch"); }
        catch(IllegalArgumentException expected) {}
    }

    static void drag(String word,boolean guarded,Runnable mid) {
        PassportLayout.KeySpec[] keys=new PassportLayout.KeySpec[26];
        for(PassportLayout.KeySpec k:PassportLayout.buildKeys(0))if(k.letter>='a'&&k.letter<='z')keys[k.letter-'a']=k;
        int x=0,y=0;
        for(int i=0;i<word.length();i++) {
            PassportLayout.KeySpec k=keys[word.charAt(i)-'a'];
            int nextX=Math.round(k.cx*3232),nextY=Math.round(k.cy*3232);
            if(i==0){x=nextX;y=nextY;ime.onGlideStart(x,y);}
            for(int j=1;j<=4;j++)ime.onGlideMove(x+(nextX-x)*j/4,y+(nextY-y)*j/4,13);
            if(i==2 && mid!=null)mid.run();
            x=nextX;y=nextY;
        }
        ime.onGlideEnd(x,y,guarded);
    }

    public static void main(String[] args) throws Exception {
        Prefs.learn=false;
        info.initialSelStart=info.initialSelEnd=0;
        info.inputType=InputType.TYPE_CLASS_TEXT;
        ime=new P26InputMethodService();
        GlideDecoder decoder=ime.decoder;
        for(int n=0;n<2000 && !decoder.isReady();n++)Thread.sleep(10);
        check(decoder.isReady(),"dictionary timeout");
        ranking();
        dictionaries();
        phrases(false);
        phrases(true);
        for(int i=0;i<9;i++) {
            String code=Prefs.LANG_CODES[i];
            WindowModel m=WindowModel.load(ime,code);
            check(m!=null && m.phrases!=null && m.posterior!=null && m.posterior.smoothed && m.skip!=null,
                  "missing LM74, PC74, WB74 or SK74 "+code);
            List<String> words=m.predict(i,"","","bonjour ici",12);
            check(words.size()==12 && new HashSet<>(words).size()==12,"duplicate "+code);
            check(!words.contains("") && !words.contains("^"),"special token");
            check(m.predict(i,"","","bonjour ici",3).equals(words.subList(0,3)),"same ranking for three "+code);
        }
        try { new WindowModel(ByteBuffer.allocate(32));throw new AssertionError("corrupt header"); }
        catch(IllegalArgumentException expected) {}
        GestureTrace g=new GestureTrace(),copy=new GestureTrace();
        g.start(.3f,.11f);g.move(.301f,.11f,72);g.move(.6f,.2f,9);
        copy.copyFrom(g);g.start(.2f,.15f);
        check(copy.count==2 && copy.pause[0]==72 && copy.time[1]==81,"snapshot");
        start("bon");
        drag("bonjour",true,null);expect("Bon");
        start("salut ");
        drag("bonjour",false,()->ime.conn.reset("xxxxx "));
        expect("xxxxx ");
        start("");
        drag("bonjour",false,()->start("autre "));expect("Autre ");
        start("");
        drag("bonjour",false,()->type("s"));expect("S");
        start("");
        drag("bonjour",false,()->ime.onGlideCancel());expect("");
        info.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
        start("abc");
        drag("bonjour",false,null);expect("abc");
        info.inputType=InputType.TYPE_CLASS_TEXT;
        start("");
        drag("bonjour",true,null);
        check(!ime.conn.buf.toString().isBlank(),"guarded word");
        Prefs.learn=true;
        decoder.clearAllLearning(ime);
        List<String> before=decoder.predictNextWords("","bonjour",false,"bonjour",false,true);
        String rejected=before.get(1);
        String key=GlideDecoder.refusalKey("bonjour","",rejected);
        for(int i=0;i<2;i++)decoder.updateRefusal(ime,key,true);
        check(!decoder.predictNextWords("","bonjour",false,"bonjour",false,true).contains(rejected),"two refusals");
        check(decoder.predictNextWords("","bonjour",false,"bonjour",false,false).equals(before),"private");
        decoder.clearAllLearning(ime);
        decoder.flushPendingIo();
        check(decoder.predictNextWords("","bonjour",false,"bonjour",false,true).equals(before),"forget");
        System.out.println("RELEASE_374_OK");
        System.exit(0);
    }
}
