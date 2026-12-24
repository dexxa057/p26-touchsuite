"""Exploratory language switching trials, reported separately from the training-oriented matrix."""
import runpy
import tempfile
from pathlib import Path

here=Path(__file__).resolve().parent
suite=runpy.run_path(str(here.parent/'scripts/verify_v3_audit.py'))
run=suite["run"]
with tempfile.TemporaryDirectory() as tmp:
    work=Path(tmp)
    suite["prepare_java"](work)
    cp='out:'+suite["ANDROID_JAR"]
    run([suite["JAVAC"],"--release","11","-cp",cp,"-d","out",str(here/'Probe.java')],work)
    (work/'empty').touch()
    for mask in [7,63,511]:
        lines=run([suite["JAVA"],"-Xmx512m","-Dmask="+str(mask),"-cp",cp,
                   "com.zinwa.p26touch.Probe","empty","mix","101081",str(here/'switching.tsv')],work)
        matched=0
        for line in lines.splitlines():
            group,kind,raw,target,actual=line.split('\t')
            if target!=actual: print(mask,raw,target,actual,sep='\t')
            matched+=target==actual
        assert len(lines.splitlines())==20
        print(mask,matched,'/20',flush=True)
