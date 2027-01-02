package com.zinwa.p26touch;

import java.util.List;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Release384 {
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private static void ribbon(){
        RibbonSession r=new RibbonSession();
        List<String> trio=List.of("demain","ici","ensemble");
        r.reject("viens","","ici");
        check(r.next("viens",trio,false).get(1).equals("demain"),"undo demotion");
        check(r.next("allez",trio,false).equals(trio),"no transfer");
        for(int i=0;i<4;i++)r.commit("other","token");
        check(r.next("viens",trio,false).equals(trio),"expires");
        r.reject("viens","","ici");
        r.clear();
        check(r.next("viens",trio,false).equals(trio),"end editor");
        List<String> old=List.of("matin","manger","marche");
        List<String> changed=List.of("manger","manche","manuel");
        r.stable("le","ma",old);
        check(r.stable("le","man",changed).get(1).equals("manger"),"centre");
        r.stable("le","ma",old);
        check(r.stable("le","man",changed,true).get(1).equals("manche"),"correction");
        r.stable("le","ma",old);
        check(r.stable("le","man",List.of("manger","man","manche")).get(1).equals("man"),"literal");
        r.stable("le","ma",old);
        check(r.stable("la","man",changed).get(1).equals("manche"),"new context");
        r.reject("le","man","manche");
        check(r.stable("le","man",changed).get(1).equals("manger"),"cancel completion");
    }
    private static void trace(){
        GestureTrace g=new GestureTrace(),copy=new GestureTrace();
        g.start(.2f,.15f);
        g.move(.2f,.15f,6);g.move(.2f,.15f,8);g.move(.2f,.15f,80);
        g.move(.5f,.2f,20);g.move(.5f,.2f,11);
        g.finish(.5f,.2f);
        copy.copyFrom(g);g.start(.2f,.15f);
        check(g.stopCount==0 && copy.stopCount==2,"reset/retain anchors");
        check(copy.pause[copy.stops[0]]==94 && copy.pause[copy.stops[1]]==11,"timing");
    }
    public static void main(String[] args) throws Exception {
        Path assets=Path.of(args[0]);
        EmojiCatalog c=new EmojiCatalog(Files.newInputStream(assets.resolve("emoji.txt")),value->true);
        EmojiSearch index=new EmojiSearch(Files.newInputStream(assets.resolve("emoji_search.dat")),c.byId.size());
        for (String q:"sun soleil SOLEIL güneş GUNES sonne sol sole 太阳 태양 太陽 taiyang taiyou taeyang xodid".split(" ")){
            List<String[]> hits=index.lookup(c,q);
            check(!hits.isEmpty() && hits.get(0)[0].equals("☀️"),"sun "+q);
            check(hits.stream().distinct().count()==hits.size(),"duplicate "+q);
        }
        check(index.lookup(c,"solei").stream().anyMatch(a->a[0].equals("🌞")),"prefix");
        check(index.lookup(c,"SUN with face").stream().anyMatch(a->a[0].equals("🌞")),"compound");
        check(index.lookup(c,"cœur").stream().anyMatch(a->a[0].equals("❤️")),"ligature");
        check(index.lookup(c,"mdr").get(0)[0].equals("😂"),"alias");
        check(index.lookup(c,"zzzxxqq").isEmpty() && index.lookup(c," ").isEmpty(),"empty");
        check(index.lookup(c,"a").size()>60,"pages");
        check(index.lookup(c,"wave").stream().anyMatch(a->a.length>1),"tones");
        EmojiCatalog subset=new EmojiCatalog(Files.newInputStream(assets.resolve("emoji.txt")),s->s.equals("☀️"));
        check(index.lookup(subset,"sun").size()==1,"filtered serials");
        try{
            new EmojiSearch(new ByteArrayInputStream(new byte[24]),1926);
            throw new AssertionError("bad header");
        }catch(IOException expected){}
        ribbon();trace();
        System.out.println("EMOJI_SEARCH_OK languages=9 families="+c.byId.size()+" SESSION_OK TRACE_OK");
    }
}
