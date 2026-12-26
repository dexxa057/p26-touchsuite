"""Paired host replay through the public HUD pipeline. No device I/O."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import argparse, runpy, tempfile
ROOT=Path(__file__).resolve().parents[2]
LANGS='fr en tr de es it zh ko ja'.split()
TARGET=[380,420,280,350,380,360,480,133,680]
TESTS=['eval','assistant_test','chat_test','ko','fresh']


def change(file,a,b):
    s=file.read_text()
    if s.count(a)!=1:raise ValueError(a)
    file.write_text(s.replace(a,b))


def build(source, work, controls, comparisons):
    suite=runpy.run_path(str(source/'scripts/verify_v3_audit.py'))
    suite['prepare_java'](work)
    cp='out:'+suite['ANDROID_JAR']
    reader=work/'Score374.java'
    spec=(source/'tests/Score374.java').read_text()
    spec=spec.replace('Integer.getInteger("mask")','Integer.getInteger("target")')
    reader.write_text(spec[:spec.index('                n++;')]+'''
                System.out.print(result.get(1).equalsIgnoreCase(r[2])?'1':
                        result.stream().anyMatch(r[2]::equalsIgnoreCase)?'3':'0');
            }
            System.out.println();
        }
    }
}
''')
    sources=[reader]
    if comparisons:
        model=work/'FinalRanker.java'
        change(model,'ModelData.open(c,"rerank.idx")',
               'ByteBuffer.wrap(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(System.getProperty("variant"))))')
        sources.append(model)
    if controls:
        # Instrument the isolated reference only. Skip each contribution
        # while retaining the other tables and the original vocabulary.
        window=work/'WindowModel.java'
        seq=work/'SequenceModel.java'
        dec=work/'GlideDecoder.java'
        change(dec,'contextLm=ContextualLanguageModel.load(ctx);',
               'contextLm=Boolean.getBoolean("noNgrams")?ContextualLanguageModel.EMPTY:ContextualLanguageModel.load(ctx);')
        for flag,call in [('noPC','n=phrases.collect('),('noWB','n=posterior.collect('),
                          ('noSK','n=skip.complete('),('noRefine','sequence.refine('),
                          ('noPropose','sequence.propose(')]:
            change(window,call,'if(!Boolean.getBoolean("'+flag+'"))'+call)
        change(seq,'if(bias!=null)bias.collect(','if(bias!=null && !Boolean.getBoolean("noOB"))bias.collect(')
        change(seq,'        project(w,lang);','''        if(Boolean.getBoolean("flat")) {
            if(w.used==0)return;
            java.util.Arrays.fill(w.head,0f);
        } else project(w,lang);''')
        change(window,'ranker.order(options,w.features,w.ranks,w.recurrent.order);',
               '''{ if(Boolean.getBoolean("noSR")) {
                for(int j=0;j<12;j++) {
                    w.recurrent.order[j]=j;
                    w.ranks[j]=(float)Math.log(Math.max(w.features[j][2],1e-10f));
                }
            } else ranker.order(options,w.features,w.ranks,w.recurrent.order); }''')
        sources += [window,seq,dec]
    suite['run']([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',*map(str,sources)], work)
    return suite,cp


def collect(source,home,variants,groups=None,multilingual=None):
    results={}
    with tempfile.TemporaryDirectory() as tmp:
        work=Path(tmp)
        comparison='shared' in variants
        suite,cp=build(source,work,'noNgrams' in variants,comparison)
        def run(job):
            name,flags,i,mode=job
            lang=LANGS[i]
            mask={'solo':1<<i,'all':511,'pair':(1<<i)|(2 if i!=1 else 1)}[mode]
            tests=(groups or TESTS) if mode=='solo' else (multilingual or ['eval'])
            files=[home/'data'/f'{group}_{lang}.tsv' for group in tests]
            command=[suite['JAVA'],'-Xmx490m','-Dmask='+str(mask),'-Dtarget='+str(1<<i),
                     '-Dvariant='+str(home/'fits'/(name+'.fr75')),
                     *['-D'+flag+'=true' for flag in flags],'-cp',cp,'com.zinwa.p26touch.Score374',*map(str,files)]
            cwd=work/(name+mode+lang)
            cwd.mkdir()
            for item in ('out','android'):(cwd/item).symlink_to(work/item)
            scores=suite['run'](command,cwd).splitlines()
            for group,path,s in zip(tests,files,scores,strict=True):
                assert set(s)<=set('013') and len(s)==len(path.read_text().splitlines())
                results[name,mode,lang,group]=s
            return name,mode,lang
        jobs=[(name,flags,i,mode) for name,flags in variants.items()
              for mode in (['solo','all','pair'] if name in ('ref','candidate','noNgrams') else ['solo'])
              for i in range(len(LANGS))]
        with ThreadPoolExecutor(3) as pool:
            for name,mode,lang in pool.map(run,jobs):
                if lang=='ja':
                    print('ready',name,mode,flush=True)
    return results


def hit(s):
    return sum(c!='0' for c in s)


def summarize(results,out):
    with out.open('w') as stream:
        print('variant mode sample lang n old1 top1 old3 top3 gains losses',file=stream)
        for name,mode,group in sorted(set((n,m,g) for n,m,_,g in results)):
            for lang in LANGS+['all']:
                keys=LANGS if lang=='all' else [lang]
                a=''.join(results['ref',mode,k,group] for k in keys)
                b=''.join(results[name,mode,k,group] for k in keys)
                gain=sum(x=='0' and y!='0' for x,y in zip(a,b,strict=True))
                loss=sum(x!='0' and y=='0' for x,y in zip(a,b,strict=True))
                print(name,mode,group,lang,len(a),a.count('1'),b.count('1'),hit(a),hit(b),gain,loss,file=stream)


def gate(results):
    errors=[]
    for (name,mode,lang,group),s in sorted(results.items()):
        if name!='candidate':continue
        a=results['ref',mode,lang,group]
        if mode=='solo' and group=='eval':
            goal=TARGET[LANGS.index(lang)]
            print(lang,'top3',hit(a),hit(s),'goal',goal)
            if hit(s)<goal:errors.append(f'{lang} objective')
        for label,metric in [('top1',lambda z:z.count('1')),('top3',hit)]:
            if metric(s)<metric(a):errors.append(f'{lang} {mode} {group} {label} {metric(a)} -> {metric(s)}')
    for error in errors:print('FAIL',error)
    print('Host checks failed',len(errors))
    return bool(errors)


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('folder',type=Path)
    parser.add_argument('mode',choices=('controls','candidate','ref','compare'))
    args=parser.parse_args()
    base=args.folder.resolve()
    variants={'ref':[]}
    if args.mode=='controls':
        for name in ['noNgrams','noRefine','noPropose','noOB','noPC','noWB','noSK','noSR','flat']:
            variants[name]=[name]
        variants['noGRscores']=['noRefine','flat']
        variants['noSequence']=['noRefine','noPropose']
    if args.mode=='candidate':variants={'candidate':[]}
    if args.mode=='compare':variants={'shared':[], 'separate':[]}
    new=args.mode in ('candidate','compare')
    results=collect(base/('candidate' if new else 'ref'),base,variants)
    path=base/'logs'/'reference.flags'
    if new:
        for line in path.read_text().splitlines():
            n,m,l,g,s=line.split('\t')
            results[n,m,l,g]=s
    else:
        path.write_text(''.join('\t'.join((*k,v))+'\n' for k,v in sorted(results.items()) if k[0]=='ref'))
    summarize(results,base/'logs'/(args.mode+'.txt'))
    if args.mode=='candidate':raise SystemExit(int(gate(results)))
