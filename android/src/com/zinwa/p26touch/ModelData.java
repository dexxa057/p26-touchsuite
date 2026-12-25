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
            return stream.getChannel().map(FileChannel.MapMode.READ_ONLY,fd.getStartOffset(),fd.getLength());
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
}
