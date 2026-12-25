"""Measure language competition using fixed contexts. The script mode is explicit for CJK."""
from pathlib import Path
import runpy,sys,tempfile
here=Path(__file__).resolve().parent
root=Path(sys.argv[2]).resolve() if len(sys.argv)>2 else here.parent
data=Path(sys.argv[1]).resolve()
suite=runpy.run_path(str(root/'scripts/verify_v3_audit.py'))
run=suite['run']
with tempfile.TemporaryDirectory() as work:
    w=Path(work)
    suite['prepare_java'](w)
    cp='out:'+suite['ANDROID_JAR']
    code=(here/'Predictions.java').read_text().replace('Integer.getInteger("mask",1)','Integer.getInteger("target",1)')
    (w/'Predictions.java').write_text(code)
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out','Predictions.java'],w)
    for i,lang in enumerate('fr en tr de es it zh ko ja'.split()):
        for mask in [(1<<i)|(2 if i!=1 else 1),511]:
            cmd=[suite['JAVA'],'-Xmx650m','-Dmask='+str(mask),'-Dtarget='+str(1<<i),'-cp',cp,
                 'com.zinwa.p26touch.Predictions',str(data/('eval_'+lang+'.tsv')),'history']
            print(lang,mask,run(cmd,w).strip(),flush=True)
