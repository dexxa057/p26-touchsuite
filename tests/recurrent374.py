"""Post-freeze comparison of whole-word, data and recurrent ablations in isolated JVMs.
No benchmark inputs are passed to training or packing. The installed APK is untouched.
"""
import argparse
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import runpy
import tempfile

ROOT = Path(__file__).resolve().parents[1]
LANGS = 'fr en tr de es it zh ko ja'.split()
suite = runpy.run_path(str(ROOT/'scripts/verify_v3_audit.py'))


def run_variant(args, variant):
    run = suite['run']
    with tempfile.TemporaryDirectory() as temp:
        w = Path(temp)
        suite['prepare_java'](w)
        cp = 'out:' + suite['ANDROID_JAR']
        window = w/'WindowModel.java'
        reader = w/'SequenceModel.java'
        code = window.read_text()
        sequence = reader.read_text()
        if variant != 'release':
            marker = 'ModelData.open(c,"sequence.idx")'
            assert sequence.count(marker) == 1
            if variant == 'previous':
                if args.outputs:
                    old = 'loadForms(c),loadBias(c)'
                    assert sequence.count(old) == 1
                    sequence = sequence.replace(old, 'null,null')
                else:
                    code = code.replace('extra,wb,sk,SequenceModel.load(c)', 'extra,wb,sk,null')
            else:
                sequence = sequence.replace(marker, '''ByteBuffer.wrap(java.nio.file.Files.readAllBytes(
                    java.nio.file.Path.of(System.getProperty("expert"))))''')
                if variant == 'words':
                    marker = 'if(lang!=2 && lang!=7)return;'
                    assert sequence.count(marker) == 1
                    sequence = sequence.replace(marker, 'if(lang>=0)return;')
        if not args.outputs:
            # Keep the original GR74 ablation in its own vocabulary.
            sequence = sequence.replace('loadForms(c),loadBias(c)', 'null,null')
        # Record whether a ranking changed, never the predicted or typed text.
        marker = 'sequence.refine(w.recurrent,lang,options,w.ranks,w.features);'
        assert code.count(marker) == 1
        if args.outputs:
            marker='sequence.propose(w.recurrent,lang,options,w.ranks,w.features,w.keys);'
            assert code.count(marker)==1
            project='        project(w,lang);'
            assert sequence.count(project)==1
            sequence=sequence.replace(project,project+' Probe374.active++;')
            code=code.replace(marker,'''{
                List<String> old=new ArrayList<>(options);
                '''+marker+'''
                if(options.size()!=12 || !options.get(0).equals(old.get(0)) ||
                        new java.util.HashSet<>(options).size()!=12)
                    throw new AssertionError("different first choice or duplicate candidate");
                if(!old.subList(0,3).containsAll(options.subList(0,3)))Probe374.changed++;
            }''')
        else:
            code=code.replace(marker, '''{
                if(w.recurrent.length>0) {
                    Probe374.active++;
                    List<String> old=new ArrayList<>(options);
                    '''+marker+'''
                    if(!options.get(0).equals(old.get(0)) ||
                            !new java.util.HashSet<>(options).equals(new java.util.HashSet<>(old)))
                        throw new AssertionError("different first choice or pool");
                    if(!old.subList(0,3).containsAll(options.subList(0,3)))Probe374.changed++;
                }
            }''')
        reader.write_text(sequence)
        window.write_text(code)
        driver = (ROOT/'tests/Score374.java').read_text()
        driver = driver.replace('public final class Score374 {', 'public final class Probe374 { static int active,changed;')
        driver = driver.replace('        boolean chars=', '''        WindowModel m=WindowModel.load(new Context(),
                Prefs.LANG_CODES[Integer.numberOfTrailingZeros(mask)]);
        if(m==null || (Boolean.getBoolean("outputs") ? m.sequence==null ||
                m.sequence.canGenerate()==Boolean.getBoolean("previous") :
                (m.sequence==null)!=Boolean.getBoolean("previous")))throw new AssertionError("model missing");
        boolean chars=''')
        driver = driver.replace('            int n=0,', '            active=changed=0; int n=0,')
        driver = driver.replace('saved=%d/%d%n', 'saved=%d/%d scored=%d changed=%d%n')
        driver = driver.replace('one,three,saved,keys);', 'one,three,saved,keys,active,changed);')
        (w/'Probe374.java').write_text(driver)
        run([suite['JAVAC'], '--release', '11', '-cp', cp, '-d', 'out', 'Probe374.java',
             reader.name, window.name], w)

        def evaluate(i):
            lang = LANGS[i]
            files = [args.data/f'{name}_{lang}.tsv' for name in
                     ('eval', 'chat_test', 'assistant_test', 'requests', 'korean')]
            files += [args.held/f'{name}_{lang}.tsv' for name in ('dialogue', 'aya')]
            files.extend([args.reserve/f'unseen_{lang}.tsv', args.long/f'unseen_{lang}.tsv'])
            cmd = [suite['JAVA'], '-Xmx490m', '-Dmask='+str(1<<i), '-cp', cp]
            if args.outputs:
                cmd.append('-Doutputs=true')
            if variant == 'previous':
                cmd.append('-Dprevious=true')
            if variant in ('words','base'):
                cmd.append('-Dexpert='+str(getattr(args, variant).resolve()/'sequence.idx'))
            rows = run(cmd+['com.zinwa.p26touch.Probe374', *map(str, files)], w).splitlines()
            assert len(rows)==len(files)
            rows[-2] = rows[-2].replace('unseen_', 'reserve_')
            rows[-1] = rows[-1].replace('unseen_', 'long_')
            return '\n'.join(variant+' '+row for row in rows)
        with ThreadPoolExecutor(3) as pool:
            for lines in pool.map(evaluate, range(len(LANGS))):
                print(lines, flush=True)


if __name__ == '__main__':
    cli = argparse.ArgumentParser()
    for name in ('data', 'held', 'reserve', 'long'):
        cli.add_argument(name, type=Path)
    for name in ('words', 'base'):
        cli.add_argument('--'+name, type=Path)
    cli.add_argument('--controls-only', action='store_true')
    cli.add_argument('--outputs', action='store_true', help='Compare full GR74 against the output generator')
    args = cli.parse_args()
    if args.outputs and (args.controls_only or args.words or args.base):
        cli.error('The generative comparison uses the verified GR74 vocabulary only')
    if not args.controls_only:
        for name in ('previous', 'release'):
            run_variant(args, name)
    for name in ('words', 'base'):
        if getattr(args, name):
            run_variant(args, name)
