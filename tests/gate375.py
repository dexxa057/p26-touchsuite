"""Cross-check paired JVM and P26 test results. Never publish from this script."""
import argparse
from collections import Counter
import csv
import math
from pathlib import Path
import re
import statistics
import sys

LANGS = 'fr en tr de es it zh ko ja'.split()
TARGET = (380, 420, 280, 350, 380, 360, 480, 133, 680)
SAMPLES = ['eval','new','chat_test','assistant_test','fresh','ko']
ADDITIONAL = ['held','first','second','third','fourth','requests','trees','unseen',
              'korean','conversation','long','reserve','dialogue','aya','newtree','newaya']


def read_panels(home):
    panels = {}
    for file in ('scores.txt', 'extra.txt', 'messages.txt'):
        with (home/file).open() as stream:
            for row in csv.DictReader(stream, delimiter=' '):
                if row['variant'] != 'candidate' or row['lang'] == 'all':
                    continue
                key = row['mode'], row['sample'], row['lang']
                values = tuple(int(row[c]) for c in ('n','old1','top1','old3','top3','gains','losses'))
                if key in panels and panels[key] != values:
                    raise ValueError(f'Inconsistent repeat {key}')
                panels[key] = values
    for mode in ('solo','pair','all'):
        expected = SAMPLES+ADDITIONAL+['messages'] if mode == 'solo' else ['new','eval','messages']
        for sample in expected:
            for lang in LANGS:
                n, a, b, x, y, g, l = panels[mode,sample,lang]
                assert 0 <= a <= x <= n and 0 <= b <= y <= n and y-x == g-l
                assert 0 <= g <= n-x and 0 <= l <= x
                if lang in ('fr','en','zh','ko','ja'):
                    assert (a,x,g,l) == (b,y,0,0), (mode,sample,lang)
                if sample == 'eval':
                    assert n == (664 if lang=='ko' else 1000)
                if sample == 'new':
                    assert n >= 100
    return panels


def value(text, key):
    return float(re.search(r'\b'+key+r'=([\d.]+)',text)[1])


def p95(items):
    return sorted(items)[math.ceil(len(items)*.95)-1]


def verify(home, panels, old=374, new=375):
    def report(name):
        text = (home/'device'/(name+'.txt')).read_text()
        if 'INSTRUMENTATION_CODE: -1' not in text:
            raise ValueError(f'Incomplete benchmark {name}')
        return text

    failures = []
    def check(label, passed):
        if not passed:
            failures.append(label)
            print('FAIL',label)

    for (mode,sample,lang), (n,a,b,x,y,g,l) in sorted(panels.items()):
        check(f'{mode} {sample} {lang} top1 {a} -> {b} / {n}', b>=a)
        check(f'{mode} {sample} {lang} top3 {x} -> {y} / {n}', y>=x)
    goals = [lang for lang,target in zip(LANGS,TARGET) if panels['solo','eval',lang][4] >= target]
    print('Historical targets met',goals)
    timing = []
    replay = Counter()
    samples = Counter()
    modes = ['solo','pair','all']
    for i,lang in enumerate(LANGS):
        mask = 1<<i
        for group in ('eval','new'):
            for mode in modes:
                n, a, b, x, y, _, _ = panels[mode,group,lang]
                for version,first,three in [(old,a,x),(new,b,y)]:
                    result = report(f'targets/{version}-{mode}-{group}-{mask}')
                    assert f'PREDICT {lang} n={n} top1={first} top3={three} ' in result, result
                    timing.append([version,mode,group,lang,n,first,three,
                                   *[value(result,k) for k in ('p50_ms','p95_ms','p99_ms')]])
        before, after = [report(f'targets/{v}-swipe-{mask}').split(' SAMPLE ')[1] for v in (old,new)]
        for field in ('n','top1','top3','timed1','timed3'):
            check(f'Swipe {lang} {field}', value(after,field)>=value(before,field))
            samples[field] += int(value(after,field))
        assert value(before,'n') == value(after,'n') == 1200
        print('Swipe p95 ms',lang,value(before,'path95'),value(after,'path95'))
        for gap in (500,300,200,100,50):
            line = next(r for r in report(f'replay-{mask}').splitlines() if f'gap={gap} ' in r)
            assert value(line,'n') == 1200
            replay[gap] += int(value(line,'top3'))
    print('Samples',dict(samples),'replay',dict(replay))
    assert replay == {500:10327,300:10312,200:10312,100:10312,50:10312}
    with (home/'p26.csv').open('w',newline='') as stream:
        writer = csv.writer(stream)
        writer.writerow(['version','mode','sample','language','n','first','trio','p50_ms','p95_ms','p99_ms'])
        writer.writerows(timing)
    for v in (old,new):
        for group in ('eval','new'):
            rows = [r for r in timing if r[0]==v and r[2]==group]
            print('Prediction ms',v,group,'median of p50',statistics.median(r[-3] for r in rows),
                  'max p95',max(r[-2] for r in rows))
    for mask in [1,128,256]:
        a,b = [report(f'paired/draw-{v}-{mask}') for v in [old,new]]
        assert value(a,'n') == value(b,'n') == 1200
        for field in ('top1','top3','timed1','timed3'):
            check(f'HUD {mask} {field}',value(b,field)>=value(a,field))
    for mask in [1<<i for i in range(9)]+[3,63,511]:
        record = report(f'{new}-{mask}')
        assert value(record,'exact') == 2500
        if mask == 511:
            print('Heap MiB',value(record,'heapMiB'))
    for layout in range(3):
        assert 'IDENTICAL n=268076' in report(f'dict-{layout}')
        assert 'cached=true' in report(f'stable-{layout}')
    for tag in ('damage','change-1','change-2','six','back-511'):
        assert 'cached=false' in report(tag)
    for fresh in (1,0):
        runs = [report(f'load-{fresh}-{k}') for k in range(1,31)]
        draws = [report(f'hud-{k}-{fresh}') for k in range(1,6)]
        assert all(('cached=false' if fresh else 'cached=true') in r for r in runs+draws)
        assert all(value(r,'hud_ms')>0 and value(r,'swipe_hud_us')>0 for r in draws)
        for field in ('early_ms','load_ms'):
            times = [value(r,field) for r in runs]
            print('Fresh',fresh,field,'median/p95/max',statistics.median(times),p95(times),max(times))
    for v, phases in [(old,(1,4)),(new,(2,3))]:
        for mask in (1,3,63,511):
            rows = [report(f'repeat/{v}-{p}-{r}-{mask}') for p in phases for r in (1,2,3)]
            assert all(value(r,'hits') == 600 for r in rows)
            print('Fixed',v,mask,*(statistics.median(value(r,k) for r in rows) for k in ('p50_us','p95_us')))
        for test in ('predict','sample'):
            rows = [report(f'french/{v}-{p}-{test}-{r}') for p in phases for r in (1,2,3)]
            if test=='sample':
                assert all(value(r,'exact')==2500 for r in rows)
                rows = [r.split(' SAMPLE ')[1] for r in rows]
            expected = 1196 if test=='sample' else 346
            assert all(value(r,'top3') == expected for r in rows)
            print('French',v,test,'p95 ms',statistics.median(
                value(r,'path95' if test=='sample' else 'p95_ms') for r in rows))
    print('P26/JVM parity',len(timing),'language panels')
    print('Declines',len(failures))
    return bool(failures)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('home',type=Path)
    folder = parser.parse_args().home
    sys.exit(int(verify(folder,read_panels(folder))))
