package com.zinwa.p26touch;
import java.util.Random;
import java.util.Arrays;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
public class CheckSelection {
    // Visit every DL80 key. Checking the row, not just its predicted
    // spelling, detects collisions even for rows sharing a common answer.
    static int checkDirectories(Path assets) throws Exception {
        int checked=0;
        Method row=DialogueMemory.class.getDeclaredMethod("row",long.class);
        row.setAccessible(true);
        for(int lang=0;lang<Prefs.LANG_CODES.length;lang++) {
            Path file=assets.resolve("dialogue_"+Prefs.LANG_CODES[lang]+".idx");
            ByteBuffer data=ByteBuffer.wrap(Files.readAllBytes(file)).asReadOnlyBuffer();
            DialogueMemory memory=new DialogueMemory(data,lang);
            for(int i=0;i<data.getInt(4);i++) {
                int position=16+24*i;
                if((Integer)row.invoke(memory,data.getLong(position))!=position)
                    throw new AssertionError("Wrong dialogue row "+lang+" "+i);
                checked++;
            }
        }
        return checked;
    }

    static int checkContext(Path assets) throws Exception {
        Method build=ContextBridge.class.getDeclaredMethod("directory",ByteBuffer.class,int.class,int.class,int.class);
        Method lookup=ContextBridge.class.getDeclaredMethod("lookup",ByteBuffer.class,int[].class,long.class);
        build.setAccessible(true);
        lookup.setAccessible(true);
        int checked=0;
        for(String lang:Prefs.LANG_CODES)for(String stem:new String[]{"turns","bridge"}) {
            ByteBuffer data=ByteBuffer.wrap(Files.readAllBytes(assets.resolve(stem+"_"+lang+".idx"))).asReadOnlyBuffer();
            int n=data.getInt(8);
            int base=stem.equals("turns")?12:16+data.getInt(12);
            int stride=stem.equals("turns")?12:14;
            int[] slots=(int[])build.invoke(null,data,base,stride,n);
            for(int i=0;i<n;i++) {
                int position=base+stride*i;
                if((Integer)lookup.invoke(null,data,slots,data.getLong(position))!=position)
                    throw new AssertionError(stem+" row "+lang+" "+i);
                checked++;
            }
        }
        return checked;
    }

    static int[] top(double[] values,int first,int k) {
        Integer[] order=new Integer[values.length-first];
        for(int i=first;i<values.length;i++)order[i-first]=i;
        Arrays.sort(order,(i,j)->Double.compare(values[j],values[i]));
        return Arrays.stream(order).limit(k).mapToInt(i->i).toArray();
    }
    public static void main(String[] args) throws Exception {
        System.out.println("DIALOGUE_ROWS_OK "+checkDirectories(Path.of(args[0])));
        System.out.println("CONTEXT_ROWS_OK "+checkContext(Path.of(args[0])));
        System.loadLibrary("p26swipe");
        Method head=SequenceModel.class.getDeclaredMethod("selectHead",float[].class,int[].class);
        Method win=WindowModel.class.getDeclaredMethod("selectBest", double[].class,float[].class,double[].class,int[].class,int.class,int.class,double.class,double.class);
        win.setAccessible(true);head.setAccessible(true);
        Random r=new Random(382);
        for(int t=0;t<500;t++) {
            double[] ref=new double[1536];
            float[] logits=new float[1536];
            int[] actual=new int[13];
            for(int i=0;i<ref.length;i++)ref[i]=logits[i]=(t%2==0?r.nextFloat():r.nextInt(7))-4;
            if(!Boolean.TRUE.equals(head.invoke(null,logits,actual)) || !Arrays.equals(actual,top(ref,1,13)))throw new AssertionError("head "+t);
            int k=t%3==0?12:t%3==1?32:64,n=t%4==0?2109:t%4==1?16:16+r.nextInt(2094);
            ref=new double[n];
            double[] weights=new double[n],combined=new double[n];
            float[] x=new float[n];
            double blend=r.nextDouble(),factor=r.nextDouble();
            for(int i=2;i<n;i++) {
                weights[i]=t%3==0?r.nextInt(4):r.nextDouble();
                x[i]=t%3==0?r.nextInt(4):r.nextFloat();
                ref[i]=weights[i]*blend+x[i]*factor;
            }
            int[] result=new int[64];
            int got=(Integer)win.invoke(null,weights,x,combined,result,n,k,blend,factor);
            if(got!=Math.min(k,n-2)||!Arrays.equals(ref,combined)||!Arrays.equals(Arrays.copyOf(result,got),top(ref,2,k)))throw new AssertionError("best "+t);
        }
        System.out.println("SELECT_OK 1000");
    }
}
