"""Export prediction, Swipe and start times from one P26 comparison."""
import argparse
import csv
import re
from pathlib import Path


LANGS = 'fr en tr de es it zh ko ja'.split()
HEADER = ['version', 'lang', 'mode', 'profile', 'series', 'run', 'n',
          'p50_ms', 'p95_ms', 'p99_ms', 'early_ms', 'load_ms']


def trial(path, prefix):
    log = path.read_text()
    result = re.findall(r'^INSTRUMENTATION_RESULT: stream=(.*)$', log, re.M)
    if (len(result) != 1 or not result[0].startswith(prefix + ' ') or
            'INSTRUMENTATION_CODE: -1' not in log.splitlines()):
        raise ValueError(f'Incomplete or mismatched trial in {path}')
    return dict(re.findall(r'(\w+)=(\S+)', result[0]))


def percentiles(row, unit):
    samples = [row[f'p{n}_{unit}'] for n in (50, 95, 99)]
    p50, p95, p99 = map(float, samples)
    if not 0 < p50 <= p95 <= p99:
        raise ValueError(f'Invalid percentiles {samples}')
    if unit == 'us':
        return [f'{float(v) / 1000:.5f}' for v in samples]
    return samples


def observations(work, version, variant):
    accuracy = work / 'bench' / variant
    timings = work / 'awake' / variant
    for i, lang in enumerate(LANGS):
        mask = 1 << i
        for r, profile in enumerate(('stable', 'hybrid')):
            for stem, series in [('predict', 'eval'), ('new', 'new')]:
                row = trial(accuracy / f'{stem}-{r}-{mask}.txt', f'PREDICT {lang}')
                yield [version, lang, 'prediction', profile, series, 1, int(row['n']),
                       *percentiles(row, 'ms'), '', '']
        for t in range(5):
            path = timings / f'{t}-{mask}.txt'
            row = trial(path, f'FIXED mask={mask}')
            if int(row['hits']) != 600:
                raise ValueError(f'Expected three suggestions per decode in {path}')
            yield [version, lang, 'swipe', '', 'fixed', t + 1, 200,
                   *percentiles(row, 'us'), '', '']
    for t in range(5):
        for series, cached in [('cold', 'false'), ('warm', 'true')]:
            path = timings / f'{t}-{series}.txt'
            row = trial(path, 'START mask=511')
            early, load = int(row['early_ms']), int(row['load_ms'])
            if row['cached'] != cached or not 0 < early <= load:
                raise ValueError(f'Invalid start or wrong cache state in {path}')
            yield [version, 'all', 'start', '', series, t + 1, 1, '', '', '', early, load]


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('work', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    rows = [HEADER]
    for version, variant in [('380', 'before'), ('381', 'release')]:
        rows.extend(observations(args.work, version, variant))
    with args.output.open('w', newline='') as stream:
        csv.writer(stream, lineterminator='\n').writerows(rows)
