"""Reproduce the 462 historical comparisons and the separate MASSIVE dev replay.
Inputs: reference checkout, archive containing data/, blind381 output and destination.
No per-example data is exported. A decrease in any first/trio score fails the run.
"""
import argparse
import csv
from pathlib import Path
import tempfile
import context380 as context

def compare(ref,build,evaluation,blind,extra=None):
    rows=[]
    for profile,flags in [('stable',[]),('hybrid',['hybrid'])]:
        if not extra:
            kwargs=dict(groups=context.gate375.SAMPLES+context.gate375.ADDITIONAL+['messages'],
                        multilingual=['eval','new','messages'])
            old=context.measure.collect(ref,evaluation,{'ref':flags},**kwargs)
            new=context.measure.collect(build,evaluation,{'candidate':flags},**kwargs)
            rows.extend(context.compare(old,new,profile))
        with tempfile.TemporaryDirectory() as work:
            folder=Path(work)
            (folder/'data').symlink_to(blind)
            before=context.measure.collect(ref,folder,{'baseline':flags},groups=['blind'])
            after=context.measure.collect(build,folder,{'next':flags},groups=['blind'])
            for (_,mode,lang,series),a in before.items():
                b=after['next',mode,lang,series]
                assert len(a)==len(b)>0
                won=sum(x=='0' and y!='0' for x,y in zip(a,b))
                lost=sum(x!='0' and y=='0' for x,y in zip(a,b))
                rows.append([profile,mode,lang,series,len(a),a.count('1'),b.count('1'),
                             context.measure.hit(a),context.measure.hit(b),won,lost])
    return rows

def report(rows,out,versions=(380,381)):
    before,after=versions
    with out.open("w",newline="") as stream:
        writer=csv.writer(stream,lineterminator="\n")
        writer.writerow(['profile','mode','lang','series','n',f'first_{before}',f'first_{after}',
                         f'trio_{before}',f'trio_{after}','new_hits','lost_hits'])
        writer.writerows(rows)
    failed=[r for r in rows if r[5]>r[6] or r[7]>r[8]]
    print(len(rows),'comparisons,',len(failed),'regressions')
    if failed:raise SystemExit(failed[:10])

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    for name in ['reference','evaluation','blind','out']:
        parser.add_argument(name,type=Path)
    parser.add_argument('--blind-only',action='store_true')
    parser.add_argument('--versions',type=int,nargs=2,default=(380,381))
    a=parser.parse_args()
    rows=compare(a.reference.resolve(),context.root,a.evaluation.resolve(),a.blind.resolve(),a.blind_only)
    assert len(rows)==(18 if a.blind_only else 480)
    report(rows,a.out,a.versions)
