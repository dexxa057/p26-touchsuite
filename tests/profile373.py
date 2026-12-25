"""Check memorisation, withdrawal of consent and purge on isolated rehearsal profiles."""
from pathlib import Path
import runpy
import sys
import tempfile

here=Path(__file__).resolve().parent
data=Path(sys.argv[1]).resolve()
suite=runpy.run_path(str(here.parent/'scripts/verify_v3_audit.py'))
run=suite['run']
with tempfile.TemporaryDirectory() as work:
    w=Path(work)
    suite['prepare_java'](w)
    cp='out:'+suite['ANDROID_JAR']
    run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(here/'Profile373.java')],w)
    for i,lang in enumerate('fr en tr de es it zh ko ja'.split()):
        cmd=[suite['JAVA'],'-Xmx650m','-Dmask='+str(1<<i),'-cp',cp,'com.zinwa.p26touch.Profile373']
        files=[str(data/(prefix+lang+'.tsv')) for prefix in ('assistant_','chat_test_')]
        print(run(cmd+files,w).strip(),flush=True)
