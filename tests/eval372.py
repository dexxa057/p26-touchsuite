"""Score the actual production code, including its enabled ranking and data."""
from pathlib import Path
import runpy,sys,tempfile
here=Path(__file__).resolve().parent
suite=runpy.run_path(str(here.parent/'scripts/verify_v3_audit.py'))
run=suite['run']
with tempfile.TemporaryDirectory() as tmp:
    w=Path(tmp)
    suite['prepare_java'](w)
    cp='out:'+suite['ANDROID_JAR']
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(here/'Predictions.java')],w)
    for i,lang in enumerate('fr en tr de es it zh ko ja'.split()):
        cmd=[suite['JAVA'],'-Xmx650m','-Dmask='+str(1<<i),'-cp',cp,'com.zinwa.p26touch.Predictions']
        for filename in ['eval_'+lang,'assistant_'+lang,'held_'+lang]:
            folder=Path(sys.argv[2] if filename.startswith('held_') else sys.argv[1])
            f=folder/(filename+'.tsv')
            print(lang,filename,run(cmd+[str(f.resolve()),'history'],w).strip(),flush=True)
