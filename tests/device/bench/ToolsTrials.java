package com.zinwa.p26touch;

import android.content.Context;
import android.os.SystemClock;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Locale;

/** Runs only under the test UID. The test APK has neither network nor microphone permission. */
public final class ToolsTrials {
    public static void verifySwipe(GlideDecoder decoder,GestureTrace trace,int mask) {
        String[] phrases={"tu me dis","can you please","ben de bu","ich bin ein","voy a la","io sono un",
                "我 想 要","나는 지금 집에","あ り が"};
        String context=phrases[Integer.numberOfTrailingZeros(mask)];
        String[] words=context.split(" ");
        List<String> base=List.copyOf(decoder.decodeTrace(trace,words[1],words[2],false,false));
        List<String> ranked=decoder.decodeInContext(trace,words[1],words[2],context,false,false);
        if(base.size()!=ranked.size() || (!base.isEmpty() && !base.get(0).equals(ranked.get(0)))
                || !ranked.containsAll(base) || !base.containsAll(ranked))
            throw new AssertionError("Context changed Swipe winner or candidate set");
    }

    public static String run(Context c) throws Exception {
        if(OfflineVoice.permitted(c) || OfflineVoice.ready(c)) throw new AssertionError("Unexpected permission/model");
        File model=File.createTempFile("sample",".bin",c.getCacheDir());
        try {
            if(OfflineVoice.valid(model))throw new AssertionError("Truncated model accepted");
            try(InputStream in=c.getAssets().open("tiny.bin"); OutputStream out=new FileOutputStream(model)){
                byte[] buf=new byte[65536];
                for(int n;(n=in.read(buf))!=-1;)out.write(buf,0,n);
            }
            short[] pcm;
            try(InputStream audio=c.getAssets().open("sample.pcm")) {
                byte[] raw=audio.readAllBytes();
                if(raw.length%2!=0 || raw.length>640000 || raw.length<16000)throw new IOException("PCM");
                pcm=new short[raw.length/2];
                ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
            }
            long start=SystemClock.elapsedRealtime();
            String text=OfflineVoice.transcribe(model,"fr",pcm,pcm.length);
            long elapsed=SystemClock.elapsedRealtime()-start;
            String words=text.toLowerCase(Locale.ROOT);
            if(!words.contains("bonjour") || !words.contains("route") || !words.contains("minute"))
                throw new AssertionError("Synthetic voice test: "+text);
            try(RandomAccessFile f=new RandomAccessFile(model,"rw")){f.write(0);}
            if(OfflineVoice.valid(model))throw new AssertionError("Corruption not detected");
            return "OFFLINE_VOICE_OK ms="+elapsed+" synthetic="+text+"\n";
        } finally { model.delete(); }
    }
}
