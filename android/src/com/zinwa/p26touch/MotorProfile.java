package com.zinwa.p26touch;

import java.io.*;
import java.util.Locale;

/** Bounded counters per layout. No words, raw paths, timestamps or text history on disk. */
final class MotorProfile {
    static final String FILE="motor-v1.bin";
    private static final int SIZE=26*26+26+1;
    private final int[][] counts=new int[3][SIZE];
    private final int[][] offsets=new int[3][5];

    private static int feature(String raw,String corrected) {
        String a=raw.toLowerCase(Locale.ROOT), b=corrected.toLowerCase(Locale.ROOT);
        if(a.length()<3 || !a.matches("[a-z]+")) return -1;
        if(b.indexOf(' ')>0 && b.replace(" ","").equals(a)) return SIZE-1;
        if(!b.matches("[a-z]+")) return -1;
        int n=0;
        while(n<a.length() && n<b.length() && a.charAt(n)==b.charAt(n)) n++;
        if(a.length()==b.length() && n<a.length() && a.regionMatches(n+1,b,n+1,a.length()-n-1))
            return (a.charAt(n)-'a')*26+b.charAt(n)-'a';
        if(a.length()==b.length()+1 && n>0 && a.charAt(n)==a.charAt(n-1)
                && a.substring(n+1).equals(b.substring(n))) return 676+a.charAt(n)-'a';
        return -1;
    }
    synchronized boolean observe(int layout,String raw,String corrected,int interval) {
        int f=feature(raw,corrected);
        if(f<0 || layout<0 || layout>=3) return false;
        int[] row=counts[layout];
        row[f]=Math.min(32,row[f]+1);
        if(interval>=20 && interval<=500) {
            int[] o=offsets[layout];
            o[4]=o[4]==0 ? interval : (o[4]*7+interval)/8;
        }
        return true;
    }
    synchronized int bonus(int layout,String typed,String target) {
        if(layout<0 || layout>=3) return 0;
        int f=feature(typed,target);
        if(f<0 || counts[layout][f]<3) return 0;
        int pace=offsets[layout][4];
        return Math.min(24,counts[layout][f]*(pace>0 && pace<100 ? 5 : 4));
    }
    synchronized boolean trace(int layout,float dx,float dy) {
        if(layout<0 || layout>=3 || !(Math.abs(dx)<.1f && Math.abs(dy)<.1f)) return false;
        int[] row=offsets[layout];
        int n=Math.min(15,row[2]);
        row[0]=(row[0]*n+Math.round(dx*10000))/(n+1);
        row[1]=(row[1]*n+Math.round(dy*10000))/(n+1);
        row[2]=n+1;
        return true;
    }
    synchronized float offset(int layout,int axis) {
        if(layout<0 || layout>=3 || offsets[layout][2]<4) return 0;
        return Math.max(-.024f,Math.min(.024f,offsets[layout][axis]/20000f));
    }
    synchronized void clear() {
        for(int[] row:counts) java.util.Arrays.fill(row,0);
        for(int[] row:offsets) java.util.Arrays.fill(row,0);
    }
    synchronized void load(File dir) {
        if(dir==null) return;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(new File(dir,FILE))))) {
            if(in.readInt()!=0x50333701) return;
            for(int[] row:counts) for(int i=0;i<row.length;i++) row[i]=Math.min(32,in.readUnsignedByte());
            for(int[] row:offsets) for(int i=0;i<row.length;i++) row[i]=in.readShort();
        } catch(IOException e) { clear(); }
    }
    synchronized void save(File dir) {
        if(dir==null) return;
        File tmp=new File(dir,FILE+".tmp");
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            out.writeInt(0x50333701);
            for(int[] row:counts) for(int v:row) out.writeByte(v);
            for(int[] row:offsets) for(int v:row) out.writeShort(v);
        } catch(IOException e) { tmp.delete(); return; }
        if(!tmp.renameTo(new File(dir,FILE))) tmp.delete();
    }
}
