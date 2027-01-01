"""Export paired P26 results and check the return to 3.8.0 engine speed.

Run only after completing both workloads on the same awake device. Benchmarks
run with the display off are not comparable to the published Jan 1 baseline.
"""
import csv
from pathlib import Path
from statistics import median
import sys
import timings381 as timings

def compare(folder,save):
    observations=[]
    summaries=[]
    for version,variant in [('380','before'),('382','release')]:
        rows=list(timings.observations(folder,version,variant))
        assert len(rows)==91
        observations.extend(rows)
        forecasts=[float(r[8]) for r in rows if r[2]=='prediction']
        gestures=[]
        for code in timings.LANGS:
            p=[float(r[8]) for r in rows if r[1]==code and r[2]=='prediction']
            g=[float(r[8]) for r in rows if r[1]==code and r[2]=='swipe']
            assert len(p)==4 and len(g)==5
            print(version,code,'prediction',median(p),'peak',max(p),'swipe',median(g))
            gestures.append(median(g))
        cold=[r[11] for r in rows if r[4]=='cold']
        warm=[r[11] for r in rows if r[4]=='warm']
        print(version,'cold',median(cold),'warm',median(warm))
        summaries.append((median(forecasts),median(gestures),max(forecasts),max(cold)))
    with save.open('w') as stream:
        writer=csv.writer(stream,lineterminator='\n')
        writer.writerow(timings.HEADER)
        writer.writerows(observations)
    (base,swipe,_,_),(now,gesture,slowest,start)=summaries
    print('Median P95 prediction',base,now,'Swipe',swipe,gesture,'slowest prediction',slowest,'max cold ms',start)
    # A slow reference run must not make it easier to pass the published target.
    if slowest>=0.500 or start>=500:
        print("Additional 0.5 ms or 500 ms goal missed")
    if now>min(base,0.316) or gesture>min(swipe,0.20115):
        raise SystemExit('Speed target not reached')
    print('PASS speed')

if __name__=='__main__':compare(*map(Path,sys.argv[1:]))
