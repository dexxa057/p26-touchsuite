"""Estimate net input operations on original, complete messages, without learning."""
import csv
from pathlib import Path
import runpy
import sys
import tempfile

root=Path(__file__).resolve().parents[1]
langs="fr en tr de es it zh ko ja".split()

def replay(src):
    suite=runpy.run_path(str(src/"scripts/verify_v3_audit.py"))
    run=suite["run"]
    with tempfile.TemporaryDirectory() as work:
        w=Path(work)
        suite["prepare_java"](w)
        cp="out:"+suite["ANDROID_JAR"]
        run([suite["JAVAC"],"--release","11","-encoding","UTF-8","-cp",cp,"-d","out",
             str(root/"tests/Messages383.java")],w)
        for profile in ("stable","hybrid"):
            for i,code in enumerate(langs):
                text=run([suite["JAVA"],"-Xmx480m","-Dmask="+str(1<<i),
                        "-Dhybrid="+str(profile=="hybrid").lower(),"-cp",cp,
                        "com.zinwa.p26touch.Messages383",str(root/"tests/messages383.tsv"),
                        str(root/f"android/assets/dict_{code}.tsv")],w)
                raw=next(x for x in text.splitlines() if x.startswith("MESSAGES "))
                yield [profile,code,*map(int,raw[9:].split(","))]

if __name__=="__main__":
    pairs=list(zip(replay(Path(sys.argv[1]).resolve()),replay(root)))
    assert len(pairs)==18
    failures=[]
    with Path(sys.argv[2]).open("w") as file:
        writer=csv.writer(file,lineterminator="\n")
        writer.writerow("profile lang messages units known input hits_382 saved_382 hits_383 saved_383".split())
        for a,b in pairs:
            assert a[:6]==b[:6] and a[2]==8 and 0<a[4]<=a[3] and 0<=b[7]<=b[5]
            writer.writerow(a+b[6:])
            if b[7]<a[7]:failures.append(b[:2])
    if failures:raise SystemExit(f"Saved operations regressed {failures}")
    print("MESSAGES_OK")
