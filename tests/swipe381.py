"""Paired contextual Swipe. Pass a reference checkout, the blind381 folder and an output CSV."""
import csv
from pathlib import Path
import runpy
import sys
import tempfile

ROOT=Path(__file__).resolve().parents[1]
LANGS='fr en tr de es it zh ko ja'.split()

def collect(src, data):
    suite=runpy.run_path(str(src/'scripts/verify_v3_audit.py'))
    run=suite['run']
    results={}
    with tempfile.TemporaryDirectory() as work:
        w=Path(work)
        suite['prepare_java'](w)
        cp='out:'+suite['ANDROID_JAR']
        run([suite['JAVAC'],'--release','11','-encoding','UTF-8','-cp',cp,'-d','out',
             str(ROOT/'tests/Swipe381.java')],w)
        for i,lang in enumerate(LANGS):
            out=run([suite['JAVA'],'-Xmx490m','-Dmask='+str(1<<i),'-cp',cp,
                     'com.zinwa.p26touch.Swipe381',str(data/f'blind_{lang}.tsv'),
                     str(ROOT/f'android/assets/dict_{lang}.tsv')],w)
            ranks=next(t[6:] for t in out.splitlines() if t.startswith('RANKS '))
            assert ranks and set(ranks)<=set('0123')
            results[lang]=ranks
            print(src.name,lang,len(ranks),ranks.count('1'),len(ranks)-ranks.count('0'),flush=True)
    return results

if __name__=='__main__':
    import argparse
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('paths',nargs=3,type=Path)
    parser.add_argument('--versions',type=int,nargs=2,default=(380,381))
    args=parser.parse_args()
    ref,data,path=[p.resolve() for p in args.paths]
    before,after=args.versions
    a,b=collect(ref,data),collect(ROOT,data)
    losses=[]
    with path.open('w',newline='') as f:
        writer=csv.writer(f,lineterminator='\n')
        writer.writerow(['lang','n',f'first_{before}',f'first_{after}',f'trio_{before}',f'trio_{after}',
                         'first_gains','first_losses','trio_gains','trio_losses'])
        for lang in LANGS:
            x,y=a[lang],b[lang]
            assert len(x)==len(y)>0
            pairs=list(zip(x,y))
            first=x.count('1'),y.count('1')
            trio=len(x)-x.count('0'),len(y)-y.count('0')
            writer.writerow([lang,len(x),*first,*trio,sum(i!='1' and j=='1' for i,j in pairs),
                             sum(i=='1' and j!='1' for i,j in pairs),sum(i=='0' and j!='0' for i,j in pairs),
                             sum(i!='0' and j=='0' for i,j in pairs)])
            if first[1]<first[0] or trio[1]<trio[0]:losses.append(lang)
    if losses:raise SystemExit('Contextual Swipe regression '+str(losses))
