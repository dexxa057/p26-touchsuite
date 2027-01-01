package com.zinwa.p26touch;

import android.content.Context;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;

/** Score the complete final list, after OB74 and GR74, before HUD formatting. */
final class FinalRanker {
    static final int WIDTH=112;
    private final ShortlistRanker trees;
    private static FinalRanker common, italian;

    // FR/EN/ZH/KO/JA retain the original v3.7.4 order, even when
    // selected in parallel with a language that uses the second pass.
    static synchronized FinalRanker load(Context c,String lang) {
        try {
            switch(lang) {
                case "tr": case "de": case "es":
                    if(common==null)common=new FinalRanker(ModelData.open(c,"rerank_shared.idx"));
                    return common;
                case "it":
                    if(italian==null)italian=new FinalRanker(ModelData.open(c,"rerank_it.idx"));
                    return italian;
                default:return null;
            }
        } catch(java.io.IOException | IllegalArgumentException missing) {
            return null;
        }
    }

    FinalRanker(ByteBuffer input) {
        trees=new ShortlistRanker(input,WIDTH);
    }

    private static boolean in(String word,String choices) {
        return !word.isEmpty() && choices.contains(" "+word+" ");
    }

    private static boolean ends(String w,String... forms) {
        for(String suffix:forms)if(w.endsWith(suffix))return true;
        return false;
    }

    // These are soft, learned signals. They never prescribe a rewrite.
    private static int type(int lang,String s) {
        switch(lang) {
        case 2:
            if(in(s," bir bu o şu her bazı "))return 1;
            if(in(s," ben sen biz siz onlar "))return 2;
            if(ends(s,"yorum","yorsun","yor","yoruz","siniz","yordu","acak","ecek"))return 3;
            if(ends(s,"dan","den","tan","ten","da","de","ta","te","la","le"))return 4;
            if(ends(s,"mak","mek"))return 5;
            if(ends(s,"lar","ler"))return 6;
            if(in(s," mı mi mu mü "))return 7;
            break;
        case 3:
            if(in(s," der die das den dem des ein eine einen einer einem mein seine ihre kein "))return 1;
            if(in(s," ich du er sie es wir ihr man "))return 2;
            if(in(s," bin ist sind war habe hat haben kann muss wird werden bist "))return 3;
            if(in(s," in im zu mit auf am um für von nach aus bei zum zur "))return 4;
            if(s.endsWith("en"))return 5;
            if(s.startsWith("ge") && s.endsWith("t"))return 6;
            if(ends(s,"st","ung","heit","lich"))return 7;
            break;
        case 4: case 5:
            if(in(s,lang==4?" la el los las un una unos unas este esta mis sus su ":" il lo la i le gli un una uno del della "))return 1;
            if(in(s,lang==4?" yo tú él ella ellos nosotros usted ":" io tu lui lei noi voi loro "))return 2;
            if(in(s,lang==4?" soy es son era está están ha he han hay ":" sono è era ha ho hai hanno essere "))return 3;
            if(in(s,lang==4?" con de por para en a al sobre del sin ":" con di per in a al da su del senza "))return 4;
            if(ends(s,"ar","er","ir","ire","ere","are"))return 5;
            if(ends(s,"ado","ido","ada","ida","ato","uto","ito","ata"))return 6;
            if(ends(s,"ndo","mente"))return 7;
            break;
        }
        return 0;
    }

    private static int number(int l,String s) {
        if(l==3 && in(s," wir ihr sind waren "))return 1;
        if(l==5)return ends(s,"i","e")?1:0;
        if(l==2)return ends(s,"lar","ler")?1:0;
        return l==4 ? (s.endsWith("s")?1:0):0;
    }

