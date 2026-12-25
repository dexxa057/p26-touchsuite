"""Measure after one and two physical letters, and language re-detection.
The compiler uses each checkout's own implementation and signature."""
from pathlib import Path
import runpy,sys,tempfile
suite=runpy.run_path('scripts/verify_v3_audit.py')
run=suite['run']
with tempfile.TemporaryDirectory() as tmp:
    w=Path(tmp)
    suite['prepare_java'](w)
    cp='out:'+suite['ANDROID_JAR']
    current=(w/'WindowModel.java').exists()
    src=r'''package com.zinwa.p26touch;
import java.nio.file.*;
import java.util.*;
import android.content.Context;

public final class Prefixes {
    public static void main(String[] args) throws Exception {
        int mask=Integer.getInteger("mask");
        Prefs.learn=false;
        Prefs.scriptMode=0;
        Context c=new Context();
        GlideDecoder decoder=GlideDecoder.get(c);
        for(int i=0;i<2000 && !decoder.isReady();i++)Thread.sleep(10);
        if(!decoder.isReady())throw new AssertionError("timeout");
        if(mask==511) {
            String[] samples={"bonjour je voudrais envoyer un message","hello could you please send me",
                "merhaba bugün burada siz nasılsınız","hallo ich möchte eine nachricht senden",
                "hola quiero escribir un mensaje ahora","ciao vorrei scrivere un messaggio oggi"};
            int[] switched=new int[5];
            for(int i=0;i<6;i++)for(int j=0;j<6;j++)if(i!=j) {
                String history=samples[i],left="un";
                String[] words=samples[i].split(" ");
                left=words[words.length-1];
                decoder.predictNextWords(words[words.length-2],left,false,history,false,false);
                int step=0;
                for(String right:samples[j].split(" ")) {
                    step++;
                    history+=" "+right;
                    decoder.predictNextWords(left,right,false,history,false,false);
                    if(decoder.getPreferredSpellLangIdx(c)==j)break;
                    left=right;
                }
                switched[Math.min(4,step)]++;
            }
            System.out.println("switch 1,2,3,>=4 or unresolved "+Arrays.toString(switched));
            return;
        }
        int[] tested=new int[3], hit=new int[3], center=new int[3];
        for(String line:Files.readAllLines(Path.of(args[0]))) {
            String[] r=line.split("\\t",-1);
            String raw=PassportLayout.stripToAsciiLetters(r[2]);
            if(raw.length()<=2)continue;
            for(int i=0;i<=2;i++) {
                List<String> picks=i==0?decoder.predictNextWords(r[0],r[1],false,r[3],false,false):
                    decoder.predictPrefix(raw.substring(0,i),r[0],r[1],false,false,HISTORY);
                tested[i]++;
                if(picks.stream().anyMatch(r[2]::equalsIgnoreCase))hit[i]++;
                if(picks.size()==3 && picks.get(1).equalsIgnoreCase(r[2]))center[i]++;
            }
        }
        System.out.printf("%s n=%d top1=%s top3=%s%n",Path.of(args[0]).getFileName(),tested[0],
            Arrays.toString(center),Arrays.toString(hit));
    }
}'''
    (w/'Prefixes.java').write_text(src.replace(',HISTORY',',r[3]' if current else ''))
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out','Prefixes.java'],w)
    data=Path(sys.argv[1]).resolve()
    for i,lang in enumerate('fr en tr de es it switch'.split()):
        mask=511 if i==6 else 1<<i
        cmd=[suite['JAVA'],'-Xmx650m','-Dmask='+str(mask),'-cp',cp,'com.zinwa.p26touch.Prefixes']
        print(run(cmd+[str(data/f'eval_{lang}.tsv')],w).strip(),flush=True)
