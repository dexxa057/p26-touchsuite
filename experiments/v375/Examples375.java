package com.zinwa.p26touch;

import android.content.Context;
import java.io.*;
import java.util.*;
import java.nio.*;
import java.nio.file.*;

public final class Examples375 {
    public static void main(String[] args) throws Exception {
        int lang=Integer.parseInt(args[0]);
        String code=Prefs.LANG_CODES[lang];
        NextRanker.Index index=NextRanker.Index.load(new Context(),code);
        WindowModel model=index.window;
        if(model==null || model.sequence==null || model.skip==null)throw new AssertionError("Model missing");
        float[][] rows=new float[12][FinalRanker.WIDTH];
        ByteBuffer record=ByteBuffer.allocate(4*12*FinalRanker.WIDTH+8).order(ByteOrder.LITTLE_ENDIAN);
        List<String> groups=Arrays.asList("tatoeba","dialogue","massive","korean");
        for(String split:new String[]{"train","dev"}) {
            String name=split+"_"+code;
            int n=0,hit=0,top=0;
            try(OutputStream stream=new BufferedOutputStream(Files.newOutputStream(Path.of(args[2],name+".bin")))) {
                for(String line:Files.readAllLines(Path.of(args[1],name+".tsv"))) {
                    String[] fields=line.split("\\t",-1);
                    List<String> words=model.predict(lang,fields[0],fields[1],fields[3],12,false,rows);
                    if(words.size()!=12 || new HashSet<>(words).size()!=12)throw new AssertionError("bad candidates");
                    // Only compare to the label AFTER finishing all 12 rows.
                    int label=words.indexOf(fields[2]),domain=groups.indexOf(fields[4]);
                    if(domain<0)throw new AssertionError("unknown source");
                    if(label>=0) {hit++; if(label<3)top++;}
                    record.clear();
                    record.putInt(domain);
                    record.putInt(label);
                    for(int i=0;i<rows.length;i++) {
                        if(rows[i][71]!=i || rows[i][20+lang]!=1)throw new AssertionError("row mismatch");
                        for(float x:rows[i]) {
                            if(!Float.isFinite(x))throw new AssertionError("invalid input");
                            record.putFloat(x);
                        }
                    }
                    stream.write(record.array());
                    n++;
                }
            }
            System.out.printf("%s %d top3=%d top12=%d%n",name,n,top,hit);
        }
    }
}
