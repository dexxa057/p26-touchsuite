package com.zinwa.p26touch;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Offline CLDR index. A family id is a line number in emoji.txt, even on a
 * device whose font does not support all the variants. No query history. */
final class EmojiSearch {
    private static final Pattern MARKS=Pattern.compile("[\\u0300-\\u036f]");
    private static final Pattern SEPARATORS=Pattern.compile("[^\\p{L}\\p{N}]+");
    private final String[] keys;
    private final int[] offsets;
    private final char[] postings;
    private final int families;

    EmojiSearch(InputStream stream,int size) throws IOException {
        families=size;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(stream,32768))) {
            if(in.readInt()!=0x454d3834 || in.readInt()!=size)throw new IOException("Emoji index mismatch");
            int n=in.readInt(),count=0;
            if(n<=0 || n>100000)throw new IOException("Bad emoji key count");
            keys=new String[n];
            offsets=new int[n+1];
            char[] values=new char[n*2];
            byte[] token=new byte[1024];
            for(int i=0;i<n;i++){
                int length=in.readUnsignedShort(),matches=in.readUnsignedShort();
                if(length==0 || length>token.length || matches<1 || matches>size || count+matches>500000)
                    throw new IOException("Bad emoji row");
                in.readFully(token,0,length);
                keys[i]=new String(token,0,length,StandardCharsets.UTF_8);
                if(i>0 && keys[i-1].compareTo(keys[i])>=0)throw new IOException("Bad emoji order");
                if(count+matches>values.length)values=Arrays.copyOf(values,values.length*2);
                for(int j=0;j<matches;j++){
                    char post=in.readChar();
                    if((post&2047)>=size || (post>>11)>5)throw new IOException("Bad emoji family");
                    values[count++]=post;
                }
                offsets[i+1]=count;
            }
            if(in.read()!=-1)throw new IOException("Trailing emoji data");
            postings=Arrays.copyOf(values,count);
        }
    }

    static String normalize(String input){
        String lower=input.toLowerCase(Locale.ROOT).replace("œ","oe").replace("æ","ae")
                .replace("ß","ss").replace('ı','i');
        String base=MARKS.matcher(Normalizer.normalize(lower,Normalizer.Form.NFD)).replaceAll("");
        return SEPARATORS.matcher(Normalizer.normalize(base,Normalizer.Form.NFC)).replaceAll(" ").trim();
    }
    private void score(String token,int[] bucket){
        int at=Arrays.binarySearch(keys,token);
        for(int i=at<0?~at:at;i<keys.length && keys[i].startsWith(token);i++){
            int exact=i==at?16:0;
            for(int j=offsets[i];j<offsets[i+1];j++){
                int id=postings[j]&2047;
                bucket[id]=Math.max(bucket[id],exact+1+(postings[j]>>11));
            }
        }
    }

    List<String[]> lookup(EmojiCatalog catalog,String input){
        String query=normalize(input);
        List<String[]> result=new ArrayList<>();
        if(query.isEmpty())return result;
        int[] scores=new int[families], term=new int[families];
        score(query,scores);
        if(query.indexOf(' ')>=0){
            int[] sum=new int[families];
            for(String token:query.split(" ")){
                Arrays.fill(term,0);
                score(token,term);
                for(int j=0;j<families;j++)sum[j]=term[j]==0?-10000:sum[j]+term[j];
            }
            for(int j=0;j<families;j++)scores[j]=scores[j]*1024+Math.max(0,sum[j]);
        }
        int count=0;
        for(int j=0;j<families;j++)if(scores[j]>0 && catalog.byId.get(j)!=null)
            term[count++]=(scores[j]<<11)|(2047-j);
        Arrays.sort(term,0,count);
        while(count>0)result.add(catalog.byId.get(2047-(term[--count]&2047)));
        return result;
    }
}
