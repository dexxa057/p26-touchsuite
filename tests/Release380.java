package com.zinwa.p26touch;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public final class Release380 {
    private static int checked;
    private static void check(boolean ok,String label) {
        if(!ok)throw new AssertionError(label);
        checked++;
    }
    private static void bad(ByteBuffer data,int lang) {
        try {
            new DialogueMemory(data,lang);
            throw new AssertionError("Invalid DL80 accepted");
        } catch(IllegalArgumentException expected){checked++;}
    }

    private static void memory() {
        long hash=0xcbf29ce484222325L,prime=1099511628211L;
        for(String word:new String[]{"à","vais","je"}) {
            for(byte b:word.getBytes(StandardCharsets.UTF_8))hash=(hash^(b&255))*prime;
            hash*=prime;
        }
        byte[] word="Paris".getBytes(StandardCharsets.UTF_8);
        ByteBuffer b=ByteBuffer.allocate(16+24+2+word.length);
        b.putInt(0x444c3830).putInt(1).putInt(word.length+2).putInt(0);
        b.putLong(hash&Long.MAX_VALUE).putInt(12).putInt((240<<24)|1).putInt(0);
        b.putShort((short)10).putShort((short)0).put((byte)0).put((byte)word.length).put(word).flip();
        DialogueMemory d=new DialogueMemory(b,0);
        DialogueMemory.Match m=d.best("Demain je vais à","");
        check(m!=null && m.word.equals("Paris") && m.depth==3 && m.confidence==240 && m.count==10,"match");
        check(d.best("vais à","")==null && d.best("je vais à","z")==null,"incomplete key");
        b.putLong(16,(((hash&Long.MAX_VALUE)^'p')*prime)|Long.MIN_VALUE);
        // The second fixture has a different key. Build its own directory,
        // just as when loading another read-only dictionary from the APK.
        d=new DialogueMemory(b.asReadOnlyBuffer(),0);
        check(d.best("je vais à","pa").word.equals("Paris") && d.best("je vais à","po")==null,
                "physical prefix does not match the wrong continuation");
        b.putLong(16,hash&Long.MAX_VALUE);
        bad(b,1);
        bad(ByteBuffer.allocate(15),0);
        b.putInt(4,Integer.MAX_VALUE);
        bad(b,0);
        b.putInt(4,1).putInt(28,0xffffffff);
        check(new DialogueMemory(b,0).best("Je vais à","")==null,"out-of-bounds offset");
        b.putInt(28,(240<<24)|1).put(41,(byte)64);
        check(new DialogueMemory(b,0).best("Je vais à","")==null,"truncated word");
    }
    public static void main(String[] args) {
        memory();
        TypingExtras.Clips c=new TypingExtras.Clips();
        for(String bad:new String[]{"",null,"  ","code 3926","０１２３","x".repeat(161)})
            check(!c.add(bad,5),"invalid copy");
        check(c.current(10).isEmpty(),"empty");
        for(int i=0;i<11;i++)check(c.add("test "+i,100+i),"copy");
        check(c.current(120).size()==9 && c.current(120).get(8).equals("test 2"),"bounded");
        c.add("test 2",125);
        check(c.current(125).size()==9 && c.current(125).get(0).equals("test 2"),"deduplicated");
        check(c.current(180103).size()==8 && c.remaining(180103)==1,"oldest expiry");
        check(c.current(180124).size()==1 && c.current(180125).isEmpty(),"exact expiry");
        c.add("hello",200000);c.clear();
        check(c.current(200000).isEmpty(),"clear");
        for(String s:new String[]{"MERCI","Thanks","teşekkürler","Danke","gracias","grazie","谢谢","감사합니다","ありがとう"})
            check("🙏".equals(TypingExtras.emoji(s)),s);
        check(TypingExtras.emoji("merci bien")==null && TypingExtras.emoji("merc")==null,"exact hint");
        TypingExtras.Cursor cursor=new TypingExtras.Cursor();
        check(cursor.steps(1,0,true)==1 && cursor.steps(1,55,true)==1 && cursor.steps(1,110,true)==2,"fast");
        check(cursor.steps(1,170,true)==1 && cursor.steps(1,180,true)==1,"pause");
        check(cursor.steps(-1,195,true)==-1 && cursor.steps(-1,205,true)==-1 && cursor.steps(-2,215,true)==-4,"reverse");
        check(cursor.steps(1,220,false)==1 && cursor.steps(0,221,true)==0,"disabled or vertical");
        System.out.println("RELEASE_380_OK "+checked);
    }
}
