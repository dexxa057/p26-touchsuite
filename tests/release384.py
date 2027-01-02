"""Offline regression checks for the merged CLDR index, session and stroke."""
from pathlib import Path
import runpy
import tempfile

root=Path(__file__).resolve().parents[1]
src=root/'android/src/com/zinwa/p26touch'
suite=runpy.run_path(str(root/'scripts/verify_v3_audit.py'))
run=suite['run']
with tempfile.TemporaryDirectory() as tmp:
    work=Path(tmp)
    suite['prepare_java'](work)
    cp='out:'+suite['ANDROID_JAR']
    run([suite['JAVAC'],'--release','11','-encoding','UTF-8','-cp',cp,'-d','out',
         str(src/'EmojiCatalog.java'),str(src/'EmojiSearch.java'),str(root/'tests/Release384.java')],work)
    print(run([suite['JAVA'],'-cp',cp,'com.zinwa.p26touch.Release384',str(root/'android/assets')],work))
