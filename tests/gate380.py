"""Cross-check host scores and the two APKs' instrumentation logs without averaging away regressions.

Usage: python3 tests/gate380.py workdir results.csv [--versions 380 381]
The work directory contains base.csv and final.csv (language380.py), plus
bench/{before,release}/{predict-0,new-0,predict-1,new-1,prefix-0,prefix-1,swipe}-MASK.txt.
"""
from pathlib import Path
import argparse
import base64
import csv
import re

LANGUAGES = 'fr en tr de es it zh ko ja'.split()
PROFILES = ('stable', 'hybrid')
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("work", type=Path)
parser.add_argument("output", type=Path)
parser.add_argument("--versions", type=int, nargs=2, default=(3711, 380))
args = parser.parse_args()
work, output = args.work, args.output
baseline, release = args.versions
report = []


def row(platform, lang, profile, series, letters, a, b, added="", lost=""):
    label = platform, lang, profile, series, letters
    if not (a[0] == b[0] > 0 and a[1] <= b[1] and a[2] <= b[2]
            and 0 <= a[1] <= a[2] <= a[0] and 0 <= b[1] <= b[2] <= b[0]):
        raise ValueError(f'{label} regression or invalid counts {a} -> {b}')
    report.append([*label, a[0], a[1], b[1], a[2], b[2], added, lost])


def decode(bits, counts):
    first, trio = (int.from_bytes(base64.b64decode(b, validate=True), 'little') for b in bits)
    if ((first.bit_count(), trio.bit_count()) != counts[1:] or first & ~trio or
            trio.bit_length() > counts[0]):
        raise ValueError(f'Inconsistent per-example results for {counts}')
    return first, trio


def host(file):
    with (work / file).open() as f:
        data = list(csv.reader(f))[1:]
    table = {tuple(r[:4]): tuple(map(int, r[4:7])) for r in data}
    assert len(table) == len(data) == 108
    flags = {tuple(r[:4]): decode(r[7:], table[tuple(r[:4])]) for r in data}
    return table, flags


def read(variant, stem, mask):
    p = work / 'bench' / variant / f'{stem}-{mask}.txt'
    text = p.read_text()
    if 'INSTRUMENTATION_CODE: -1' not in text:
        raise ValueError(f'Incomplete trial {p}')
    return text


def numbers(text, timed=False):
    key = 'timed' if timed else 'top'
    return tuple(int(re.search(r'\b' + k + r'=(\d+)\b', text)[1]) for k in ('n', key+'1', key+'3'))


(old, old_flags), (new, new_flags) = host('base.csv'), host('final.csv')
variants = ('before', 'release')
for i, lang in enumerate(LANGUAGES):
    mask = 1 << i
    for rank, profile in enumerate(PROFILES):
        for series, stem in (('eval', 'predict'), ('new', 'new')):
            for letters in range(4 if i < 6 else 1):
                key = profile, lang, series, str(letters)
                first0, trio0 = old_flags[key]
                first1, trio1 = new_flags[key]
                assert first0 == first1, key
                changes = ((trio1 & ~trio0).bit_count(), (trio0 & ~trio1).bit_count())
                row('JVM', lang, profile, series, letters, old[key], new[key], *changes)
                if letters:
                    for variant, ref, flags in zip(variants, (old, new), (old_flags, new_flags)):
                        text = read(variant, f'prefix-{rank}', mask)
                        match = re.search(rf'PREFIX {lang} {series} {letters} n=(\d+) top1=(\d+) top3=(\d+) first=(\S*) trio=(\S*)', text)
                        assert match, (variant, key)
                        assert tuple(map(int, match.groups()[:3])) == ref[key]
                        assert decode(match.groups()[3:], ref[key]) == flags[key], (variant, key)
                    row('P26', lang, profile, series, letters, old[key], new[key], *changes)
            trials = [read(v, f'{stem}-{rank}', mask) for v in variants]
            for trial in trials:
                assert f'PREDICT {lang} ' in trial
            for v, trial in enumerate(trials):
                assert numbers(trial) == (old, new)[v][profile, lang, series, '0']
            row('P26', lang, profile, series, 0, *map(numbers, trials))
    trials = [read(v, 'swipe', mask) for v in variants]
    for trial in trials:
        assert f'SWIPE mask={mask} ' in trial and ' exact=2500 ' in trial
        assert float(re.search(r'load_ms=([\d.]+)', trial)[1]) < 500
        assert ' candidates=600 ' in trial
    for section, count in (('WORDS', 12), ('SAMPLE', 1200)):
        for timed in (False, True):
            values = [numbers(s.split(' '+section+' ')[1], timed) for s in trials]
            assert values[0][0] == count
            row('P26', lang, 'swipe', section.lower()+('-timed' if timed else ''), '', *values)

assert len(report) == 252
with output.open('w', newline='') as f:
    csv.writer(f, lineterminator='\n').writerows([
        ['platform','lang','profile','series','letters','n',f'first_{baseline}',f'first_{release}',
         f'trio_{baseline}',f'trio_{release}','new_hits','lost_hits'], *report])
for platform in ('JVM','P26'):
    for profile in (*PROFILES, 'swipe'):
        for prefix in (False, True):
            rows=[r for r in report if r[0]==platform and r[2]==profile and bool(r[4])==prefix]
            if rows:
                print(platform,profile,'prefix' if prefix else 'no_prefix',*[sum(r[i] for r in rows) for i in range(5,10)])
print('PASS', len(report), 'comparisons')
