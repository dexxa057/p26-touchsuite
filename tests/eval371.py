"""Measure both models on exactly the same held-out sentences in isolated JVMs."""
from pathlib import Path
import sys, runpy, tempfile
here=Path(__file__).resolve().parent
suite=runpy.run_path(str(here.parent/'scripts/verify_v3_audit.py'))
run=suite['run']
with tempfile.TemporaryDirectory() as temp:
    work=Path(temp)
    suite['prepare_java'](work)
    cp='out:'+suite['ANDROID_JAR']
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(here/'Predictions.java')],work)
    (work/'android').unlink()
    folder=work/'android/assets'
    folder.mkdir(parents=True)
    source=here.parent/'android/assets'
    for f in source.iterdir():
        if f.suffix in ('.bin','.idx','.tsv') and not f.name.startswith(('next_','context_')):
            (folder/f.name).symlink_to(f)
    for i,lang in enumerate('fr en tr de es it zh ko ja'.split()):
        cmd=[suite['JAVA'],'-Xmx512m','-Dmask='+str(1<<i),'-cp',cp,'com.zinwa.p26touch.Predictions']
        f=source/f'context_{lang}.idx'
        if not f.exists(): f=source/f'next_{lang}.idx'
        for stage in ['base','rank']:
            if stage=='rank': (folder/f.name).symlink_to(f)
            for path in [Path(sys.argv[1])/f'eval_{lang}.tsv', Path(sys.argv[2])/f'held_{lang}.tsv']:
                print(lang,stage,path.stem,run(cmd+[str(path.resolve()),'history'],work).strip(),flush=True)
