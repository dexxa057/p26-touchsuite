"""Export paired P26 results and check the return to 3.8.2 engine speed.

Run only after completing both workloads on the same awake device. Benchmarks
run with the display off are not comparable to the published Jan 1 baseline.
"""
import csv
from pathlib import Path
from statistics import median
import re
import sys
import timings381 as timings

def compare(folder,save):
    observations=[]
    summaries=[]
    for version,variant in [('382','speed'),('384','release')]:
        rows=list(timings.observations(folder,version,variant))
        assert len(rows)==91
        observations.extend(rows)
        forecasts=[float(r[8]) for r in rows if r[2]=='prediction']
        gestures=[]
        varied=[[],[],[]]
        for i,code in enumerate(timings.LANGS):
            # Retain the original accuracy run and both counterbalanced repeats.
            mask=1<<i
            scores=None
            for run,series in enumerate(varied,1):
                source=(folder/'bench'/variant/f'swipe-{mask}.txt' if run==1
                        else folder/'varied'/variant/f'{run}-{mask}.txt')
                log=source.read_text()
                sample=re.search(r'SAMPLE n=1200 (top1=\d+ top3=\d+ timed1=\d+ timed3=\d+) path50=([0-9.]+) path95=([0-9.]+)',log)
                assert 'INSTRUMENTATION_CODE: -1' in log and f'SWIPE mask={mask} ' in log and sample
                assert scores is None or sample[1]==scores
                scores=sample[1]
                p50,p95=map(float,sample.groups()[1:])
                assert 0<p50<=p95
                series.append(p95)
                observations.append([version,code,'swipe','','varied',run,1200,p50,p95,'','',''])
            p=[float(r[8]) for r in rows if r[1]==code and r[2]=='prediction']
            g=[float(r[8]) for r in rows if r[1]==code and r[2]=='swipe']
            assert len(p)==4 and len(g)==5
            print(version,code,'prediction',median(p),'peak',max(p),'swipe',median(g))
            gestures.append(median(g))
        cold=[r[11] for r in rows if r[4]=='cold']
        warm=[r[11] for r in rows if r[4]=='warm']
        first_calls=[]
        for i in range(5):
            trial=timings.trial(folder/'awake'/variant/f'{i}-cold.txt','START mask=511')
            first_calls.append(int(trial['first_swipe_us'])/1000)
        print(version,'first swipe after cold start (ms)',first_calls,'median',median(first_calls))
        print(version,'cold',median(cold),'warm',median(warm))
        print(version,'varied P95 for each run',list(map(median,varied)))
        # Same aggregation as for repeated gestures: median per language first.
        per_language=[median(vals) for vals in zip(*varied)]
        summaries.append((median(forecasts),median(gestures),max(forecasts),max(cold),median(cold),median(per_language)))
    with save.open('w') as stream:
        writer=csv.writer(stream,lineterminator='\n')
        writer.writerow(timings.HEADER)
        writer.writerows(observations)
    (base,swipe,_,_,first,prior),(now,gesture,slowest,start,cold,fresh)=summaries
    print('Median P95 prediction',base,now,'Swipe',swipe,gesture,'slowest prediction',slowest,'max cold ms',start)
    # A slow reference run must not make it easier to pass the published target.
    if slowest>=0.500 or start>=500:
        print("Additional 0.5 ms or 500 ms goal missed")
    print("Varied paths median P95",prior,fresh)
    # Exact replay can reuse an identical geometric shortlist. Require the
    # fresh, varied workload as a separate condition for publication.
    if fresh>prior or gesture>min(swipe,0.14762):
        raise SystemExit('Speed target not reached')
    print('PASS speed')

def localized(folder,save):
    """Keep the per-run observations separate from the decoder-only tests."""
    data=[]
    sources=folder/'local-results'
    scores={}
    for version in (382,384):
        medians=[]
        for code in timings.LANGS:
            samples=[]
            for run in (1,2,3):
                prefix='' if run==1 else f'{run}-'
                row=timings.trial(sources/f'{prefix}{version}-{code}.log','LOCAL')
                counts=tuple(int(row[k]) for k in ('n','top1','top3'))
                assert counts[0]==1200 and 0<=counts[1]<=counts[2]<=1200
                assert counts==scores.setdefault((version,code),counts)
                times=[float(row[k]) for k in ('path50','path95','hud50','hud95')]
                assert 0<times[0]<=times[1]<=times[3] and times[0]<=times[2]<=times[3]
                data.append([version,code,run,*counts,*times])
                samples.append(times)
            medians.append(list(map(median,zip(*samples))))
        print(version,'localized median timings',list(map(median,zip(*medians))))
    for code in timings.LANGS:
        assert all(x<=y for x,y in zip(scores[382,code],scores[384,code])),code
    with save.open('w') as stream:
        writer=csv.writer(stream,lineterminator='\n')
        writer.writerow('version lang run n first trio p50_ms p95_ms hud50_ms hud95_ms'.split())
        writer.writerows(data)

if __name__=='__main__':
    folder,output,*extra=map(Path,sys.argv[1:])
    compare(folder,output)
    if extra:localized(folder,*extra)
