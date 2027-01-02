"""Cross-check the packaged dialogue index using the actual Java code."""
from pathlib import Path
import tempfile
import runpy

root=Path(__file__).resolve().parents[1]
suite=runpy.run_path(str(root/'scripts/verify_v3_audit.py'))
with tempfile.TemporaryDirectory() as work:
    w=Path(work)
    suite['prepare_java'](w)
    cp='out:'+suite['ANDROID_JAR']
    suite['run']([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(root/'tests/Packed383.java')],w)
    print(suite['run']([suite['JAVA'],'-cp',cp,'com.zinwa.p26touch.Packed383',
            str(root/'dist/P26TouchSuite.apk'),str(root/'android/assets')],w))
