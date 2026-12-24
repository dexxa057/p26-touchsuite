from pathlib import Path
import runpy
import tempfile

here=Path(__file__).resolve().parent
suite=runpy.run_path(str(here.parent/'scripts/verify_v3_audit.py'))
run=suite["run"]
with tempfile.TemporaryDirectory() as tmp:
    work=Path(tmp)
    suite["prepare_java"](work)
    cp='out:'+suite["ANDROID_JAR"]
    run([suite["JAVAC"],"--release","11","-cp",cp,"-d","out",
         str(here/'Editing.java'),str(here/'Release370.java')],work)
    failures=[]
    for mask in [1,8,16,511]:
        try:
            print(run([suite["JAVA"],"-Xmx512m","-Dmask="+str(mask),"-cp",cp,
                       "com.zinwa.p26touch.Release370"],work).strip(),flush=True)
        except RuntimeError as err:
            failures.append(str(err))
    if failures: raise SystemExit('\n'.join(failures))
