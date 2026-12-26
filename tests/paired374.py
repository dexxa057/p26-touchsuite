"""Paired changes on public inputs. Extract only hit flags from isolated JVMs.
Compare the original IME, the updated IME with the same twelve options before
tree scoring, and the updated IME. No training or changes to the APK.
"""
from concurrent.futures import ThreadPoolExecutor
import argparse
from pathlib import Path
import runpy
import tempfile

ROOT = Path(__file__).resolve().parents[1]
LANGS = 'fr en tr de es it zh ko ja'.split()
SPLITS = ['eval', 'assistant_test', 'chat_test', 'requests', 'korean', 'trees', 'unseen']


def collect(source, raw=False, pools=None):
    suite = runpy.run_path(str(source / 'scripts/verify_v3_audit.py'))
    run = suite['run']
    records = {}
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        suite['prepare_java'](work)
        cp = 'out:' + suite['ANDROID_JAR']
        scoring = (ROOT / 'tests/Score374.java').read_text()
        start = scoring.index('                n++;')
        end = scoring.index('        }\n    }\n}', start)
        # Keep the same input fields, normalization, word selection and UI order.
        # Each line of output holds the results of one file, including empty files.
        scoring = scoring[:start] + r'''
                System.out.print(result.get(1).equalsIgnoreCase(r[2]) ? '1' :
                    result.stream().anyMatch(r[2]::equalsIgnoreCase) ? '3' : '0');
            }
            System.out.println();
''' + scoring[end:]
        (work / 'Score374.java').write_text(scoring)
        sources = ['Score374.java']
        if pools is not None:
            # Take a copy before agreement rules can remove or add words.
            decoder = work / 'GlideDecoder.java'
            code = decoder.read_text()
            marker = 'base=lm.supplement.window.predict(langIdx,p2,p1,history,12);'
            if code.count(marker) != 1:
                raise ValueError('Pool comparison requires two twelve-candidate builds')
            decoder.write_text(code.replace(marker,marker+' Score374.pool=new ArrayList<>(base);'))
            sources.append(decoder.name)
            scoring = scoring.replace('public final class Score374 {',
                'public final class Score374 { static List<String> pool;')
            scoring = scoring.replace('List<String> result=', 'pool=null; List<String> result=')
            scoring = scoring.replace('System.out.print(result.get(1)', '''
                // Non-word inputs can bypass next-word generation entirely.
                // Count those as misses and record them separately.
                if(pool!=null && (pool.size()!=12 || new HashSet<>(pool).size()!=12))
                    throw new AssertionError("Invalid candidate generator");
                System.out.print(pool==null ? '.' : pool.stream().anyMatch(r[2]::equalsIgnoreCase) ? '+' : '-');
                System.out.print(result.get(1)''')
            (work / 'Score374.java').write_text(scoring)
        if raw:
            window = work / 'WindowModel.java'
            text = window.read_text()
            call = 'if(ranker!=null && options.size()==12)ranker.order(options,w.features,w.ranks);'
            if 'sequence.refine(' in text:
                call = call.replace('w.ranks);', 'w.ranks,w.recurrent.order);')
            if text.count(call) != 1:
                raise ValueError('Could not isolate the tree scorer')
            # The hybrid's final pass consumes the original permutation.
            # Keep the raw control independent of every ranking model.
            if 'FinalRanker.features(' in text:
                marker = 'boolean finalPass=!partial && second!=null'
                assert text.count(marker) == 1
                text = text.replace(marker, 'boolean finalPass=false && second!=null')
            if 'sequence.refine(' in text:
                # The raw comparison bypasses both ranking stages.
                refinement = ('        if(!partial && ranker!=null && sequence!=null && options.size()==12)\n'
                              '            sequence.refine(w.recurrent,lang,options,w.ranks,w.features);')
                assert text.count(refinement) == 1
                text = text.replace(refinement, '')
                if 'sequence.propose(' in text:
                    proposal = ('        if(!partial && ranker!=null && sequence!=null && options.size()==12)\n'
                                '            sequence.propose(w.recurrent,lang,options,w.ranks,w.features,w.keys);')
                    assert text.count(proposal) == 1
                    text = text.replace(proposal, '')
            window.write_text(text.replace(call, ''))
            sources.append(window.name)
        run([suite['JAVAC'], '--release', '11', '-cp', cp, '-d', 'out', *sources], work)

        def evaluate(i):
            lang = LANGS[i]
            files = [data / f'{prefix}_{lang}.tsv' for prefix in SPLITS]
            files.extend(p / f'held_{lang}.tsv' for p in additional)
            lines = run([suite['JAVA'], '-Xmx420m', f'-Dmask={1 << i}', '-cp', cp,
                         'com.zinwa.p26touch.Score374', *map(str, files)], work).splitlines()
            for group, path, row in zip(groups, files, lines, strict=True):
                if pools is not None:
                    flags,row = row[::2],row[1::2]
                    if len(flags)!=len(row) or set(flags)-set('+-.'):
                        raise ValueError(f'Invalid pool flags for {path}')
                    pools[group,lang]=flags
                if set(row) - set('013') or len(row) != len(path.read_text().splitlines()):
                    raise ValueError(f'Invalid records for {path}')
                records[group, lang] = row

        with ThreadPoolExecutor(3) as pool:
            list(pool.map(evaluate, range(len(LANGS))))
    return records


