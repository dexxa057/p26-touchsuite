"""Audit each changed public typing example, including still-incorrect ones.

The legacy test flags any difference on intact text for review. Keep that
alarm. This independent replay measures the direction of every such change.
"""
import csv,sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from spacing376 import LANGS,ROOT,inputs,replay,normalized

def distance(a,b):
    v=list(range(len(b)+1))
    for i,x in enumerate(a,1):
        col=[i]
        for j,y in enumerate(b,1):
            col.append(min(col[-1]+1,v[j]+1,v[j-1]+(x!=y)))
        v=col
    return v[-1]

def audit(folder,ref,dest):
    data=[inputs(folder,code) for code in LANGS]
    jobs=[(path,h,data) for h in (False,True) for path in (ref,ROOT)]
    with ThreadPoolExecutor(4) as pool:
        a,b,c,d=pool.map(replay,jobs)
    failures=[]
    with dest.open('w') as stream:
        writer=csv.writer(stream,lineterminator='\n')
        writer.writerow('profile lang series case distance_381 distance_382'.split())
        for profile,before,after in [('stable',a,b),('hybrid',c,d)]:
            for code,cases,old,new in zip(LANGS,data,before,after,strict=True):
                for i,(r,o,n) in enumerate(zip(cases,old,new,strict=True)):
                    if o==n:continue
                    target=r[3]
                    x,y=distance(target,normalized(o)),distance(target,normalized(n))
                    row=[profile,code,r[1],1+i%1000,x,y]
                    writer.writerow(row)
                    if y>x or (i<1000 and y!=0):failures.append(row)
    if failures:raise SystemExit(failures)
if __name__=='__main__':audit(*(Path(p).resolve() for p in sys.argv[1:]))
