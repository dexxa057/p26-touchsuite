"""Measure the actual quantized predictor in a private host JVM."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import runpy,sys,tempfile
root=Path(__file__).resolve().parents[1]
suite=runpy.run_path(str(root/'scripts/verify_v3_audit.py'))
run=suite['run']
with tempfile.TemporaryDirectory() as tmp:
    w=Path(tmp)
    suite['prepare_java'](w)
    cp='out:'+suite['ANDROID_JAR']
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(root/'tests/RankSamples374.java')],w)
    folder=Path(sys.argv[1]).resolve()
    def sample(job):
        i,l,option=job
        run([suite['JAVA'],'-Xmx250m','-cp',cp,'com.zinwa.p26touch.RankSamples374',str(i),str(folder),str(option),str(root/'android/assets')],w)
        print(option.name,l,flush=True)
    jobs=[(i,l,Path(m).resolve()) for m in sys.argv[2:] for i,l in enumerate('fr en tr de es it zh ko ja'.split())
          if (Path(m)/('predict_'+l+'.idx')).exists()]
    with ThreadPoolExecutor(3) as pool:list(pool.map(sample,jobs))
