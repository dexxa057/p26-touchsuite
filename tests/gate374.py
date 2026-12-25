"""Report numeric release checks on the final Android measurements.
A pass still requires the separate real-world typing and gesture trial."""
from pathlib import Path
import math,re,statistics,sys

folder=Path(sys.argv[1])
generation='--generation' in sys.argv[2:]
context='--context' in sys.argv[2:]
learning='--learning' in sys.argv[2:]
sequence='--sequence' in sys.argv[2:]
outputs='--outputs' in sys.argv[2:]
if outputs and not sequence:
    raise ValueError('The generative comparison requires --sequence')
if sequence and not learning:
    raise ValueError('The recurrent comparison requires --learning')
if learning and not context:
    raise ValueError('The learning comparison requires --context')
if context and not generation:
    raise ValueError('The context comparison requires --generation')
if generation and '--compare' not in sys.argv[2:]:
    raise ValueError('The generation checks require --compare')
errors=[]
def check(name,passed,metric):
    print('PASS' if passed else 'FAIL',name,metric)
    if not passed:errors.append(name)
def result(tag):
    text=(folder/f'{tag}.txt').read_text()
    if 'INSTRUMENTATION_CODE: -1' not in text:raise ValueError(f'Incomplete trial {tag}')
    return text
def value(text,key):
    return float(re.search(r'\b'+key+r'=([\d.]+)',text)[1])
def p95(values):
    return sorted(values)[math.ceil(len(values)*.95)-1]

langs='fr en tr de es it zh ko ja'.split()
score=(folder/'score.log').read_text().splitlines()
for name,rows,one,three in [('eval_',8664,1700,2752),('assistant_test_',911,142,365),
                            ('held_',90000,11880,20783),('chat_test_',778,117,199)]:
    group=[line for line in score if line.startswith(name)]
    n,a,b=[int(sum(value(r,k) for r in group)) for k in ('n','top1','top3')]
    check(name,n==rows and a>=one and b>=three,(n,a,b))

for tag,one,three in [('first',12935,22145),('second',12045,21194)]:
    group=[line for line in (folder/(tag+'.log')).read_text().splitlines() if ' held_' in line]
    n,a,b=[int(sum(value(r,k) for r in group)) for k in ('n','top1','top3')]
    check(tag,len(group)==9 and n==90000 and a>=one and b>=three,(n,a,b))

matrix=(folder/'matrix.log').read_text().splitlines()
for enabled,one,three in [(False,1693,2724),(True,1675,2675)]:
    group=[line for line in matrix if 'top1=' in line and (' 511 ' in line)==enabled]
    n,a,b=[int(sum(value(r,k) for r in group)) for k in ('n','top1','top3')]
    check('nine' if enabled else 'pairs',len(group)==9 and n==8664 and a>=one and b>=three,(n,a,b))

