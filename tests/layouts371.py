"""10,000 synthetic cases, three physical scan maps. Report errors per map."""
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import csv, tempfile, runpy
import language, multilingual

here=Path(__file__).resolve().parent
suite=runpy.run_path(str(here.parent/'scripts/verify_v3_audit.py'))
run=suite['run']
with tempfile.TemporaryDirectory() as temp:
    work=Path(temp)
    suite['prepare_java'](work)
    cp='out:'+suite['ANDROID_JAR']
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(here/'Probe.java')],work)
    data=list(language.synthetic())
    for lang in multilingual.SOURCES: data.extend(multilingual.rows(lang))
    assert len(data)==10000
    masks={1:'fr',2:'en',4:'tr',7:'mix,tech',8:'de',16:'es',32:'it'}
    (work/'empty').touch()
    with (work/'input.tsv').open('w') as f:
        csv.writer(f,delimiter='\t',lineterminator='\n').writerows(data)
    def exercise(args):
        layout,mask=args
        out=run([suite['JAVA'],'-Xmx512m',f'-Dlayout={layout}',f'-Dmask={mask}','-cp',cp,
                 'com.zinwa.p26touch.Probe','empty',masks[mask],'101081','input.tsv'],work)
        totals=Counter()
        for row in out.splitlines():
            group,kind,raw,expected,actual=row.split('\t')
            totals['cases']+=1
            totals[kind]+=1
            if expected!=actual:
                totals['miss-'+kind]+=1
                if totals['miss-'+kind]<=3: print(layout,group,raw,expected,actual,flush=True)
        print(layout,masks[mask],dict(totals),flush=True)
        return totals
    with ThreadPoolExecutor(3) as pool:
        stats=sum(pool.map(exercise,[(i,m) for i in range(3) for m in masks]),Counter())
    print(dict(stats))
    assert stats['cases']==30000 and stats['miss-conserver']==stats['miss-corriger']==0
