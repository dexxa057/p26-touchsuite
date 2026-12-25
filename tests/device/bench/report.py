"""Validate saved Measure outputs from each APK and compare medians and exact results."""
from pathlib import Path
import re
import sys

MASKS={1:'FR',2:'EN',4:'TR',8:'DE',16:'ES',32:'IT',64:'ZH',128:'KO',256:'JA',3:'FR+EN',63:'Latin',511:'All'}


def read(folder,version,mask):
    lines=(folder/f'{version}-{mask}.txt').read_text().splitlines()
    assert 'INSTRUMENTATION_CODE: -1' in lines,(mask,version,lines[:2])
    line,=[v for v in lines if 'stream=SWIPE ' in v]
    row=dict(re.findall(r'(\w+)=([0-9.]+)',line.split(' WORDS')[0]))
    assert int(row['mask'])==mask and int(row['candidates'])>0
    values=[tuple(map(int,m)) for m in re.findall(r'n=(\d+) top1=(\d+) top3=(\d+)',line)]
    assert values[0][0]==12*min(6,mask.bit_count())
    assert len(values)==1+(mask.bit_count()==1)
    if mask.bit_count()==1: assert values[1][0]==1200
    if version>=372:
        assert 0<int(row['early_ms'])<=int(row['load_ms'])
    if version>=371:
        assert ' exact=2500 ' in line and 'Java_p50=' in line
    return row,values


def report(folder,previous=371,current=372):
    totals={previous:[0]*3,current:[0]*3}
    for mask,label in MASKS.items():
        a,old=read(folder,previous,mask)
        b,new=read(folder,current,mask)
        assert a['core']==b['core']
        if mask.bit_count()==1:
            for v,rows in ((previous,old),(current,new)):
                for j,n in enumerate(rows[1]): totals[v][j]+=n
        print(label,a['load_ms'],b['load_ms'],a['p50_ms'],b['p50_ms'],b['p95_ms'],old[-1],new[-1])
        if old!=new: print('Changed recognition counts',label,old,new)
    print(totals)


if __name__=='__main__':
    folder=Path(sys.argv[1])
    if (folder/'372-1.txt').is_file(): report(folder)
    else: report(folder,370,371)
