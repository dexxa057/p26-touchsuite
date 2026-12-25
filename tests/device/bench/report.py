"""Validate saved Measure outputs from each APK and compare medians and exact results."""
from pathlib import Path
import re
import statistics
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


def results373(folder):
    def summary(name,kind):
        lines=(folder/name).read_text().splitlines()
        assert 'INSTRUMENTATION_CODE: -1' in lines,name
        line,=[v for v in lines if 'stream='+kind+' ' in v]
        return line

    def stat(line,field):
        return int(re.search(r'\b'+field+r'=(\d+)\b',line)[1])

    for fresh,expected in [(1,'false'),(0,'true')]:
        trials=[summary(f'load-{fresh}-{i}.txt','START') for i in range(1,31)]
        for line in trials:
            assert f'cached={expected}' in line and stat(line,'mask')==511,line
            assert 0<stat(line,'early_ms')<=stat(line,'load_ms') and stat(line,'first_swipe_us')>0
        for name in ('early_ms','load_ms','index_ms','reading_ms','paths_ms','first_swipe_us'):
            a=sorted(stat(line,name) for line in trials)
            print('cached='+expected,name,'median',statistics.median(a),'p95',a[28],'max',a[-1])

    for layout in range(3):
        line=summary(f'dict-{layout}.txt','IDENTICAL')
        assert stat(line,'n')==268076
    print('All three dictionary layouts match')
    predicted=[]
    timed=[]
    coverage=folder/'coverage373.log'
    for mask,code in MASKS.items():
        read(folder,373,mask)
        if mask.bit_count()!=1: continue
        sample=summary(f'373-{mask}.txt','SWIPE').split(' SAMPLE ')[1]
        row=[stat(sample,x) for x in ('n','timed1','timed3')]
        assert 0<=row[1]<=row[2]<=row[0]==1200
        timed.append(row)
        line=summary(f'predict-{mask}.txt','PREDICT')
        assert 'PREDICT '+code.lower()+' ' in line
        row=[stat(line,x) for x in ('n','top1','top3')]
        assert 0<=row[1]<=row[2]<=(664 if mask==128 else 1000)==row[0]
        if coverage.is_file():
            ref,=[s for s in coverage.read_text().splitlines() if s.startswith('eval_'+code.lower()+'.tsv ')]
            assert row==[stat(ref,x) for x in ('n','top1','top3')],code
        predicted.append(row)
    print('Timed Swipe n/top1/top3',list(map(sum,zip(*timed))))
    print('Next words n/top1/top3',list(map(sum,zip(*predicted))))


if __name__=='__main__':
    folder=Path(sys.argv[1])
    if (folder/'373-1.txt').is_file():
        if (folder/'372-1.txt').is_file(): report(folder,372,373)
        if (folder/'load-1-1.txt').is_file(): results373(folder)
    elif (folder/'372-1.txt').is_file(): report(folder)
    else: report(folder,370,371)
