package com.zinwa.p26touch;

import android.content.Context;
import java.io.*;
import java.util.zip.CRC32;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.AbstractList;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import com.zinwa.p26touch.GlideDecoder.WordEntry;

/** Immutable numeric dictionary over the mapped WD73 files. The cache is bounded
 * and races only ever replace an immutable, equivalent spelling. */
final class CompactWords {
    private static final int WIDTH=8;
    private static native int build(ByteBuffer[] files,int[] meta,int[] maps,int[] order,
        int[] limits,int[] cells,int[] ordinals,ByteBuffer rows,float[] distances,float[] bonuses);
    final File cache;
    boolean cached;
    final ByteBuffer[] files=new ByteBuffer[9];
    final int[] meta,maps,order,limits=new int[29],cells=new int[26*26*24+1],ordinals;
    ByteBuffer rows;
    final int count;
    final long opened,allocated,indexed,ready;
    final Slice all;
    final Slice[] buckets=new Slice[26];
    final int[] readings=new int[65536],next;
    private final AtomicReferenceArray<WordEntry> decoded;

    private void readWords(Context ctx,int mask,int start,int stride) throws IOException {
        for(int i=start;i<files.length;i+=stride)if((mask&(1<<i))!=0)
            files[i]=ModelData.open(ctx,"words_"+Prefs.LANG_CODES[i]+".idx");
    }

    CompactWords(Context ctx,int mask,float[] distances,float[] bonuses) throws IOException {
        if(Integer.bitCount(mask)>=4) {
            FutureTask<Void> odd=new FutureTask<>(()->{readWords(ctx,mask,1,2);return null;});
            new Thread(odd,"P26-words").start();
            readWords(ctx,mask,0,2);
            try { odd.get(); }
            catch(InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException(interrupted);
            } catch(ExecutionException failure) { throw new IOException(failure.getCause()); }
        } else readWords(ctx,mask,0,1);
        int n=0;
        for(int i=0;i<9;i++) if((mask&(1<<i))!=0) {
            ByteBuffer file=files[i];
            int size=file.getInt(4);
            if(file.getInt(0)!=0x57443733 || size<=0 || size>(i<6?36000:22000))
                throw new IOException("Invalid WD73");
            n+=size;
        }
        opened=System.nanoTime();
        File dir=null;
        if(n>=100000)try {dir=ctx.getCacheDir();} catch(RuntimeException ignored) {}
        cache=dir==null?null:new File(dir,"swipe-373.bin");
        meta=new int[(n+1)*WIDTH];
        maps=new int[4*Integer.highestOneBit(n*3/2)];
        order=new int[n*2];
        ordinals=new int[n];
        ByteBuffer table=ByteBuffer.allocateDirect(n*88);
        allocated=System.nanoTime();
        count=build(files,meta,maps,order,limits,cells,ordinals,table,distances,bonuses);
        indexed=System.nanoTime();
        if(count==0 || limits[28]<=0)throw new IOException("Dictionary build failed");
        table.limit(limits[28]*88);
        rows=table.slice();
        decoded=new AtomicReferenceArray<>(n+1);
        all=new Slice(0,count);
        for(int i=0;i<26;i++) buckets[i]=new Slice(n+limits[i],limits[i+1]-limits[i]);
        next=(mask&(Prefs.LANG_ZH|Prefs.LANG_JA))==0 ? null : new int[n+1];
        if(next!=null)for(int i=count-1;i>=0;i--) {
            int id=order[i];
            if((meta[WIDTH*id+3]&(Prefs.LANG_ZH|Prefs.LANG_JA))==0)continue;
            int k=meta[WIDTH*id+5]&65535;
            next[id]=readings[k];
            readings[k]=id;
        }
        ready=System.nanoTime();
    }