    static void features(int lang,List<String> words,WindowModel.State w,SequenceModel seq,float[][] output) {
        SequenceModel.State r=w.recurrent;
        // Score all twelve AFTER generation. The original arrays still refer
        // to the order before propose(), including when it inserted a word.
        seq.score(r,lang,words);
        int a=type(lang,w.last), b=w.previous.isEmpty()?0:type(lang,w.previous);
        int lastNumber=a==1?number(lang,w.last):0;
        float peak=-Float.MAX_VALUE;
        for(int i=0;i<12;i++)
            if(r.ids[4*SequenceModel.STEPS+i]%1536!=0)peak=Math.max(peak,r.scores[i]);
        for(int i=0;i<12;i++) {
            String s=words.get(i);
            float[] x=output[i];
            Arrays.fill(x,0);
            int raw=-1,original=-1;
            for(int j=0;j<12;j++)if(w.original[j].equals(s)) {raw=j;break;}
            if(raw>=0) {
                System.arraycopy(w.features[raw],0,x,0,64);
                for(int j=0;j<12;j++)if(r.order[j]==raw) {original=j;break;}
                if(original<0)throw new IllegalStateException("Invalid candidate permutation");
                int slot=w.best[raw];
                x[64]=(float)w.sources[0][slot];
                x[65]=(float)w.sources[1][slot];
                x[66]=(float)w.sources[2][slot];
                x[67]=Math.max(0,x[1]-x[64]-x[65]-x[66]);
                x[68]=w.ranks[original];
                x[69]=w.ranks[original]-w.ranks[2];
                x[70]=original;
            } else {
                // A genuinely new spelling has no raw row. Copy only context.
                x[20+lang]=1;
                x[3]=12;
                x[11]=s.length();
                for(int j=5;j<=10;j++)x[j]=w.features[0][j];
                x[68]=-15; x[69]=-10; x[70]=12;
            }
            x[71]=i;
            x[72]=raw<0?1:0;
            x[73]=i-original;
            int id=r.ids[4*SequenceModel.STEPS+i]%1536;
            if(id!=0) {
                x[74]=1;
                x[75]=r.scores[i];
                x[76]=r.scores[i]-peak;
                x[77]=x[75]-(float)Math.log(Math.max(x[0],1e-8f));
                for(int k=0;k<r.used;k++) {
                    int v=r.votes[k];
                    if((v&2047)!=id)continue;
                    x[78]++;
                    x[79]=Math.max(x[79],v>>>16);
                    x[80]=Math.max(x[80],(v>>>11&15)+1);
                    x[81]=Math.max(x[81],(v>>>15)&1);
                }
            }
            x[82]=r.used;
            x[83]=w.ranks[2]-w.ranks[3];
            x[84]=w.ranks[0]-w.ranks[2];
            x[85]=x[0]/Math.max(1e-8f,w.features[r.order[2]][0]);
            x[86]=x[1]/Math.max(1e-8f,w.features[r.order[2]][1]);
            for(int k=64;k<=67;k++)if(x[k]>1e-7f)x[87]++;
            int c=type(lang,s);
            x[88]=a; x[89]=b; x[90]=c;
            x[91]=a*8+c;
            x[93]=number(lang,s);
            x[92]=a==1 && lastNumber==x[93]?1:0;
            x[94]=a==3 && (c==5 || c==6)?1:0;
            x[95]=a==2 && c==3?1:0;
            x[96]=a==4 && c==1?1:0;
            // Unused columns for other languages stay at zero.
            x[102]=lang==2 && a==5 && c==3?1:0;
            x[103]=s.charAt(0)==w.last.charAt(0)?1:0;
            x[104]=s.charAt(s.length()-1)==w.last.charAt(w.last.length()-1)?1:0;
            x[105]=ends(s,"a","o","e","i")?1:0;
            x[106]=x[75]-x[68];
            x[107]=s.indexOf('\'')>=0?1:0;
            x[108]=x[8]>1 && x[14]==0?1:0;
            x[109]=x[0]>0 && x[74]>0 && x[87]>0?1:0;
            x[110]=x[1]/Math.max(1e-8f,x[2]);
            x[111]=x[80]+x[76];
        }
    }

    // Keep the user's centre choice. Stable insertion preserves existing
    // order on ties. The first pass has finished using the score buffer.
    void order(List<String> words,float[][] rows,float[] scores) {
        boolean ready=trees.batch(rows,1,scores);
        for(int i=1;i<12;i++) {
            String s=words.get(i);
            float score=ready?scores[i]:trees.score(rows[i]);
            int j=i;
            while(j>1 && scores[j-1]<score) {
                scores[j]=scores[j-1];
                words.set(j,words.get(j-1));
                j--;
            }
            words.set(j,s);
            scores[j]=score;
        }
    }
}
