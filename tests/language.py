"""Reproduce the 80 regression phrases, HUD ablation and a separate synthetic stress set."""
import csv
import runpy
import sys
import unicodedata
import tempfile
from collections import Counter
from pathlib import Path

here = Path(__file__).resolve().parent
suite = runpy.run_path(str(here.parent / "scripts/verify_v3_audit.py"))
run = suite["run"]


def synthetic():
    # 50 distinct endings per stem. These are correlated tests, not independent messages.
    fr = [a + " " + b for a in ("demain matin|demain soir|ce soir|ce matin|cette semaine|"
          "le lundi|le mardi|le mercredi|le jeudi|le vendredi").split("|")
          for b in ("si possible", "en famille", "avec moi", "avec nous", "en ville")]
    en = [a + " " + b for a in ("tomorrow|today|tonight|this week|next week|this morning|"
          "this evening|this afternoon|next month|after work").split("|")
          for b in ("at home", "at work", "in town", "if possible", "after lunch")]
    tr = [a + " " + b for a in "bugün yarın sabah akşam bazen hep yine şimdi sonra burada".split()
          for b in ("evde", "okulda", "burada", "orada", "beraber")]
    def expand(group, stems, endings):
        for stem in stems.split("|"):
            raw, _, fixed = stem.partition(">")
            for tail in endings:
                target = (fixed or raw) + " " + tail
                # Physical key simulation uses only ASCII letters.
                text = (raw + " " + tail).replace("ı", "i")
                text = unicodedata.normalize("NFD", text).encode("ascii","ignore").decode()
                # Turkish dotted i capitalizes to İ. Python str.upper() is locale-independent.
                yield group, "corriger" if text != target else "conserver", text, ('İ' if group=='tr' and target.startswith('i') else target[0].upper())+target[1:]
    yield from expand("fr", "il aurait du pain|on aurait du retard|tu aurais du courage|elle aurait du sucre|"
        "vous auriez du soleil|ils auraient du riz|tout va bien sur la route|on est bien sur la plage|"
        "je suis bien sur mon lit|il est bien sur son cheval|je suis la guide|elle est la meilleure|"
        "il prend le bus|on prend du repos|je reste avec toi|tu as raison|je veux les voir|"
        "nous allons partir|tu veux lire|elle peut venir", fr)
    yield from expand("fr", "il aurait du partir>il aurait dû partir|tu aurais du rester>tu aurais dû rester|"
        "elle aurait du dormir>elle aurait dû dormir|on aurait du le faire>on aurait dû le faire|"
        "il aurait du attendre>il aurait dû attendre|je dois partir tot>je dois partir tôt|"
        "ils ont oublie>ils ont oublié|je vais marche>je vais marcher|elle a mange>elle a mangé|"
        "tu veut partir>tu veux partir|tu doit revenir>tu dois revenir|nous somme ensemble>nous sommes ensemble|"
        "je serai la avec toi>je serai là avec toi|elle est arrive>elle est arrivée|"
        "il faut travaille>il faut travailler|il veux sortir>il veut sortir|"
        "vous jouer>vous jouez|tu est libre>tu es libre|je peux reste>je peux rester|"
        "les chien arrivent>les chiens arrivent", fr)
    yield from expand("en", "move your right foot|use your good sense|read your welcome email|its only option is open|"
        "their working group meets|its working days change|your great team plays|its new owner arrives|"
        "we need your advice|i will call you|please do your best|come with us|they have a meeting|"
        "we have a new client|turn to your right|she dont drive>she doesn't drive|"
        "it dont start>it doesn't start|he have time>he has time|we was busy>we were busy|"
        "they was ready>they were ready|your going home>you're going home|"
        "its working again>it's working again|their doing well>they're doing well|"
        "your right about this>you're right about this|this us important>this is important|"
        "she needs a answer>she needs an answer|we need a expert>we need an expert|"
        "please chekc this>please check this|i will come agian>i will come again|"
        "please call me tomorow>please call me tomorrow", en)
    yield from expand("tr", "merhaba dostum|teşekkür ederim|iyi akşamlar|iyi günler|nasılsın|"
        "bir kahve|her şey güzel|seni seviyorum|görüşürüz|tamam abi", tr)
    yield from expand("mix", "merci abi|salut bro|je teste le build|on lance une update|merci team|"
        "je fais un test|ok merci|je regarde le live|on fait un call|on fait le point", fr)
    yield from expand("tech", "check adb|test apk|hello irfan|thanks alex|try linux|use git|"
        "install android|test wifi|check usb|ok bro", en)


