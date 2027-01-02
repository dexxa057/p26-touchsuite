package com.zinwa.p26touch;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

/** Ask the production Java reader to find and decode every DL83 record,
 * then compare it with its DL80 training row, including both spellings. */
public final class Packed383 {
    public static void main(String[] args) throws Exception {
        Method find=DialogueMemory.class.getDeclaredMethod("row",long.class);
        Method number=DialogueMemory.class.getDeclaredMethod("number",int.class);
        find.setAccessible(true);
        number.setAccessible(true);
        int checked=0;
        try(ZipFile apk=new ZipFile(args[0])){
            for(int i=0;i<Prefs.LANG_CODES.length;i++){
                String name="dialogue_"+Prefs.LANG_CODES[i]+".idx";
                ByteBuffer source=ByteBuffer.wrap(Files.readAllBytes(Path.of(args[1],name)));
                byte[] raw;
                try(java.io.InputStream in=apk.getInputStream(apk.getEntry("assets/"+name))){raw=in.readAllBytes();}
                ByteBuffer data=ByteBuffer.wrap(raw);
                int rows=source.getInt(4);
                if(data.getInt(0)!=0x444c3833 || rows!=data.getInt(4))throw new AssertionError(name);
                DialogueMemory packed=new DialogueMemory(data,i);
                int next=16+4097*4+10*rows;
                for(int r=0;r<rows;r++){
                    int original=16+24*r;
                    int at=(int)find.invoke(packed,source.getLong(original));
                    if(at!=next)throw new AssertionError("directory "+name+" "+r);
                    long total=(long)number.invoke(packed,at);
                    long a=(long)number.invoke(packed,(int)(total>>>32));
                    long b=(long)number.invoke(packed,(int)(a>>>32));
                    int start=(int)(b>>>32);
                    if((int)total!=source.getInt(original+8) || (int)a!=(source.getShort(original+20)&65535)
                            || (int)b!=(source.getShort(original+22)&65535) ||
                            data.getInt(start)!=source.getInt(original+12) ||
                            ((int)b!=0 && data.getInt(start+4)!=source.getInt(original+16)))
                        throw new AssertionError("payload "+name+" "+r);
                    next=start+((int)b==0?4:8);
                    checked++;
                }
                if(!data.position(next).equals(source.position(16+24*rows)))throw new AssertionError("pool "+name);
            }
        }
        System.out.println("PACKED_383_OK "+checked);
    }
}
