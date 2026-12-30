"""Model format, local suggestions, privacy and cursor behavior."""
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
         str(here / "Release380.java")], work)
    print(run([suite["JAVA"], "-cp", cp, "com.zinwa.p26touch.Release380"], work).strip())
