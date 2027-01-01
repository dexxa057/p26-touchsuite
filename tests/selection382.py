"""Check ARM64 GR74 and LM74 selection against independent stable sorts.

Point P26_SWIPE_LIBRARY at the directory containing the host JNI library.
"""
from pathlib import Path
import tempfile
import runpy
import os

here = Path(__file__).resolve().parent
suite = runpy.run_path(str(here.parent / "scripts/verify_v3_audit.py"))
native = Path(os.environ["P26_SWIPE_LIBRARY"]).resolve(strict=True)
with tempfile.TemporaryDirectory() as work:
    p = Path(work)
    suite["prepare_java"](p)
    cp = "out:" + suite["ANDROID_JAR"]
    suite["run"]([suite["JAVAC"], "--release", "11", "-cp", cp, "-d", "out", str(here/"CheckSelection.java")], p)
    print(suite["run"]([suite["JAVA"], "-Djava.library.path="+str(native), "-cp", cp,
                        "com.zinwa.p26touch.CheckSelection", str(here.parent / "android/assets")], p))
