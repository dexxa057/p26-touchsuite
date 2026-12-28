"""Exercise the IME half of the gesture checks, with both prediction profiles."""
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
         *(str(here / (cls + ".java")) for cls in ("Editing", "Release374", "Release378"))], work)
    for hybrid in ("false", "true"):
        print(run([suite["JAVA"], "-Xmx512m", "-Dmask=1", "-Dhybrid=" + hybrid, "-cp", cp,
                   "com.zinwa.p26touch.Release378"], work).strip(), "hybrid=" + hybrid, flush=True)
