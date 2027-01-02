"""Estimate net input operations on original, complete messages, without learning."""
import csv
from pathlib import Path
import runpy
import sys
import tempfile

root=Path(__file__).resolve().parents[1]
langs="fr en tr de es it zh ko ja".split()

def replay(src,fixture="messages383.tsv"):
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
                        "com.zinwa.p26touch.Messages383",str(root/"tests"/fixture),
                        str(root/f"android/assets/dict_{code}.tsv")],w)
                raw=next(x for x in text.splitlines() if x.startswith("MESSAGES "))
                yield [profile,code,*map(int,raw[9:].split(","))]

if __name__=="__main__":
    fixture=sys.argv[3] if len(sys.argv)>3 else 'messages383.tsv'
    versions=sys.argv[4:6] if len(sys.argv)>=6 else ('382','383')
    count=len((root/'tests'/fixture).read_text().splitlines())-1
    pairs=list(zip(replay(Path(sys.argv[1]).resolve(),fixture),replay(root,fixture)))
    assert len(pairs)==18
    failures=[]
    with Path(sys.argv[2]).open("w") as file:
        writer=csv.writer(file,lineterminator="\n")
        writer.writerow("profile lang messages units known input".split()+[f"{metric}_{version}" for version in versions for metric in ("hits","saved")])
        for a,b in pairs:
            assert a[:6]==b[:6] and a[2]==count and 0<a[4]<=a[3] and 0<=b[7]<=b[5]
            writer.writerow(a+b[6:])
            if b[7]<a[7] or b[6]<a[6]:failures.append(b[:2])
    if failures:raise SystemExit(f"Saved operations regressed {failures}")
    print("MESSAGES_OK")
