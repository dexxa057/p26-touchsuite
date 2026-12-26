package com.zinwa.p26touch;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

final class ModelData {
    static ByteBuffer open(Context ctx,String asset) throws IOException {
        try (AssetFileDescriptor fd=ctx.getAssets().openFd(asset);
             FileInputStream stream=fd.createInputStream()) {
            return decode(stream.getChannel().map(FileChannel.MapMode.READ_ONLY,fd.getStartOffset(),fd.getLength()));
        } catch(FileNotFoundException compressed) {
            if(!asset.startsWith("words_") && !"lexicon.idx".equals(asset)
                    && !"outputs.idx".equals(asset))throw compressed;
            try(InputStream input=ctx.getAssets().open(asset)) {
                return dictionary(input);
            }
        }
    }

    static int find(ByteBuffer data,int start,int n,long key) {
        int lo=0, hi=n-1;
        while(lo<=hi) {
            int m=(lo+hi)>>>1;
            long v=data.getLong(start+8*m);
            if(v<key) lo=m+1;
            else if(v>key) hi=m-1;
            else return m;
        }
        return -1;
    }

    private static native boolean expand(ByteBuffer input,ByteBuffer output,int start,int count,int width);
    private static native boolean expandColumns(ByteBuffer input,ByteBuffer output,int[] spans);

    private static ByteBuffer columns(ByteBuffer b) throws IOException {
        if(b.limit()<12 || b.limit()>9*1024*1024)throw new IOException("Invalid SC74 input");
        int size=b.getInt(4),n=b.getInt(8);
        if(size<8 || size>8*1024*1024 || (n!=2 && n!=3) || b.limit()<=12+n*12)
            throw new IOException("Invalid SC74 header");
        int[] spans=new int[n*3];
        int end=0;
        b.position(12);
        for(int i=0;i<spans.length;i+=3) {
            int start=spans[i]=b.getInt(),count=spans[i+1]=b.getInt(),width=spans[i+2]=b.getInt();
            if(start<end || start>=size || width<3 || width>8 || count<1 || count>(size-start)/width)
                throw new IOException("Invalid SC74 range");
            end=start+count*width;
        }
        ByteBuffer plain=ByteBuffer.allocateDirect(size);
        if(b.isDirect())try {
            if(!expandColumns(b,plain,spans))throw new IOException("Invalid SC74 data");
            return plain.asReadOnlyBuffer();
        } catch(UnsatisfiedLinkError unavailable) { /* Java decoder below. */ }
        byte[] raw=inflate(b,size);
        int pos=0;
        for(int i=0;i<spans.length;i+=3) {
            int start=spans[i],count=spans[i+1],width=spans[i+2];
            plain.put(raw,pos,start-pos);
            for(int j=0;j<count;j++)for(int k=0;k<width;k++)plain.put(raw[start+k*count+j]);
            pos=start+width*count;
        }
        plain.put(raw,pos,size-pos);
        return plain.flip().asReadOnlyBuffer();
    }

    // Keep dense weights and context keys out of DEFLATE. The library may
    // be unavailable on non-ARM hosts. Both readers restore the same bytes.
    static ByteBuffer decode(ByteBuffer source) throws IOException {
        ByteBuffer b=source.slice();
        if(b.remaining()>=4 && b.getInt(0)==0x53433734)return columns(b);
        if(b.remaining()<4 || b.getInt(0)!=0x535a3734)return b;
        if(b.remaining()<20)throw new EOFException("Missing section header");
        int size=b.getInt(4),start=b.getInt(8),count=b.getInt(12),width=b.getInt(16);
        if(size<8 || size>8*1024*1024 || start<8 || start>=size || b.limit()<=20+start ||
                b.limit()>9*1024*1024 || (width!=3 && width!=6) || count<1 || count>(size-start)/width)
            throw new IOException("Invalid section size");
        ByteBuffer plain=ByteBuffer.allocateDirect(size);
        if(b.isDirect())try {
            if(!expand(b,plain,start,count,width))throw new IOException("Invalid section data");
            return plain.asReadOnlyBuffer();
        } catch(UnsatisfiedLinkError unavailable) { /* Java decoder below. */ }
        b.position(20).limit(20+start);
        plain.put(b);
        b.limit(b.capacity());
        byte[] columns=inflate(b,size-start);
        for(int i=0;i<count;i++)for(int k=0;k<width;k++)plain.put(columns[k*count+i]);
        plain.put(columns,count*width,columns.length-count*width);
        return plain.flip().asReadOnlyBuffer();
    }

    private static byte[] inflate(ByteBuffer b,int size) throws IOException {
        byte[] columns=new byte[size];
        java.util.zip.Inflater codec=new java.util.zip.Inflater();
        try {
            codec.setInput(b);
            int offset=0;
            while(offset<columns.length) {
                int n=codec.inflate(columns,offset,columns.length-offset);
                if(n==0)throw new EOFException("Incomplete compressed section");
                offset+=n;
            }
            if(!codec.finished())throw new IOException("Overlong section");
        } catch(java.util.zip.DataFormatException corrupt) {
            throw new IOException("Invalid compressed section",corrupt);
        } finally {codec.end();}
        return columns;
    }

    // AssetInputStream.available() is the uncompressed length at offset zero.
    static ByteBuffer dictionary(InputStream input) throws IOException {
        int size=input.available();
        if(size<8 || size>8*1024*1024)throw new IOException("Invalid dictionary size");
        ByteBuffer data=ByteBuffer.allocateDirect(size);
        byte[] chunk=new byte[32768];
        while(data.hasRemaining()) {
            int n=input.read(chunk,0,Math.min(chunk.length,data.remaining()));
            if(n<=0)throw new EOFException("Truncated dictionary");
            data.put(chunk,0,n);
        }
        if(input.read()!=-1)throw new IOException("Overlong dictionary");
        return data.flip().asReadOnlyBuffer();
    }
}
