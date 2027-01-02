"""Use an unmodified v3.8.2 checkout as the frozen teacher. No user text or evaluation inputs."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import runpy, tempfile,sys
def collect(source,corpus,dest):
    suite=runpy.run_path(str(source/'scripts/verify_v3_audit.py'))
    run=suite['run']
    dest.mkdir(exist_ok=True,parents=True)
    with tempfile.TemporaryDirectory() as t:
        work=Path(t)
        suite['prepare_java'](work)
        cp="out:"+suite['ANDROID_JAR']
        run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(Path(__file__).with_name('ResidualSamples.java').resolve())],work)
        def trial(job):
            i,lang=job
            cwd=work/lang
            cwd.mkdir()
            for item in ('out','android'):(cwd/item).symlink_to(work/item)
            out=dest/('residual_'+lang)
            run([suite['JAVA'],'-Xmx390m',f'-Dmask={1<<i}','-cp',cp,'com.zinwa.p26touch.ResidualSamples',str(corpus/('train_'+lang)),str(out)],cwd)
            print(lang,sum(1 for _ in out.open()),flush=True)
        with ThreadPoolExecutor(3) as pool:list(pool.map(trial,enumerate('fr en tr de es it zh ko ja'.split())))
if __name__=='__main__':collect(*(Path(s).resolve() for s in sys.argv[1:]))
