package com.zinwa.p26touch;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.Toast;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;

/** One SHA-256 pinned, opt-in multilingual model. Never hand a recording
 * or text to Android's default speech provider. */
final class OfflineVoice {
    static final int SIZE=32152673;
    private static final String HASH="818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7";
    private static final String MODEL="https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny-q5_1.bin";
    private static final AtomicBoolean fetching=new AtomicBoolean(),busy=new AtomicBoolean();
    private volatile boolean cancelled,stop;
    private final Handler main=new Handler(Looper.getMainLooper());
    private static native byte[] decode(String file,String lang,short[] pcm,int size);

    private static File model(Context c) { return new File(c.getNoBackupFilesDir(),"whisper-tiny-q5.bin"); }
    static boolean ready(Context c) { return Prefs.isUserUnlocked(c) && model(c).length()==SIZE; }
    static boolean permitted(Context c) {
        return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
    }
    static boolean valid(File file) throws Exception {
        if(file.length()!=SIZE)return false;
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)) {
            byte[] buf=new byte[65536];
            for(int n;(n=in.read(buf))!=-1;)sha.update(buf,0,n);
        }
        byte[] digest=sha.digest();
        for(int i=0;i<digest.length;i++)
            if((digest[i]&255)!=Integer.parseInt(HASH.substring(i*2,i*2+2),16))return false;
        return true;
    }

    private static void download(Context context,Consumer<Integer> progress) throws Exception {
        File target=model(context),part=new File(target+".part");
        HttpsURLConnection http=(HttpsURLConnection)new URL(MODEL).openConnection();
        http.setConnectTimeout(15000);
        http.setReadTimeout(30000);
        try {
            if(http.getResponseCode()!=200 || !"https".equals(http.getURL().getProtocol()))throw new IOException();
            try(InputStream in=http.getInputStream();FileOutputStream out=new FileOutputStream(part)) {
                byte[] buf=new byte[65536];
                int total=0,last=-1;
                for(int n;(n=in.read(buf))!=-1;){
                    total+=n;
                    if(total>SIZE)throw new IOException();
                    out.write(buf,0,n);
                    int pct=(int)(total*100L/SIZE);
                    if(pct!=last){progress.accept(pct);last=pct;}
                }
                out.getFD().sync();
            }
            if(!valid(part) || !part.renameTo(target))throw new IOException();
        } finally {
            http.disconnect();
            if(part.exists())part.delete();
        }
    }

    static void configure(Activity a,Button button) {
        if(!Prefs.isUserUnlocked(a)){button.setEnabled(false);return;}
        button.setEnabled(!fetching.get()&&!busy.get());
        button.setText(!ready(a)?R.string.download380:R.string.remove380);
        button.setOnClickListener(v->{
            if(ready(a)){
                new AlertDialog.Builder(a).setMessage(R.string.remove380)
                        .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,i)->{
                            if(!busy.get() && !model(a).delete())
                                Toast.makeText(a,R.string.failed380,Toast.LENGTH_SHORT).show();
                            configure(a,button);
                        }).show();
                return;
            }
            if(!fetching.compareAndSet(false,true))return;
            button.setEnabled(false);
            Context app=a.getApplicationContext();
            new Thread(()->{
                try {
                    download(app,pct->a.runOnUiThread(()->button.setText("Whisper Tiny   "+pct+" %")));
                } catch(Exception failure) {
                    a.runOnUiThread(()->Toast.makeText(app,R.string.failed380,Toast.LENGTH_LONG).show());
                } finally {
                    fetching.set(false);
                    a.runOnUiThread(()->{if(!a.isDestroyed())configure(a,button);});
                }
            },"P26-model").start();
        });
    }

    static String transcribe(File file,String lang,short[] pcm,int size) throws Exception {
        if(!valid(file))throw new IOException("Unexpected voice model");
        System.loadLibrary("p26dictation");
        byte[] raw=decode(file.getAbsolutePath(),lang,pcm,size);
        return raw==null?"":new String(raw,StandardCharsets.UTF_8).trim();
    }
    void stop(){stop=true;}
    void cancel(){cancelled=true;stop=true;}
    void record(Context c,String lang,Runnable processing,Consumer<String> complete) {
        if(!permitted(c) || !ready(c) || !busy.compareAndSet(false,true)){
            complete.accept("");return;
        }
        File file=model(c);
        new Thread(()->{
            short[] pcm=new short[16000*20];
            String result="";
            try {
                int channel=AudioFormat.CHANNEL_IN_MONO,format=AudioFormat.ENCODING_PCM_16BIT;
                int min=AudioRecord.getMinBufferSize(16000,channel,format);
                if(min<0)throw new IOException();
                AudioRecord mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        16000,channel,format,Math.max(min*2,8192));
                int total=0,voiced=0;
                try {
                    if(cancelled)return;
                    mic.startRecording();
                    long until=SystemClock.elapsedRealtime()+20000;
                    while(!stop && total<pcm.length && SystemClock.elapsedRealtime()<until){
                        int n=mic.read(pcm,total,Math.min(1600,pcm.length-total));
                        if(n<=0)throw new IOException();
                        for(int i=total;i<total+n;i++)if(Math.abs((int)pcm[i])>300)voiced++;
                        total+=n;
                    }
                    mic.stop();
                } finally {mic.release();}
                if(total>=8000 && voiced>160 && !cancelled){
                    main.post(()->{if(!cancelled)processing.run();});
                    result=transcribe(file,lang,pcm,total);
                }
            } catch(Exception | LinkageError failure) {
                result="";
            } finally {
                Arrays.fill(pcm,(short)0);
                busy.set(false);
                String text=result;
                main.post(()->{if(!cancelled)complete.accept(text);});
            }
        },"P26-dictation").start();
    }
}
