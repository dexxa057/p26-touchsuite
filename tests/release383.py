"""Exercise the 3.8.3 conversational model, Swipe, guarded edits and learning."""
from pathlib import Path
import runpy
import tempfile

here = Path(__file__).resolve().parent
suite = runpy.run_path(str(here.parent / "scripts/verify_v3_audit.py"))
run = suite["run"]
with tempfile.TemporaryDirectory() as tmp:
    work = Path(tmp)
    suite["prepare_java"](work)
    cp = "out:" + suite["ANDROID_JAR"]
    run([suite["JAVAC"], "--release", "11", "-encoding", "UTF-8", "-cp", cp, "-d", "out",
         *(str(here / (cls + ".java")) for cls in ("Editing", "Release374", "Release381","Release382","Release383"))], work)
    for hybrid in ("false", "true"):
        for mask in (1,2,3,511):
            print(run([suite["JAVA"], "-Xmx512m", "-Dmask="+str(mask), "-Dhybrid=" + hybrid, "-cp", cp,
                   "com.zinwa.p26touch.Release383"], work).strip(), "hybrid=" + hybrid, flush=True)
