package com.zinwa.p26touch;

import android.content.Context;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

public final class Parity375 {
    public static void main(String[] args) throws Exception {
        Path fits=Path.of(args[0]);
        for(String kind:new String[]{"shared","separate","candidate"}) {
            byte[] binary=Files.readAllBytes(fits.resolve(kind+".fr75"));
            for(int lang=0;lang<9;lang++) {
                String code=Prefs.LANG_CODES[lang];
                FinalRanker ranker=kind.equals("candidate")?FinalRanker.load(new Context(),code):
                    new FinalRanker(ByteBuffer.wrap(binary),lang);
                if(ranker==null)throw new AssertionError("Package model not available");
                ByteBuffer dev=ByteBuffer.wrap(Files.readAllBytes(fits.resolve("dev_"+code+".bin")))
                                         .order(ByteOrder.LITTLE_ENDIAN);
                float[][] x=new float[12][FinalRanker.WIDTH];
                int n=0,base=0,hits=0,gain=0,loss=0;
                List<String> numbered=new ArrayList<>();
                for(int i=0;i<12;i++)numbered.add(String.valueOf(i));
                while(dev.hasRemaining()) {
                    dev.getInt();
                    int y=dev.getInt();
                    for(float[] row:x)for(int j=0;j<row.length;j++)row[j]=dev.getFloat();
                    List<String> words=new ArrayList<>(numbered);
                    ranker.order(words,x);
                    if(!words.get(0).equals("0") || new HashSet<>(words).size()!=12)
                        throw new AssertionError("Invalid centre suggestion or duplicate");
                    boolean a=y>=0 && y<3,b=words.subList(0,3).contains(String.valueOf(y));
                    n++;
                    if(a)base++;
                    if(b)hits++;
                    if(a&&!b)loss++;
                    if(!a&&b)gain++;
                }
                System.out.printf("%s %s %d %d %d %d %d%n",kind,code,n,base,hits,gain,loss);
            }
            for(int offset:new int[]{0,4,8,12,16,116}) {
                ByteBuffer bad=ByteBuffer.wrap(binary.clone()).order(ByteOrder.LITTLE_ENDIAN);
                bad.putInt(offset,-1);
                try {
                    new FinalRanker(bad,0);
                    throw new AssertionError("Accepted invalid field "+offset);
                } catch(IllegalArgumentException expected) { }
            }
        }
    }
}
