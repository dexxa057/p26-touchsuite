"""Read only fitting and development rows through the candidate Java runtime."""
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import runpy, sys, tempfile
from overlay import overlay,HERE

def generate(home):
    overlay(home)
    suite=runpy.run_path(str(home/'candidate/scripts/verify_v3_audit.py'))
    (home/'fits').mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        w=Path(tmp)
        suite['prepare_java'](w)
        cp='out:'+suite['ANDROID_JAR']
        suite['run']([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(HERE/'Examples375.java')],w)
        def run(i):
            lines=suite['run']([suite['JAVA'],'-Xmx290m',f'-Dmask={1<<i}','-cp',cp,
                'com.zinwa.p26touch.Examples375',str(i),str(home/'data'),str(home/'fits')],w)
            print(lines,flush=True,end='')
        with ThreadPoolExecutor(3) as pool:list(pool.map(run,range(9)))


if __name__=='__main__':generate(Path(sys.argv[1]).resolve())
