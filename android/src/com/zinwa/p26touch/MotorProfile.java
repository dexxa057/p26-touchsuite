package com.zinwa.p26touch;

import java.io.*;
import java.util.Locale;

/** Bounded counters per layout. No words, raw paths, timestamps or text history on disk. */
final class MotorProfile {
    static final String FILE="motor-v1.bin";
    private static final int OLD=26*26+26+1, SIZE=OLD+26*26;
    // 26 starting keys, two sides, each split by horizontal travel direction.
    private final int[][][] zones=new int[3][28*2][3];
    private final int[] changes=new int[3];
    private final int[][] counts=new int[3][SIZE];
    private final int[][] offsets=new int[3][5];

    private static int feature(String raw,String corrected) {
        String a=raw.toLowerCase(Locale.ROOT), b=corrected.toLowerCase(Locale.ROOT);
        if(a.length()<3 || !a.matches("[a-z]+")) return -1;
        if(b.indexOf(' ')>0 && b.replace(" ","").equals(a)) return OLD-1;
        if(!b.matches("[a-z]+")) return -1;
        int n=0;
        while(n<a.length() && n<b.length() && a.charAt(n)==b.charAt(n)) n++;
        if(a.length()==b.length() && n<a.length() && a.regionMatches(n+1,b,n+1,a.length()-n-1))
            return (a.charAt(n)-'a')*26+b.charAt(n)-'a';
        if(a.length()==b.length() && n+1<a.length() && a.charAt(n)==b.charAt(n+1)
                && a.charAt(n+1)==b.charAt(n) && a.regionMatches(n+2,b,n+2,a.length()-n-2))
            return OLD+(a.charAt(n)-'a')*26+a.charAt(n+1)-'a';
        if(a.length()==b.length()+1 && n>0 && a.charAt(n)==a.charAt(n-1)
                && a.substring(n+1).equals(b.substring(n))) return 676+a.charAt(n)-'a';
        return -1;
    }
    synchronized boolean observe(int layout,String raw,String corrected,int interval) {
        int f=feature(raw,corrected);
        if(f<0 || layout<0 || layout>=3) return false;
        int[] row=counts[layout];
        if(++changes[layout]>=128) {
            for(int i=0;i<row.length;i++) row[i]=3*row[i]/4;
            changes[layout]=0;
        }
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
    synchronized boolean trace(int layout,int key,float x,boolean right,float dx,float dy) {
        if(key<0 || key>=26 || !trace(layout,dx,dy)) return false;
        int direction=right ? 1 : 0;
        for(int zone:new int[]{key, x<.5f ? 26 : 27}) {
            int[] r=zones[layout][2*zone+direction];
            int n=Math.min(15,r[2]);
            r[0]=(r[0]*n+Math.round(dx*10000))/(n+1);
            r[1]=(r[1]*n+Math.round(dy*10000))/(n+1);
            r[2]=n+1;
        }
        return true;
    }
    synchronized float offset(int layout,int key,float x,boolean right,int axis) {
        if(layout<0 || layout>=3) return 0;
        int direction=right ? 1 : 0;
        int[] r=zones[layout][2*(x<.5f?26:27)+direction];
        if(key>=0 && key<26 && zones[layout][2*key+direction][2]>=4)
            r=zones[layout][2*key+direction];
        return r[2]<4 ? offset(layout,axis) : Math.max(-.024f,Math.min(.024f,r[axis]/20000f));
    }
    // Endpoint error can point in the opposite direction to the initial
    // contact error. Keep aggregates per key and direction for one editor.
    private final int[][][] ends=new int[3][52][3];
    synchronized void acceptEnd(int layout,int key,boolean right,float dx,float dy){
        if(layout<0 || layout>=3 || key<0 || key>=26 ||
                !(Math.abs(dx)<.08f && Math.abs(dy)<.08f))return;
        int[] row=ends[layout][2*key+(right?1:0)];
        int n=Math.min(15,row[2]);
        row[0]=(row[0]*n+Math.round(dx*10000))/(n+1);
        row[1]=(row[1]*n+Math.round(dy*10000))/(n+1);
        row[2]=n+1;
    }
    synchronized float endOffset(int layout,int key,boolean right,int axis,float fallback){
        if(layout<0 || layout>=3 || key<0 || key>=26)return fallback;
        int[] row=ends[layout][2*key+(right?1:0)];
        return row[2]<4?fallback:Math.max(-.024f,Math.min(.024f,row[axis]/20000f));
    }
    synchronized void forgetEnds(){
        for(int[][] layout:ends)for(int[] row:layout)java.util.Arrays.fill(row,0);
    }
    synchronized void clear() {
        forgetEnds();
        java.util.Arrays.fill(changes,0);
        for(int[][] layout:zones) for(int[] zone:layout) java.util.Arrays.fill(zone,0);
        for(int[] row:counts) java.util.Arrays.fill(row,0);
        for(int[] row:offsets) java.util.Arrays.fill(row,0);
    }
    synchronized void load(File dir) {
        if(dir==null) return;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(new File(dir,FILE))))) {
            int magic=in.readInt();
            if(magic!=0x50333701 && magic!=0x50333702) return;
            clear();
            for(int[] row:counts) for(int i=0;i<(magic==0x50333701 ? OLD : SIZE);i++) row[i]=Math.min(32,in.readUnsignedByte());
            for(int[] row:offsets) for(int i=0;i<row.length;i++) row[i]=in.readShort();
            if(magic==0x50333702) {
                for(int l=0;l<3;l++) changes[l]=in.readUnsignedByte();
                for(int[][] layout:zones) for(int[] zone:layout) for(int i=0;i<3;i++) zone[i]=in.readShort();
            }
        } catch(IOException e) { clear(); }
    }
    synchronized void save(File dir) {
        if(dir==null) return;
        File tmp=new File(dir,FILE+".tmp");
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            out.writeInt(0x50333702);
            for(int[] row:counts) for(int v:row) out.writeByte(v);
            for(int[] row:offsets) for(int v:row) out.writeShort(v);
            for(int n:changes) out.writeByte(n);
            for(int[][] layout:zones) for(int[] zone:layout) for(int v:zone) out.writeShort(v);
        } catch(IOException e) { tmp.delete(); return; }
        if(!tmp.renameTo(new File(dir,FILE))) tmp.delete();
    }
}