replay={k:0 for k in (50,100,200,300,500)}
for i,target in enumerate((380,420,280,350,380,360,480,133,680)):
    mask=1<<i
    lang=langs[i]
    test=result('predict-'+str(mask))
    ref=next(r for r in score if r.startswith('eval_'+lang+'.tsv'))
    solo=result('targets/374-solo-'+str(mask))
    check('parity '+lang,all(value(ref,k)==value(t,k) for t in (test,solo) for k in ('n','top1','top3')),int(value(test,'top1')))
    enabled=result('targets/374-enabled-'+str(mask))
    both=next(r for r in matrix if r.startswith(lang+' 511 '))
    check('parity nine '+lang,all(value(both,k)==value(enabled,k) for k in ('n','top1','top3')),int(value(enabled,'top3')))
    if '--compare' in sys.argv[2:]:
        for mode,measured in [('solo',solo),('enabled',enabled)]:
            baseline=result(f'initial/initial-{mode}-{mask}')
            candidate=result(f'initial/finalbench-{mode}-{mask}')
            same=all(value(candidate,k)==value(measured,k) for k in ('n','top1','top3'))
            check(f'3.7.4 {mode} '+lang,same and value(baseline,'n')==value(candidate,'n') and
                  all(value(candidate,k)>=value(baseline,k) for k in ('top1','top3')),
                  tuple(int(value(candidate,k)-value(baseline,k)) for k in ('top1','top3')))
    latency=max(value(t,'p95_ms') for t in (test,enabled,solo))
    check('prediction p95 '+lang,latency<.5,latency)
    check('trio '+lang,value(test,'top3')>=target,(int(value(test,'top3')),target))
    old,new=[result(f'targets/{build}-swipe-{mask}').split(' SAMPLE ')[1] for build in (373,374)]
    check('gesture quality '+lang,value(old,'n')==value(new,'n')==1200 and
          all(value(old,k)<=value(new,k) for k in ('top1','top3','timed1','timed3')),int(value(new,'timed3')))
    check('gesture p95 '+lang,value(new,'path95')<value(old,'path95'),(value(old,'path95'),value(new,'path95')))
    report=result('replay-'+str(mask))
    for k in replay:
        row=next(r for r in report.splitlines() if f'gap={k} ' in r)
        if value(row,'n')!=1200:raise ValueError('Missing gestures')
        replay[k]+=int(value(row,'top3'))
check('swipe reference',replay[500]>=10327,replay)
for gap in (50,100,200,300):check('after '+str(gap),replay[500]-replay[gap]<=216,replay[500]-replay[gap])
total=0
for mask in [1,2,4,8,16,32,64,128,256,3,63,511]:
    trial=result('374-'+str(mask))
    total+=value(trial,'exact')
    if mask==511:check('heap',value(trial,'heapMiB')<90,value(trial,'heapMiB'))
    if mask in (1,3,63,511):
        limit={1:.10,3:.20,63:.60,511:.50}[mask]
        check('swipe median '+str(mask),value(trial,'p50_ms')<limit,value(trial,'p50_ms'))
        repeated=[]
        for build,phases in [(373,(1,4)),(374,(2,3))]:
            runs=[result(f'repeat/{build}-{phase}-{run}-{mask}') for phase in phases for run in (1,2,3)]
            if not all('mWakefulness=Awake' in r and value(r,'hits')==600 for r in runs):
                raise ValueError('Invalid fixed trace trial')
            repeated.append(statistics.median(value(r,'p50_us') for r in runs))
        check('repeated p50 us '+str(mask),repeated[1]<min(repeated[0],1000*limit),repeated)
check('ARM64 Java',total==30000,total)
for layout in range(3):
    check('dictionary '+str(layout),'IDENTICAL n=268076' in result('dict-'+str(layout)),268076)
for fresh in (1,0):
    group=[result(f'load-{fresh}-{k}') for k in range(1,31)]
    if not all(('cached=false' if fresh else 'cached=true') in row for row in group):
        raise ValueError('Invalid cache state')
    for k,limit in [('early_ms',80),('load_ms',500)]:
        metric=p95([value(row,k) for row in group])
        check(k+' fresh='+str(fresh),metric<limit,metric)
    worst=max(value(row,'load_ms') for row in group)
    check('worst load fresh='+str(fresh),worst<500,worst)
