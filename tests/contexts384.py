"""Reproduce the 462 paired accuracy comparisons, independent of phone timing.
Each profile is measured with the same contexts and a fresh decoder.
Usage: python3 tests/contexts384.py REF_383 DATA_376 OUTPUT.csv
"""
import csv
from pathlib import Path
import sys
import gate375

root=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root/'experiments/v375'))
import measure

def collect(source,data,profile):
    name='candidate'
    out=measure.collect(source,data,{name: [] if profile=='stable' else ['hybrid']},
            groups=gate375.SAMPLES+gate375.ADDITIONAL+['messages'],multilingual=['eval','new','messages'])
    assert len(out)==261 and sum(map(len,out.values()))==733152
    return {k[1:]:v for k,v in out.items()}

def compare(reference,data,output):
    rows=[]
    for profile in ('stable','hybrid'):
        before=collect(reference,data,profile)
        after=collect(root,data,profile)
        assert before.keys()==after.keys()
        for key,x in sorted(before.items()):
            y=after[key]
            assert len(x)==len(y)
            if not x:continue
            rows.append([profile,*key,len(x),x.count('1'),y.count('1'),len(x)-x.count('0'),len(y)-y.count('0'),
                         sum(i=='0' and j!='0' for i,j in zip(x,y)),sum(j=='0' and i!='0' for i,j in zip(x,y))])
    with output.open('w') as stream:
        writer=csv.writer(stream,lineterminator='\n')
        writer.writerow('profile mode lang series n first_383 first_384 trio_383 trio_384 new_hits lost_hits'.split())
        writer.writerows(rows)
    assert len(rows)==462
    bad=[r for r in rows if r[5]>r[6] or r[7]>r[8]]
    print('Evaluated',len(rows),'groups. Regressions',len(bad))
    if bad:raise SystemExit(bad)

if __name__=='__main__':compare(*(Path(p).resolve() for p in sys.argv[1:]))
