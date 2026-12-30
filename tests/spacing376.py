"""Paired natural typing and dropped-space replay. Keep the text in temporary folders."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import csv
from hashlib import sha256
from pathlib import Path
import runpy
import tempfile
from natural371 import examples

ROOT = Path(__file__).resolve().parents[1]
LANGS = ('fra','eng','tur','deu','spa','ita')


def inputs(folder, code):
    lang = code[:2]
    base = list(examples(folder/(code+'.tsv.bz2'), lang))
    assert len(base) == 1000
    missed = []
    for _, _, text, _ in base:
        positions = [i for i,c in enumerate(text) if c==' ']
        index = int.from_bytes(sha256(text.encode()).digest()[-4:], 'big') % len(positions)
        pos = positions[index]
        missed.append((lang, 'space', text[:pos]+text[pos+1:], text))
    return base+missed


def replay(job):
    source, hybrid, rows = job
    suite = runpy.run_path(str(source/'scripts/verify_v3_audit.py'))
    run = suite['run']
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        suite['prepare_java'](work)
        cp = 'out:'+suite['ANDROID_JAR']
        run([suite['JAVAC'], '--release', '11', '-cp', cp, '-d', 'out',
             str(ROOT/'tests/Probe.java')], work)
        (work/'empty').touch()
        results = []
        for i, code in enumerate(LANGS):
            data = rows[i]
            with (work/'input.tsv').open('w') as stream:
                csv.writer(stream, delimiter='\t', lineterminator='\n').writerows(data)
            output = run([suite['JAVA'], '-Xmx512m', f'-Dmask={1<<i}',
                          '-Dhybrid='+str(hybrid).lower(), '-cp', cp,
                          'com.zinwa.p26touch.Probe', 'empty', code[:2], '101081', 'input.tsv'], work)
            lines = [line.split('\t') for line in output.splitlines()]
            assert len(lines)==len(data) and all(t[1:4]==list(r[1:]) for t,r in zip(lines,data))
            results.append([t[4] for t in lines])
            print('done', source.name, hybrid, code, flush=True)
        return results


def normalized(text):
    return text.lower().replace("i\u0307", "i")


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('inputs','ref374','ref375','report'):
        parser.add_argument(name, type=Path)
    parser.add_argument('--hybrid-reference', action='store_true',
                        help='Use the hybrid option of a dual-profile reference such as v3.7.11.')
    args = parser.parse_args()
    rows = [inputs(args.inputs, code) for code in LANGS]
    jobs = [(p.resolve(),flag,rows) for p,flag in
            ((args.ref374,False),(ROOT,False),(args.ref375,args.hybrid_reference),(ROOT,True))]
    with ThreadPoolExecutor(4) as pool:
        a, b, c, d = pool.map(replay, jobs)
    failed = False
    with args.report.open('w') as stream:
        writer = csv.writer(stream, lineterminator='\n')
        writer.writerow(['profile','language','sample','n','different','exact_before','exact_after','gains','losses'])
        for profile, old, new in (('stable',a,b),('hybrid',c,d)):
            for idx, code in enumerate(LANGS):
                for label, lo in [('original',0),('space',1000)]:
                    cases = rows[idx][lo:lo+1000]
                    before = old[idx][lo:lo+1000]
                    after = new[idx][lo:lo+1000]
                    diff = sum(x!=y for x,y in zip(before, after))
                    hits = [(normalized(x)==r[3], normalized(y)==r[3])
                            for r,x,y in zip(cases,before,after,strict=True)]
                    gain, loss = hits.count((False,True)), hits.count((True,False))
                    writer.writerow([profile,code,label,len(cases),diff,sum(x for x,y in hits),
                                     sum(y for x,y in hits),gain,loss])
                    failed |= loss>0 or (label=='original' and diff>0)
    raise SystemExit(int(failed))