def report(group, lang, old, raw, final):
    # Gains and losses count distinct positions on exactly the same ordered set.
    assert len(old) == len(raw) == len(final)
    for k in ('1', '13'):
        a, b, c = [[x in k for x in row] for row in (old, raw, final)]
        gains = sum(y and not x for x, y in zip(a, c))
        losses = sum(x and not y for x, y in zip(a, c))
        added = sum(y and not x for x, y in zip(b, c))
        removed = sum(x and not y for x, y in zip(b, c))
        print(group, lang, 'top' + k[-1], len(a), sum(a), sum(b), sum(c),
              gains, losses, added, removed, flush=True)


if __name__ == '__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('data',type=Path)
    parser.add_argument('initial',type=Path)
    parser.add_argument('additional',type=Path,nargs='*')
    parser.add_argument('--pool',type=Path,help='Write paired candidate recall before display rules')
    args=parser.parse_args()
    data = args.data.resolve()
    initial = args.initial.resolve()
    additional = [p.resolve() for p in args.additional]
    groups = SPLITS + [p.name for p in additional]
    if len(set(groups)) != len(groups):
        raise ValueError('Give each test directory a distinct name')
    before,after = ({},{}) if args.pool else (None,None)
    old = collect(initial,pools=before)
    raw = collect(ROOT, raw=True)
    final = collect(ROOT,pools=after)
    if args.pool:
        with args.pool.open('w') as stream:
            print('split lang n initial final gain loss bypass',file=stream)
            for split in groups:
                for lang in [*LANGS,'all']:
                    codes=LANGS if lang=='all' else [lang]
                    a,b=(''.join(rec[split,l] for l in codes) for rec in (before,after))
                    if any((x=='.')!=(y=='.') for x,y in zip(a,b,strict=True)):
                        raise ValueError(f'Generator entry conditions changed for {split} {lang}')
                    print(split,lang,len(a),a.count('+'),b.count('+'),
                          sum(x=='-' and y=='+' for x,y in zip(a,b,strict=True)),
                          sum(x=='+' and y=='-' for x,y in zip(a,b,strict=True)),a.count('.'),file=stream)
    print('split lang metric n initial raw final gain loss tree_gain tree_loss')
    for split in groups:
        for lang in LANGS:
            report(split, lang, old[split, lang], raw[split, lang], final[split, lang])
        report(split, 'all', *(''.join(rec[split, lang] for lang in LANGS)
                               for rec in (old, raw, final)))
