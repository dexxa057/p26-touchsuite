"""Replay all compact index lookups in the actual Java readers against the old formats."""
import runpy
import tempfile
from pathlib import Path

root=Path(__file__).resolve().parents[1]
suite=runpy.run_path(str(root/'scripts/verify_v3_audit.py'))
codec=runpy.run_path(str(root/'scripts/compact374.py'))
run=suite['run']
with tempfile.TemporaryDirectory() as tmp:
    work=Path(tmp)
    suite['prepare_java'](work)
    codec['convert'](root/'android/assets',work/'original',True)
    cp='out:'+suite['ANDROID_JAR']
    source=work/'CompactCheck.java'
    source.write_text(r"""package com.zinwa.p26touch;
import java.io.*;
import java.util.*;
import java.lang.reflect.Method;
import java.nio.*;
import java.nio.file.*;
import android.content.Context;

public class CompactCheck {
    static Method method(Class<?> cls,String name,Class<?>... params) throws Exception {
        Method m=cls.getDeclaredMethod(name,params);
        m.setAccessible(true);
        return m;
    }
    static ByteBuffer original(String name) throws Exception {
        return ByteBuffer.wrap(Files.readAllBytes(Path.of("original",name)));
    }
    static void check(boolean ok) {
        if(!ok)throw new AssertionError();
    }
    static int dict(GlideDecoder.Tier2Lexicon lex,ByteBuffer base,String lang) throws Exception {
        int count=0;
        try(BufferedReader reader=Files.newBufferedReader(Path.of("android/assets/dict_"+lang+".tsv"))) {
            for(String line;(line=reader.readLine())!=null;) {
                String s=line.substring(0,line.indexOf('\t')).trim().toLowerCase(Locale.ROOT);
                long hash=GlideDecoder.Tier2Lexicon.hash64(s,0,s.length());
                long key=hash&0xffffffffffffL;
                int page=268+4*(int)(hash>>>48);
                short expected=0;
                for(int i=base.getInt(page);i<base.getInt(page+4);i++) {
                    long record=base.getLong(268+65537*4+8*i);
                    if((record>>>16)==key) {expected=(short)(record&0x3f3f);break;}
                }
                check(lex.getRawMask(s)==expected);
                count++;
            }
        }
        return count;
    }

    public static void main(String[] args) throws Exception {
        Context c=new Context();
        Method row=method(WindowModel.class,"row",long.class);
        Method meta=method(WindowModel.class,"metadata",int.class);
        Method first=method(WindowModel.class,"first",int.class);
        Method after=method(WindowModel.class,"after",int.class,int.class);
        Method handle=method(NextRanker.Index.class,"handle",int.class,int.class);
        GlideDecoder.Tier2Lexicon lex=GlideDecoder.Tier2Lexicon.open(c,63,6);
        ByteBuffer base=original("lexicon.idx");
        int words=0, contexts=0, predictions=0;
        for(String lang:"fr en tr de es it zh ko ja".split(" ")) {
            if(!lang.equals("zh") && !lang.equals("ko") && !lang.equals("ja"))
                words+=dict(lex,base,lang);
            String name="context_"+lang+".idx";
            NextRanker.Index old=new NextRanker.Index(original(name),null);
            NextRanker.Index now=new NextRanker.Index(ModelData.open(c,name),null);
            check(now.packed && !old.packed && now.n==old.n);
            for(int page=20;page<20+4096*4;page+=4) {
                for(int i=old.data.getInt(page);i<old.data.getInt(page+4);i++) {
                    int h=(int)handle.invoke(now,page,i);
                    check(old.offset(i)==now.offset(h) && old.baseCount(i)==now.baseCount(h));
                    check(old.offset(i+1)==now.offset(h)+now.baseCount(h)+((h>>>4)&15));
                    contexts++;
                }
            }
            name="predict_"+lang+".idx";
            ByteBuffer src=original(name).order(ByteOrder.LITTLE_ENDIAN);
            WindowModel model=new WindowModel(ModelData.open(c,name));
            int dir=32+src.getInt(24),index=dir+4097*4;
            for(int p=0;p<4096;p++) {
                for(int i=src.getInt(dir+4*p);i<src.getInt(dir+4*p+4);i++) {
                    int offset=index+8*i;
                    long key=((long)p<<32)|(src.getInt(offset)&0xffffffffL);
                    int r=(int)row.invoke(model,key);
                    int a=(int)first.invoke(model,r);
                    check(a==(src.getInt(offset+4)&0xfffff));
                    check((int)after.invoke(model,r,a)==(src.getInt(offset+12)&0xfffff));
                    check((int)meta.invoke(model,r)==(src.getInt(offset+4)&0xfff00000));
                    predictions++;
                }
            }
        }
        System.out.printf("PACKED_374_OK words=%d contexts=%d predictions=%d%n",words,contexts,predictions);
    }
}""")
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',source.name],work)
    print(run([suite['JAVA'],'-Xmx512m','-cp',cp,'com.zinwa.p26touch.CompactCheck'],work).strip())