    // One app-private cache, containing only public template coordinates.
    // The fingerprint covers the layout, key sequence, language mask, order
    // and every scoring field before in-place expansion. It never includes
    // personal entries. An invalid cache always falls back to full expansion.
    private static native boolean compatible(ByteBuffer rows,ByteBuffer saved);
    long signature(float[] cx,float[] cy) {
        CRC32 crc=new CRC32();
        ByteBuffer geometry=ByteBuffer.allocate(4*53);
        geometry.putInt(373);
        for(float x:cx)geometry.putFloat(x);
        for(float y:cy)geometry.putFloat(y);
        crc.update(geometry.array());
        crc.update(rows.duplicate());
        return crc.getValue();
    }
    ByteBuffer restore(long key) {
        if(cache==null || cache.length()!=16L+rows.capacity())return null;
        try(FileInputStream in=new FileInputStream(cache)) {
            ByteBuffer file=in.getChannel().map(FileChannel.MapMode.READ_ONLY,0,in.getChannel().size());
            if(file.getLong()!=key)return null;
            long expected=file.getLong();
            ByteBuffer contents=file.slice();
            CRC32 crc=new CRC32();
            crc.update(file);
            if(expected!=crc.getValue() || !compatible(rows,contents))return null;
            cached=true;
            return contents;
        } catch(IOException | RuntimeException ignored) {return null;}
    }
    void save(long key) {
        if(cache==null)return;
        Thread writer=new Thread(()->{
            File tmp=null;
            try {
                tmp=File.createTempFile("paths-",".tmp",cache.getParentFile());
                CRC32 crc=new CRC32();
                crc.update(rows.duplicate());
                try(FileOutputStream stream=new FileOutputStream(tmp)) {
                    FileChannel c=stream.getChannel();
                    ByteBuffer header=ByteBuffer.allocate(16);
                    header.putLong(key).putLong(crc.getValue()).flip();
                    while(header.hasRemaining())c.write(header);
                    ByteBuffer data=rows.duplicate();
                    while(data.hasRemaining())c.write(data);
                }
                Files.move(tmp.toPath(),cache.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } catch(IOException | RuntimeException ignored) {
                if(tmp!=null)tmp.delete();
            }
        },"p26-public-template-cache");
        writer.setDaemon(true);
        writer.start();
    }

    private static final ThreadLocal<byte[]> scratch=ThreadLocal.withInitial(()->new byte[256]);
    private static String text(ByteBuffer b,int size) {
        byte[] raw=scratch.get();
        b.get(raw,0,size);
        return new String(raw,0,size,StandardCharsets.UTF_8);
    }

    WordEntry word(int id) {
        WordEntry e=decoded.get(id);
        if(e!=null)return e;
        for(int k=id;k!=0;k=meta[k*WIDTH+1]) {
            int pos=meta[k*WIDTH],lang=pos>>>24;
            ByteBuffer f=files[lang].duplicate();
            f.position(pos&0xffffff);
            int freq=f.get()&255,flags=f.get()&255,len=f.get()&255;
            String display=text(f,len&127);
            if(e!=null) e.mergeBaseLang(display,freq,lang,(flags&64)!=0);
            else {
                String lower=(flags&128)!=0?text(f,f.get()&255):display;
                String ascii=(len&128)!=0?text(f,f.get()&255):lower;
                e=new WordEntry(display,lower,ascii,GlideDecoder.collapse(ascii),freq,lang,false,(flags&64)!=0);
            }
        }
        e.arcLen=Float.intBitsToFloat(meta[id*WIDTH+2]);
        decoded.set(id,e);
        return e;
    }

    WordEntry find(String key,boolean folded) {
        int hash=key.hashCode()*0x9e3779b9,mask=maps.length/2-1;
        int i=(hash^(hash>>>16))&mask,offset=folded?mask+1:0;
        for(int id;(id=maps[offset+i])!=0;i=(i+1)&mask) {
            WordEntry e=word(id);
            if(key.equals(folded?e.ascii:e.lower))return e;
        }
        return null;
    }

    final class Slice extends AbstractList<WordEntry> {
        final int start,size;
        Slice(int start,int size){this.start=start;this.size=size;}
        @Override public int size(){return size;}
        @Override public WordEntry get(int i){
            if(i<0||i>=size)throw new IndexOutOfBoundsException();
            return word(order[start+i]);
        }
        boolean surface(int i,char first) {return meta[WIDTH*order[start+i]+7]==first;}
        boolean prefix(int i,int bits,int mask,int min,int max) {
            int k=WIDTH*order[start+i];
            int len=(meta[k+3]>>>16)&255;
            return len>=min && len<=max && (meta[k+6]&mask)==bits;
        }
        boolean typo(int i,int langMask,int min,int max,int letters,int diff) {
            int k=WIDTH*order[start+i],data=meta[k+3];
            int len=(data>>>16)&255;
            return (data&langMask)!=0 && len>=min && len<=max &&
                    Integer.bitCount(letters^meta[k+4])<=diff;
        }
    }

    static int prefixBits(String word) {
        int bits=0;
        for(int i=0;i<Math.min(3,word.length());i++)bits|=word.charAt(i)<<(8*i);
        return bits;
    }
    static int prefixMask(String word){return (1<<(8*Math.min(3,word.length())))-1;}
}
