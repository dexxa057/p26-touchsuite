"""Hybrid routing, no reranking for partial input, and valid permutations."""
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
         str(here/'Release375.java')], work)
    print(run([suite['JAVA'], '-Xmx512m', '-Dhybrid=true', '-cp', cp,
               'com.zinwa.p26touch.Release375'], work).strip())
