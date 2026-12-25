"""Post-fit headroom of GR74 alone, with GO74/OB74 explicitly disabled.
Never send labels to the decoder. See proposals374.py for the full generator.
Only counts leave the isolated host process. There is no model output or tuning.
"""
from pathlib import Path
import runpy
import sys
import tempfile

root = Path(__file__).resolve().parents[1]
suite = runpy.run_path(str(root/'scripts/verify_v3_audit.py'))
run = suite['run']
with tempfile.TemporaryDirectory() as temp:
    w = Path(temp)
    suite['prepare_java'](w)
    cp = 'out:'+suite['ANDROID_JAR']
    model = w/'WindowModel.java'
    source = model.read_text()
    marker = 'sequence.refine(w.recurrent,lang,options,w.ranks,w.features);'
    assert source.count(marker) == 1
    model.write_text(source.replace(marker, '''{
                if(w.recurrent.length>0)Reach374.eligible=new ArrayList<>(options);
                '''+marker+'''
            }'''))
    driver = (root/'tests/Score374.java').read_text()
    driver = driver.replace('public final class Score374 {',
                            'public final class Reach374 { static List<String> eligible;')
    driver = driver.replace('            int n=0,', '            int active=0,misses=0,reachable=0,n=0,')
    driver = driver.replace('                List<String> result=', '''                eligible=null;
                List<String> result=''')
    driver = driver.replace('                n++;', '''                n++;
                if(eligible!=null) {
                    active++;
                    if(result.stream().noneMatch(r[2]::equalsIgnoreCase)) {
                        misses++;
                        if(eligible.stream().anyMatch(r[2]::equalsIgnoreCase))reachable++;
                    }
                }''')
    driver = driver.replace('saved=%d/%d%n', 'active=%d active_misses=%d in_pool=%d potential=%d%n')
    driver = driver.replace('one,three,saved,keys);', 'one,three,active,misses,reachable,three+reachable);')
    (w/'Reach374.java').write_text(driver)
    reader = w/'SequenceModel.java'
    code = reader.read_text()
    marker = 'loadForms(c),loadBias(c)'
    assert code.count(marker) == 1
    reader.write_text(code.replace(marker, 'null,null'))
    run([suite['JAVAC'], '--release', '11', '-cp', cp, '-d', 'out', 'Reach374.java',
         model.name, reader.name], w)
    data = Path(sys.argv[1]).resolve()
    for i, lang in enumerate('fr en tr de es it zh ko ja'.split()):
        print(run([suite['JAVA'], '-Xmx490m', '-Dmask='+str(1<<i), '-cp', cp,
                   'com.zinwa.p26touch.Reach374', str(data/f'eval_{lang}.tsv')], w).strip(), flush=True)