size=(Path(__file__).resolve().parents[1]/'dist/P26TouchSuite.apk').stat().st_size
check('apk bytes',size<40000000,size)
if '--compare' in sys.argv[2:]:
    previous=folder.parent/'v374-p26'
    for tag in ('damage','change-1','change-2','six','back-511'):
        check('cache rebuild '+tag,'cached=false' in result(tag),'fresh')
    for layout in range(3):
        trial=result(f'stable-{layout}')
        check('cache reuse '+str(layout),'cached=true' in trial and value(trial,'cache_bytes')>0,
              int(value(trial,'cache_bytes')))
    for fresh in (1,0):
        draws=[result(f'hud-{k}-{fresh}') for k in range(1,6)]
        check(f'draw fresh={fresh}',all(value(r,'hud_ms')>0 and value(r,'swipe_hud_us')>0 and
              ('cached=false' if fresh else 'cached=true') in r for r in draws),len(draws))
    for now,before,match,count in [
            ('first','first',' held_',90000),('second','second',' held_',90000),
            ('score','score','^held_',90000),('fourth','fourth-before','^held_',90000),
            ('fourth','fourth-prev','^held_',90000),('score','score','^assistant_test_',911),
            ('score','score','^chat_test_',778),('new','new','^requests_',22606),
            ('matrix','matrix','^.. (?!511 )',8664),('matrix','matrix','^.. 511 ',8664)]:
        def totals(path):
            rows=[r for r in path.read_text().splitlines() if re.search(match,r)]
            if len(rows)!=9:raise ValueError(f'Incomplete {path} {match}')
            return tuple(int(sum(value(r,k) for r in rows)) for k in ('n','top1','top3'))
        old=totals((previous if before==now else folder)/(before+'.log'))
        final=totals(folder/(now+'.log'))
        check('compare '+before+' '+match,old[0]==final[0]==count and
              final[1]>=old[1] and final[2]>=old[2],(old,final))
    # A gain in one language must not hide a loss in another. Also show
    # changes on very small sets as counts, without claiming significance.
    paired=(folder/'paired.log').read_text().splitlines()
    groups=dict(eval=8664,assistant_test=911,chat_test=778,requests=22606,
                korean=323,trees=42,unseen=23,first=90000,second=90000,
                third=90000,fourth=90000)
    if not paired or paired[0]!='split lang metric n initial raw final gain loss tree_gain tree_loss':
        raise ValueError('Missing paired comparison header')
    counts={}
    for line in paired[1:]:
        dataset,lang,metric,*fields=line.split()
        key=dataset,lang,metric
        n,a,raw,c,won,lost,added,removed=map(int,fields)
        if (key in counts or dataset not in groups or lang not in [*langs,'all'] or
                metric not in ('top1','top3') or min(map(int,fields))<0 or max(map(int,fields))>n or
                c!=a+won-lost or c!=raw+added-removed or won+lost>n or added+removed>n):
            raise ValueError(f'Inconsistent paired counts {line}')
        counts[key]=tuple(map(int,fields))
    for dataset,expected in groups.items():
        for metric in ('top1','top3'):
            per_language=[counts[dataset,l,metric] for l in langs]
            totals=tuple(map(sum,zip(*per_language)))
            if totals!=counts[dataset,'all',metric] or totals[0]!=expected:
                raise ValueError(f'Incomplete paired comparison {dataset} {metric}')
            drops={l:(a,c,n) for l,(n,a,raw,c,*_) in zip(langs,per_language) if c<a}
            check(f'paired {dataset} {metric}',not drops,drops or (totals[1],totals[3]))
    if generation:
        # Every link must reproduce the previous build's measured values.
        # Compare the new scores to every older baseline, even on tiny sets.
        ranked=folder.parent/('v374-sequence' if outputs else 'v374-learning' if sequence else 'v374-wb' if learning else 'v374-confirmed' if context else 'v374-final')
        history_dirs=[('original',folder.parent/'v374-final')]
        if context:history_dirs.insert(0,('ranked',folder.parent/'v374-confirmed'))
        if learning:history_dirs.insert(0,('generation',folder.parent/'v374-wb'))
        if sequence:history_dirs.insert(0,('context',folder.parent/'v374-learning'))
        if outputs:history_dirs.insert(0,('learning',ranked))
        expected={k:v[:2] for k,v in counts.items()}
        for label,source in history_dirs:
            original={}
            history=(source/'paired.log').read_text().splitlines()
            if not history or history[0]!=paired[0]:
                raise ValueError('Missing prior comparison')
            for line in history[1:]:
                dataset,lang,metric,*fields=line.split()
                key=dataset,lang,metric
                n,a,raw,c,won,lost,added,removed=map(int,fields)
                if (key in original or key not in counts or (n,c)!=expected[key] or
                        c!=a+won-lost or c!=raw+added-removed or not 0<=a<=n):
                    raise ValueError(f'Incompatible prior comparison {line}')
                original[key]=a
            if original.keys()!=counts.keys():
                raise ValueError('Incomplete prior comparison')
            for dataset in groups:
                for metric in ('top1','top3'):
                    before={l:original[dataset,l,metric] for l in langs}
                    if sum(before.values())!=original[dataset,'all',metric]:
                        raise ValueError(f'Invalid historical total {dataset} {metric}')
                    drops={l:(a,counts[dataset,l,metric][3]) for l,a in before.items()
                           if counts[dataset,l,metric][3]<a}
                    check(f'{label} {dataset} {metric}',not drops,drops or 'ok')
            expected={k:(counts[k][0],v) for k,v in original.items()}
        def coverage(directory):
            rows={}
            for row in (directory/'coverage.log').read_text().splitlines():
                if not row.startswith('eval_'):continue
                code=row[5:7]
                if code in rows:raise ValueError(f'Duplicate coverage {code}')
                rows[code]=tuple(int(value(row,k)) for k in ('n','top1','top3','pool','union'))
            if set(rows)!=set(langs):raise ValueError('Incomplete coverage')
            return rows
        old,new=coverage(ranked),coverage(folder)
        if context:
            baseline=(ranked/'matrix.log').read_text().splitlines()
            for lang in langs:
                def pair(rows):
                    row,=[r for r in rows if r.startswith(lang+' ') and ' 511 ' not in r]
                    return tuple(row.split()[:2])+tuple(int(value(row,k)) for k in ('n','top1','top3'))
                before,after=pair(baseline),pair(matrix)
                check('two languages '+lang,before[:3]==after[:3] and
                      all(v>=u for u,v in zip(before[3:],after[3:])),(before[3:],after[3:]))
            # A stronger next-word list can still displace a useful word
            # after typing a physical letter. Check each Latin language.
            def prefixes(directory):
                samples={}
                for line in (directory/'prefix.log').read_text().splitlines():
                    if not line.startswith('eval_'):continue
                    match=re.fullmatch(r'eval_(\w\w)\.tsv n=(\d+) top1=\[(\d+), (\d+), (\d+)\] '
                                       r'top3=\[(\d+), (\d+), (\d+)\]',line)
                    if not match or match[1] in samples:
                        raise ValueError(f'Invalid prefix result {line}')
                    totals=tuple(map(int,match.groups()[1:]))
                    if not all(0<=a<=b<=totals[0] for a,b in zip(totals[1:4],totals[4:])):
                        raise ValueError(f'Inconsistent prefix result {line}')
                    samples[match[1]]=totals
                if set(samples)!=set(langs[:6]) or sum(r[0] for r in samples.values())!=4949:
                    raise ValueError('Missing Latin prefix results')
                return samples
            prior,current=prefixes(ranked),prefixes(folder)
            for lang in langs[:6]:
                a,b=prior[lang],current[lang]
                check('prefix '+lang,a[0]==b[0] and all(x<=y for x,y in zip(a[1:],b[1:])),
                      tuple(y-x for x,y in zip(a[1:],b[1:])))
        positions=(folder/'pool.log').read_text().splitlines()
        if not positions or positions[0]!='split lang n initial final gain loss bypass':
            raise ValueError('Missing candidate coverage comparison')
        recall={}
        for line in positions[1:]:
            dataset,lang,*fields=line.split()
            n,a,c,gain,loss,bypass=map(int,fields)
            if ((dataset,lang) in recall or (dataset,lang,'top3') not in counts or
                    n!=counts[dataset,lang,'top3'][0] or c!=a+gain-loss or
                    min(map(int,fields))<0 or loss>a or gain>c or a+gain+bypass>n):
                raise ValueError(f'Inconsistent paired coverage {line}')
            recall[dataset,lang]=n,a,c,gain,loss,bypass
        for dataset in groups:
            parts=[recall[dataset,l] for l in langs]
            totals=tuple(map(sum,zip(*parts)))
            if totals!=recall[dataset,'all']:
                raise ValueError(f'Incomplete candidate comparison {dataset}')
            drops={l:(a,c,n) for l,(n,a,c,*_) in zip(langs,parts) if c<a}
            check(f'candidate recall {dataset}',not drops,drops or totals[1:3])
        for lang in langs:
            if recall['eval',lang][1:3]!=(old[lang][3],new[lang][3]):
                raise ValueError(f'Inconsistent eval coverage for {lang}')
            for group,column in ((old,1),(new,3)):
                n,a,c,pool,union=group[lang]
                if not (n==counts['eval',lang,'top1'][0] and a==counts['eval',lang,'top1'][column]
                        and c==counts['eval',lang,'top3'][column] and max(pool,c)<=union<=min(n,pool+c)):
                    raise ValueError(f'Coverage and scored positions differ for {lang}')
            check('twelve '+lang,all(new[lang][i]>=old[lang][i] for i in (3,4)),
                  (old[lang][3],new[lang][3]))
        for mask in (1,2,4,8,16,32,64,128,256):
            for mode in ('solo','enabled'):
                prior=(ranked/f'targets/374-{mode}-{mask}.txt').read_text()
                replayed=result(f'initial/initial-{mode}-{mask}')
                if 'INSTRUMENTATION_CODE: -1' not in prior or any(
                        value(prior,k)!=value(replayed,k) for k in ('n','top1','top3')):
                    raise ValueError(f'Previous P26 baseline changed for {mask} {mode}')
    cases=(folder/'typing.txt').read_text().splitlines()
    parsed=[re.fullmatch(r'\w+ (\d+)/(\d+) \((\d+) keys\)',row) for row in cases]
    if not all(parsed):raise ValueError('Invalid typing report')
    total=tuple(sum(int(r[i]) for r in parsed) for i in (1,2,3))
    check('typing',len(parsed)==16 and total==(1500,1500,33490),total)
    check('updater','PASS 29 updater checks' in result('updates'),29)