def check(work):
    suite["prepare_java"](work)
    cp = "out:" + suite["ANDROID_JAR"]
    run([suite["JAVAC"], "--release", "11", "-cp", cp, "-d", "out", str(here/"Probe.java")], work)
    (work/"android").unlink()
    assets = work/"android/assets"
    assets.mkdir(parents=True)
    source = here.parent/"android/assets"
    for file in source.glob("*.tsv"):
        (assets/file.name).symlink_to(file)
    generated = list(synthetic())
    assert len(set(generated)) == len(generated) == 5000
    stress = work/"stress.tsv"
    with stress.open("w") as f:
        csv.writer(f, delimiter="\t", lineterminator="\n").writerows(generated)
    failures = 0
    holdout = (here / "holdout.tsv").read_text().splitlines()[1:]
    assert len(holdout) == 40
    if "--holdout-only" in sys.argv:
        stress.write_text("")
    with stress.open("a") as f:
        f.writelines("holdout-" + line + "\n" for line in holdout)
    for size in ([101081] if "--holdout-only" in sys.argv else [0, 101081]):
        if size:
            for model in source.glob("*.bin"):
                (assets/model.name).symlink_to(model)
        for mask, lang in [(1,"fr"), (2,"en"), (3,"fr,en"), (4,"tr"), (7,"mix,tech")]:
            if "--holdout-only" in sys.argv and mask not in (1,2):
                continue
            if mask in (1,2):
                lang += ",holdout-" + lang
            lines = run([suite["JAVA"], "-Xmx512m", "-Dmask="+str(mask), "-cp", cp,
                         "com.zinwa.p26touch.Probe", str(here/"phrases.tsv"), lang, str(size), str(stress)], work)
            stats = Counter()
            for line in lines.splitlines():
                if line.startswith("HUD\t"):
                    stats["predictions"] += 1
                    stats["hits"] += int(line.split("\t")[-1])
                    continue
                group, kind, raw, expected, actual = line.split("\t")
                stats[group+"-"+kind] += 1
                stats[group+"-"+kind+"-ok"] += actual == expected
                if actual != expected:
                    failures += group in ("fr","en") or "holdout" in group
                    if group in ("fr","en") or "holdout" in group or "--verbose" in sys.argv:
                        print(size, mask, group, raw, expected, actual, sep="\t")
            assert stats["predictions"] == {1:123,2:125,3:248}.get(mask,0)
            expected_rows = 60 if "--holdout-only" in sys.argv else {1:2060,2:1560,3:80,4:500,7:1000}[mask]
            assert sum(v for k,v in stats.items() if k.endswith(("-corriger","-conserver"))) == expected_rows
            if "--holdout-only" not in sys.argv and "--report-only" not in sys.argv:
                floor = {1:2000, 2:1500, 3:0, 4:500, 7:1000}[mask]
                exact = sum(v for k,v in stats.items() if k.startswith("stress-")
                            and "holdout" not in k and k.endswith("-ok"))
                if exact < floor:
                    raise SystemExit(f"Stress regression for mask {mask}: {exact} < {floor}")
            print(size, mask, dict(stats), flush=True)
    if failures and "--report-only" not in sys.argv:
        raise SystemExit(f"{failures} regression failures")


if __name__ == "__main__":
    with tempfile.TemporaryDirectory(prefix="p26-language-") as tmp:
        check(Path(tmp))
