package com.zinwa.p26touch;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/** The target is compared only after all features are computed by production code. */
public final class RankSamples374 {
    public static void main(String[] args) throws Exception {
        int lang=Integer.parseInt(args[0]);
        String code=Prefs.LANG_CODES[lang];
        Path folder=Path.of(args[1]), models=Path.of(args[2]);
        NextRanker.Index prior=new NextRanker.Index(ByteBuffer.wrap(Files.readAllBytes(
            Path.of(args[3],"context_"+code+".idx"))),null);
        WindowModel model=new WindowModel(ByteBuffer.wrap(Files.readAllBytes(
            models.resolve("predict_"+code+".idx"))),prior,null);
        float[][] features=new float[12][ShortlistRanker.WIDTH];
        ByteBuffer record=ByteBuffer.allocate(4*12*ShortlistRanker.WIDTH+8).order(ByteOrder.LITTLE_ENDIAN);
        try(OutputStream stream=new BufferedOutputStream(Files.newOutputStream(models.resolve(code+".data")))) {
            for(String line:Files.readAllLines(folder.resolve("calibrate_"+code+".tsv"))) {
                String[] fields=line.split("\\t",-1);
                List<String> options=model.generate(lang,"","",fields[1],features);
                if(options.size()!=12)throw new AssertionError("incorrect pool size");
                record.clear();
                record.putInt(Integer.parseInt(fields[0]));
                record.putInt(options.indexOf(fields[2]));
                for(float[] row:features)for(float x:row)record.putFloat(x);
                stream.write(record.array());
            }
        }
    }
}
