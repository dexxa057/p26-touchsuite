"""Run established typing and swipe fixtures, varying only the old ngram file."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import runpy, tempfile, sys
from measure import LANGS, change


def replay(source,data,ablation):
    suite=runpy.run_path(str(source/'scripts/verify_v3_audit.py'))
    run=suite['run']
    with tempfile.TemporaryDirectory() as tmp:
        work=Path(tmp)
        suite['prepare_java'](work)
        cp='out:'+suite['ANDROID_JAR']
        decoder=work/'GlideDecoder.java'
        if ablation:
            change(decoder,'contextLm=ContextualLanguageModel.load(ctx);','contextLm=ContextualLanguageModel.EMPTY;')
        tests=source/'tests'
        mix=runpy.run_path(str(tests/'language.py'))
        stress=work/'stress.tsv'
        with stress.open('w') as stream:
            for row in mix['synthetic']():print(*row,sep='\t',file=stream)
            for row in (tests/'holdout.tsv').read_text().splitlines()[1:]:print('holdout-'+row,file=stream)
        template=(tests/'device/bench/Measure.java').read_text()
        trials=template[template.index('    private String wordTrials'):template.index('                long start=System.nanoTime();')]
        trials=trials.replace('private String wordTrials','static void wordTrials').replace('sample_dict_', 'dict_').replace(
            'getTargetContext().getAssets().open(name)','new java.io.FileInputStream("android/assets/"+name)')
        # Use the same path generator also with a real, non-empty context.
        sourcecode="""package com.zinwa.p26touch;
import java.util.*;
import java.nio.file.*;
import android.content.Context;
public class Trace375 {
    static int mask,layout=0;
    static List<String> contexts;
"""+trials.replace('        int n=0,',r'''
        if(!sweep) {
            entries.clear();
            for(String line:contexts){
                String[] r=line.split("\t",-1);
                String letters=PassportLayout.stripToAsciiLetters(r[2]);
                if(letters.matches("[a-z]{3,12}"))entries.add(r[2]+"\t"+letters+"\t"+r[0]+"\t"+r[1]);
            }
        }
        int n=0,''')+r"""
                List<String> words=decoder.decodeGlide(x,y,count,sweep?"":parts[2],sweep?"":parts[3]);
                System.out.println((sweep?"plain":"context")+"\t"+target+"\t"+String.join("|",words));
            }
        }
    }
    public static void main(String[] args) throws Exception {
        mask=Integer.getInteger("mask");
        Prefs.learn=false;
        Prefs.layout=layout;
        Prefs.scriptMode=mask==64?1:mask==128?2:mask==256?3:0;
        GlideDecoder decoder=GlideDecoder.get(new Context());
        for(int i=0;i<2000 && !decoder.isReady();i++)Thread.sleep(10);
        if(!decoder.isReady())throw new AssertionError("timeout");
        contexts=Files.readAllLines(Path.of(args[0]));
        wordTrials(decoder,true);
        if(mask<64)wordTrials(decoder,false);
    }
}
"""
        (work/'Trace375.java').write_text(sourcecode)
        run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(decoder),
             str(tests/'Probe.java'),'Trace375.java'],work)
        def runone(job):
            mask,langs=job
            target=work/str(mask)
            target.mkdir()
            for item in ('out','android'):(target/item).symlink_to(work/item)
            cmd=[suite['JAVA'],'-Xmx490m',f'-Dmask={mask}','-cp',cp]
            out=[]
            if langs:
                lines=run(cmd+['com.zinwa.p26touch.Probe',str(tests/'phrases.tsv'),
                               langs,'0' if ablation else '101081',str(stress)],target)
                for line in lines.splitlines():
                    if line.startswith('HUD\t'):continue
                    kind,test,raw,goal,value=line.split('\t')
                    out.append(('typing',goal,value))
            if mask in [1<<i for i in range(9)]:
                lang=LANGS[mask.bit_length()-1]
                for line in run(cmd+['com.zinwa.p26touch.Trace375',str(data/f'eval_{lang}.tsv')],target).splitlines():
                    out.append(tuple(line.split('\t')))
            return out
        jobs=[(1,'fr,holdout-fr'),(2,'en,holdout-en'),(3,'fr,en'),(4,'tr'),(7,'mix,tech')]
        jobs += [(1<<i,'') for i in range(3,9)]
        with ThreadPoolExecutor(2) as pool:
            return [row for output in pool.map(runone,jobs) for row in output]


def compare(ref,variant):
    for group in ('typing','plain','context'):
        a=b=n=changed=0
        for (k,y,p),(k2,y2,q) in zip(ref,variant,strict=True):
            assert k==k2 and y==y2
            if k!=group:continue
            n+=1
            changed+=p!=q
            if k=='typing':
                a+=p==y
                b+=q==y
            else:
                a+=y.lower() in p.lower().split('|')
                b+=y.lower() in q.lower().split('|')
        if group=='plain':assert n==10800
        if group=='typing':assert n==5200
        print(group,n,'baseline',a,'variant',b,'changed',changed,flush=True)


if __name__=='__main__':
    base=Path(sys.argv[1]).resolve()
    reference=replay(base/'ref',base/'data',False)
    print('ngram ablation')
    compare(reference,replay(base/'ref',base/'data',True))
    if (base/'candidate/android/assets/rerank.idx').exists():
        print('candidate')
        compare(reference,replay(base/'candidate',base/'data',False))
