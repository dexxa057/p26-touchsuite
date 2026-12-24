"""Compare the original and expanded model assets on unseen Tatoeba contexts."""
from pathlib import Path
import re
import runpy
import tempfile
import sys

here = Path(__file__).resolve().parent
suite = runpy.run_path(str(here.parent / "scripts/verify_v3_audit.py"))
run = suite["run"]
with tempfile.TemporaryDirectory() as tmp:
    work = Path(tmp)
    suite["prepare_java"](work)
    cp = "out:"+suite["ANDROID_JAR"]
    run([suite["JAVAC"],"--release","11","-cp",cp,"-d","out",str(here/"Predictions.java")],work)
    (work/"android").unlink()
    assets = work/"android/assets"
    assets.mkdir(parents=True)
    for f in (here.parent/"android/assets").iterdir():
        if f.suffix==".tsv" or f.name=="ngrams_v36.bin":
            (assets/f.name).symlink_to(f)
    for i,lang in enumerate(("fr","en","tr","de","es","it","zh","ko","ja")):
        cmd = [suite["JAVA"],"-Xmx512m","-Dmask="+str(1<<i),"-cp",cp,
               "com.zinwa.p26touch.Predictions",str(Path(sys.argv[1]).resolve()/f"eval_{lang}.tsv")]
        initial=run(cmd,work)
        name="lm_"+lang+".bin"
        (assets/name).symlink_to(here.parent/"android/assets"/name)
        expanded = run(cmd,work)
        deep = run(cmd+["history"],work) if i<6 else expanded
        print(lang, initial.strip(), "->", expanded.strip(), "->", deep.strip(), flush=True)
        for metric in ("top1", "top3"):
            before, after = [int(re.search(metric+r"=(\d+)", row).group(1))
                             for row in (initial, expanded)]
            if after <= before:
                raise AssertionError(f"{lang} {metric} did not improve: {before} -> {after}")
