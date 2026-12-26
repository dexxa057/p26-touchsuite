"""Repeat the typing regression tests in an isolated offline editor."""
from pathlib import Path
import runpy
import tempfile

here = Path(__file__).resolve().parent
suite = runpy.run_path(str(here.parent/'scripts/verify_v3_audit.py'))
run = suite['run']
with tempfile.TemporaryDirectory() as tmp:
    work = Path(tmp)
    suite['prepare_java'](work)
    cp = 'out:'+suite['ANDROID_JAR']
    run([suite['JAVAC'], '--release', '11', '-cp', cp, '-d', 'out',
         str(here/'Editing.java'), str(here/'Release376.java')], work)
    for idx in range(6):
        print(run([suite['JAVA'], '-Xmx512m', '-Dmask='+str(1<<idx), '-cp', cp,
                   'com.zinwa.p26touch.Release376'], work).strip(), flush=True)