if sequence:
    # The four post-freeze series are outside the paired historical panel.
    # Keep decreases visible even when the multilingual total goes up.
    supplemental=dict(dialogue=490,aya=10863,reserve=37954,long=48737)
    samples={}
    for row in (folder/'ablation-main.log').read_text().splitlines():
        match=re.fullmatch(r'(previous|release) (\w+)_(\w\w)\.tsv n=(\d+) top1=(\d+) top3=(\d+) '
                           r'saved=\d+/\d+ scored=(\d+) changed=(\d+)',row)
        if not match:
            raise ValueError(f'Invalid recurrent comparison {row}')
        variant,group,lang=match.groups()[:3]
        n,a,b,active,changed=map(int,match.groups()[3:])
        if (lang not in langs or not 0<=a<=b<=n or not 0<=changed<=active<=n
                or (variant=='previous' and active) or (variant,group,lang) in samples):
            raise ValueError(f'Inconsistent recurrent comparison {row}')
        samples[variant,group,lang]=n,a,b,active,changed
        if group in groups:
            index=1 if variant=='previous' else 3
            if (n,a,b)!=(counts[group,lang,'top1'][0],counts[group,lang,'top1'][index],
                         counts[group,lang,'top3'][index]):
                raise ValueError(f'Recurrent comparison differs from paired run {row}')
    for lang in langs:
        if samples['release','eval',lang][3]<=0:
            raise ValueError(f'Missing recurrent predictions for {lang}')
    for group,total in supplemental.items():
        if sum(samples['release',group,l][0] for l in langs)!=total:
            raise ValueError(f'Missing data for {group}')
        for i,k in [(1,'top1'),(2,'top3')]:
            drops={}
            for l in langs:
                before,after=(samples[v,group,l] for v in ('previous','release'))
                if before[0]!=after[0]:
                    raise ValueError(f'Mismatched trial count for {group} {l}')
                if before[i]>after[i]:
                    drops[l]=(before[i],after[i],after[0])
            check(f'supplementary {group} {k}',not drops,drops or 'ok')
    java=(folder/'sequence.log').read_text()
    native=result('device-sections')
    for label,record,pattern in [
            ('PyTorch / Java',java,r'SEQUENCE_374_OK scores=864 max_error=(\S+)'),
            ('ARM64 / Java',native,r'GR74 scores=6912 max_error=(\S+)')]:
        err=float(re.search(pattern,record)[1])
        check(label,0<=err<.0002,err)
    if outputs:
        entries=(folder/'proposals.log').read_text().splitlines()
        if len(entries)!=9:raise ValueError('Missing generation diagnostics')
        # Candidate replacement and visibility are different operations.
        # Count on the actual IME path, including any bypassed histories.
        for lang,row in zip(langs,entries):
            if not row.startswith(f'eval_{lang}.tsv '):
                raise ValueError(f'Unexpected generation panel {lang}')
            n,projected,added,visible,hits,correct,lost,unknown,head,extra,union=[
                int(value(row,k)) for k in ('n','projected','new','visible','added_hits',
                   'visible_hits','lost','outside_vocab','head12','extra_head','union')]
            expected,initial,final,gain,loss,bypass=recall['eval',lang]
            if not (n==expected and projected==samples['release','eval',lang][3]
                    and 0<=correct<=visible<=added<=projected<=n-bypass
                    and 0<=correct<=hits<=added and hits==gain and lost==loss
                    and initial+extra==union and max(initial,head)<=union<=n
                    and 0<=extra<=head<=n-unknown and unknown>=0):
                raise ValueError(f'Inconsistent neural outputs {lang}')
        check('new candidates displayed',any(value(r,'visible_hits')>0 for r in entries),
              int(sum(value(r,'visible_hits') for r in entries)))
        for label,record,pattern in [
                ('PyTorch / Java outputs',java,r'OUTPUTS_374_OK scores=110592 max_error=(\S+)'),
                ('ARM64 / Java outputs',native,r'GO74 scores=884736 max_error=(\S+)')]:
            err=float(re.search(pattern,record)[1])
            check(label,0<=err<.0002,err)
        # Connect the extra four panels to both earlier builds. The first
        # GR74 build had two small regressions on reserve. Keep them visible.
        original={}
        for row in (ranked/'ablation-main.log').read_text().splitlines():
            variant,filename=row.split()[:2]
            group,lang=filename[:-4].rsplit('_',1)
            if group not in supplemental:continue
            scores=tuple(int(value(row,k)) for k in ('n','top1','top3'))
            if variant=='release':
                if samples['previous',group,lang][:3]!=scores:
                    raise ValueError(f'Previous supplementary baseline changed for {group} {lang}')
            key=variant,group,lang
            if key in original:raise ValueError(f'Duplicate baseline {key}')
            original[key]=scores
        for group in supplemental:
            for col,k in ((1,'top1'),(2,'top3')):
                drops={}
                for lang in langs:
                    n=original['release',group,lang][0]
                    before=original['previous',group,lang]
                    if n!=before[0]:raise ValueError('Incompatible historical panel')
                    after=samples['release',group,lang][col]
                    if after<before[col]:drops[lang]=(before[col],after,n)
                check(f'pre-GR74 {group} {k}',not drops,drops or 'ok')
print('Numeric failures',len(errors))
sys.exit(int(bool(errors)))
