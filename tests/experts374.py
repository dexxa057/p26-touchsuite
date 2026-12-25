"""Post-freeze ablations on the JVM. Keep the neural network, language
indexes, twelve-way scoring and display rules fixed. No APK modifications.
"""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import runpy
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
LANGS = 'fr en tr de es it zh ko ja'.split()
suite = runpy.run_path(str(ROOT/'scripts/verify_v3_audit.py'))
run = suite['run']


def score(variant, data, original, reserve):
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        suite['prepare_java'](work)
        cp = 'out:'+suite['ANDROID_JAR']
        model = work/'WindowModel.java'
        text = model.read_text()
        if variant == 'literal':
            match = 'if(count>=3)for(int layout:MASKS)'
            assert text.count(match) == 1
            text = text.replace(match,'if(false)for(int layout:MASKS)')
        if variant == 'legacy':
            match = 'if(skip!=null && !partial)n=skip.complete(w,outputs,n,count,lang);'
            assert text.count(match) == 1
            text = text.replace(match,'')
        if variant == 'previous-data':
            match = 'table(c,"skip_"+lang+".idx",prepared)'
            assert text.count(match) == 1
            text = text.replace(match, '''ByteBuffer.wrap(java.nio.file.Files.readAllBytes(
                java.nio.file.Path.of(System.getProperty("older"),"skip_"+lang+".idx")))''')
        model.write_text(text)
        driver = (ROOT/'tests/Score374.java').read_text()
        driver = driver.replace('        boolean chars=', '''        WindowModel m=WindowModel.load(new Context(),Prefs.LANG_CODES[Integer.numberOfTrailingZeros(mask)]);
        if(m==null || m.skip==null)throw new AssertionError("unavailable expert");
        boolean chars=''')
        (work/'Score374.java').write_text(driver)
        run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',model.name,'Score374.java'],work)

        def evaluate(i):
            lang = LANGS[i]
            files = [data/f'{group}_{lang}.tsv' for group in
                     ('eval','assistant_test','chat_test','requests','korean')]
            files.append(reserve/f'unseen_{lang}.tsv')
            cmd = [suite['JAVA'],'-Xmx490m','-Dmask='+str(1<<i),'-Dolder='+str(original),
                   '-cp',cp,'com.zinwa.p26touch.Score374']
            rows = run(cmd+list(map(str,files)),work).splitlines()
            assert len(rows) == len(files)
            return '\n'.join(variant+' '+row for row in rows)
        with ThreadPoolExecutor(3) as pool:
            for lines in pool.map(evaluate,range(len(LANGS))):
                print(lines,flush=True)


if __name__ == '__main__':
    data, original, reserve = [Path(p).resolve() for p in sys.argv[1:]]
    for variant in ('legacy','literal','previous-data','full'):
        score(variant,data,original,reserve)
