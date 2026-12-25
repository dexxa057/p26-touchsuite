"""Reproduce the candidate-recall diagnostic. Work on a private copy of the decoder."""
from pathlib import Path
import runpy,sys,tempfile
here=Path(__file__).resolve().parent
args=[a for a in sys.argv[2:] if a not in ('--trees','--twelve')]
root=Path(args[0]).resolve() if args else here.parent
data=Path(sys.argv[1]).resolve()
suite=runpy.run_path(str(root/'scripts/verify_v3_audit.py'))
run=suite['run']
with tempfile.TemporaryDirectory() as work:
    w=Path(work)
    suite['prepare_java'](w)
    cp='out:'+suite['ANDROID_JAR']
    if '--trees' in sys.argv:
        ranker=w/'NextRanker.java'
        original=ranker.read_text()
        assert original.count('if(network!=null) {')==1
        ranker.write_text(original.replace('if(network!=null) {','if(false) {'))
        run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(ranker)],w)
    d=w/'GlideDecoder.java'
    source=d.read_text()
    marker='List<String> ranked=ranker.rank(langIdx,a,b,contextLm,snap.byLower);'
    assert source.count(marker)==1
    window='base=lm.supplement.window.predict(langIdx,p2,p1,history,12);'
    if window not in source:
        window=window.replace('history,12','history,6')
    if '--twelve' in sys.argv and ('--trees' in sys.argv or window not in source):
        raise ValueError('The twelve-candidate diagnostic requires an active LM74 model')
    if '--trees' in sys.argv:
        source=source.replace('&& lm.supplement.window!=null','&& false')
    elif window in source:
        # Observe a wider pool separately, leaving the three displayed words unchanged.
        pool='lm.supplement.window.predict(langIdx,p2,p1,history,12)' if '--twelve' in sys.argv and 'history,6' in window else 'base'
        source=source.replace(window,window+'\n                Coverage.pool.addAll('+pool+');')
    d.write_text(source.replace(marker,marker+'\n                Coverage.pool.addAll(ranked);'))
    (w/'Coverage.java').write_text('''package com.zinwa.p26touch;
import java.nio.file.*;
import java.util.*;
import android.content.Context;
public final class Coverage {
    static Set<String> pool=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    public static void main(String[] args) throws Exception {
        int mask=Integer.getInteger("mask");
        Prefs.learn=false;
        Prefs.scriptMode=mask==64?1:mask==128?2:mask==256?3:0;
        GlideDecoder decoder=GlideDecoder.get(new Context());
        for(int i=0;i<2000 && !decoder.isReady();i++)Thread.sleep(10);
        if(!decoder.isReady())throw new AssertionError("timeout");
        boolean chars=mask==64 || mask==256;
        for(String file:args) {
            int n=0,one=0,three=0,candidate=0,combined=0,full=0;
            for(String line:Files.readAllLines(Path.of(file))) {
                String[] row=line.split("\\t",-1);
                pool.clear();
                List<String> result=chars?decoder.predictNextWords(row[1],row[0]+row[1],false,row[3].replace(" ",""),false,false):
                    decoder.predictNextWords(row[0],row[1],false,row[3],false,false);
                if(result.size()!=3)throw new AssertionError("invalid result");
                n++;
                if(result.get(1).equalsIgnoreCase(row[2]))one++;
                if(result.stream().anyMatch(row[2]::equalsIgnoreCase))three++;
                if(pool.contains(row[2]))candidate++;
                if(pool.size()==32)full++;
                pool.addAll(result);
                if(pool.contains(row[2]))combined++;
            }
            System.out.printf("%s n=%d top1=%d top3=%d pool=%d union=%d full=%d%n",
                Path.of(file).getFileName(),n,one,three,candidate,combined,full);
        }
        System.exit(0);
    }
}
''')
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(d),'Coverage.java'],w)
    for i,lang in enumerate('fr en tr de es it zh ko ja'.split()):
        cmd=[suite['JAVA'],'-Xmx650m','-Dmask='+str(1<<i),'-cp',cp,'com.zinwa.p26touch.Coverage']
        files=[str(data/(prefix+lang+'.tsv')) for prefix in ('eval_','chat_test_')]
        print(run(cmd+files,w).strip(),flush=True)
