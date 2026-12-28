"""Exercise the production IME, key positions, Shift states and symbol pages offline."""
from pathlib import Path
import runpy
import tempfile

here = Path(__file__).resolve().parent
suite = runpy.run_path(str(here.parent / 'scripts/verify_v3_audit.py'))
run = suite['run']
with tempfile.TemporaryDirectory() as root:
    work = Path(root)
    suite['prepare_java'](work)
    cp = 'out:' + suite['ANDROID_JAR']
    run([suite['JAVAC'], '--release', '11', '-encoding','UTF-8','-cp',cp,'-d','out',
         str(here.parent/'android/src/com/zinwa/p26touch/RibbonLayout.java'),
         str(here.parent/'android/src/com/zinwa/p26touch/EmojiCatalog.java'),
         str(here/'Editing.java'),str(here/'Symbols.java')], work)
    print(run([suite['JAVA'],'-Xmx512m','-Dmask=1','-cp',cp,
               'com.zinwa.p26touch.Symbols'], work), flush=True)
