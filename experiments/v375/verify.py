"""Reconcile serialized Java models, paired counts, reference and package."""
from pathlib import Path
import json, re, runpy, sys, tempfile, zipfile
from measure import LANGS,TARGET
HERE=Path(__file__).resolve().parent

def parity(path):
    suite=runpy.run_path(str(path/'candidate/scripts/verify_v3_audit.py'))
    policy=json.loads((path/'fits/policy.json').read_text())
    scores={}
    for line in (path/'logs/selection.tsv').read_text().splitlines()[1:]:
        lang,name,m,*counts=line.split()
        scores[lang,name,float(m)]=list(map(int,counts))
    with tempfile.TemporaryDirectory() as tmp:
        w=Path(tmp)
        suite['prepare_java'](w)
        cp='out:'+suite['ANDROID_JAR']
        suite['run']([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(HERE/'Parity375.java')],w)
        output=suite['run']([suite['JAVA'],'-Xmx490m','-Dmask=1','-cp',cp,
                             'com.zinwa.p26touch.Parity375',str(path/'fits')],w)
    lines=output.splitlines()
    assert len(lines)==27
    totals={v:[0]*5 for v in ('shared','separate','candidate')}
    for line in lines:
        variant,lang,*counts=line.split()
        actual=list(map(int,counts))
        model,margin=policy[lang] if variant=='candidate' else (lang if variant=='separate' else 'shared',0.)
        expected=scores[lang,model,margin] if margin<10000 else [actual[0],actual[1],actual[1],0,0]
        if expected!=actual:raise AssertionError((variant,lang,expected,actual))
        for i,k in enumerate(actual):totals[variant][i]+=k
    print('Java export: 27/27 groups, n old3 top3 gains losses',totals)
    with zipfile.ZipFile(path/'candidate/dist/v375-experimental-unsigned.apk') as apk:
        assert apk.read('assets/rerank.idx')==(path/'fits/candidate.fr75').read_bytes()

def history(path):
    logs=path/'logs'
    old=path.parent/'v374-primary'
    allrows={}
    for file in ('controls.txt','compare.txt','candidate.txt'):
        for line in (logs/file).read_text().splitlines()[1:]:
            name,mode,group,lang,*counts=line.split()
            n,a,b,c,d,g,l=map(int,counts)
            assert c+g-l==d and 0<=b<=d<=n and 0<=a<=c<=n
            key=(name,mode,group,lang)
            if key in allrows:assert allrows[key]==[n,a,b,c,d,g,l]
            allrows[key]=[n,a,b,c,d,g,l]
    for v in ('ref','candidate','shared','separate'):
        arr=[allrows[v,'solo','eval',lang] for lang in LANGS]
        assert [sum(col) for col in zip(*arr)]==allrows[v,'solo','eval','all']
        print(v,'goals',sum(row[4]>=goal for row,goal in zip(arr,TARGET)),
              'gap',sum(max(0,goal-row[4]) for row,goal in zip(arr,TARGET)))
    best=[max(allrows[v,'solo','eval',lang][4] for v in ('ref','candidate','shared','separate')) for lang in LANGS]
    print('Optimistic best per language (diagnostic only)',best,sum(best),
          'missing',sum(max(0,t-b) for b,t in zip(best,TARGET)))
    if old.exists():
        for group in ('eval','assistant_test','chat_test'):
            for lang in LANGS:
                line=next(row for row in (old/'score.log').read_text().splitlines() if row.startswith(f'{group}_{lang}.tsv'))
                n,one,three=map(int,re.search(r'n=(\d+) top1=(\d+) top3=(\d+)',line).groups())
                ref=allrows['ref','solo',group,lang]
                assert [n,one,three]==[ref[0],ref[1],ref[3]],line
        print('Published v3.7.4 historical scores matched for all 27 groups')
    print('Integrity checks passed. This is separate from the required release thresholds.')


if __name__=='__main__':
    path=Path(sys.argv[1]).resolve()
    parity(path)
    history(path)
