"""Generate 5,000 additional Latin-script cases and a deterministic 1,200-case device subset."""
import csv
from pathlib import Path
import runpy
import sys
import tempfile
import unicodedata
from collections import Counter

HERE = Path(__file__).resolve().parent
SOURCES = {
    'tr': (
        "iyi akşamlar|iyi günler|nasılsınız|ben de geliyorum|bende geliyorum>ben de geliyorum|"
        "bende para var|geliyormusun>geliyor musun|geliyormusunuz>geliyor musunuz|"
        "geliyorum|seni çok seviyorum|günaydın|teşekkürler|teşekkür ederim|merhaba|görüşürüz|"
        "her şey güzel|çok güzel|bir kahve|seni seviyorum|tamam abi|nasılsın|merhaba dostum|"
        "iyi bir gün|ben de istiyorum|bende istiyorum>ben de istiyorum",
        "bugün yarın sabah akşam bazen hep yine şimdi sonra burada",
        "evde okulda burada orada beraber"),
    'de': (
        "ihr seit>ihr seid|ihr seid|seid gestern>seit gestern|seit heute|wir sind|ich bin|"
        "ich hoffe das du>ich hoffe dass du|ich denke das ich>ich denke dass ich|das ist|das Buch|"
        "mein Auto|die Stadt|die Schule|der Mann|die Frau|die Zeit|vielen dank>vielen Dank|"
        "für mich|wir kommen|ich komme|guten morgen>guten Morgen|mein Buch|das Haus|ein Haus|das Auto",
        "heute gleich hier dort jetzt noch bald wieder immer auch",
        "da hier dort zusammen zuhause"),
    'es': (
        "tu eres>tú eres|tu casa|tu amigo|tu tienes>tú tienes|tu puedes>tú puedes|"
        "el tiene>él tiene|el libro|el coche|el perro|el quiere>él quiere|el es>él es|"
        "como estas>cómo estás|donde estas>dónde estás|buenos días|muchas gracias|hasta mañana|"
        "yo quiero|mi casa|tu trabajo|ella esta>ella está|yo también|después de comer|"
        "un café|mi teléfono|hablo español",
        "hoy luego ahora siempre ayer mañana pronto temprano tarde después",
        "aquí juntos contigo bien cerca"),
    'it': (
        "lui a fatto>lui ha fatto|lei a detto>lei ha detto|loro anno fatto>loro hanno fatto|"
        "un anno|a casa|lui e pronto>lui è pronto|lei e pronta>lei è pronta|"
        "e vero>è vero|e possibile>è possibile|un amica>un'amica|un idea>un'idea|"
        "grazie mille|buona sera|come stai|io sono|noi siamo|la città|perché|così|"
        "molto bene|lei ha visto|un libro|la casa|ti amo|a presto",
        "oggi domani sempre ora qui presto dopo ancora subito anche",
        "insieme bene qui fuori vicino"),
}


def rows(lang):
    stems, times, endings = SOURCES[lang]
    for stem in stems.split('|'):
        typed, _, expected = stem.partition('>')
        for time in times.split():
            for last in endings.split():
                suffix = ' '+time+' '+last
                # Deliberately type German nouns in lower case.
                raw = (typed+suffix).lower().replace('ı','i')
                raw = unicodedata.normalize("NFD",raw).encode("ascii","ignore").decode()
                target = (expected or typed)+suffix
                initial = 'İ' if lang=='tr' and target.startswith('i') else target[0].upper()
                yield (lang, 'conserver' if raw==target else 'corriger', raw, initial+target[1:])


def write(path, data):
    with path.open('w') as f:
        writer=csv.writer(f,delimiter='\t',lineterminator='\n')
        writer.writerow(['langue','type','frappe','attendu'])
        writer.writerows(data)


def main():
    data = {lang:list(rows(lang)) for lang in SOURCES}
    assert all(len(set(row[2] for row in items))==len(items)==1250 for items in data.values())
    if '--device' in sys.argv:
        write(Path(sys.argv[-1]),(items[i*13%1250] for items in data.values() for i in range(300)))
        return
    suite=runpy.run_path(str(HERE.parent/'scripts/verify_v3_audit.py'))
    run=suite['run']
    with tempfile.TemporaryDirectory() as tmp:
        work=Path(tmp)
        suite['prepare_java'](work)
        cp="out:"+suite["ANDROID_JAR"]
        run([suite["JAVAC"],"--release","11","-cp",cp,"-d","out",str(HERE/"Probe.java")],work)
        (work/'empty').touch()
        errors=0
        for bit,(lang,items) in enumerate(data.items(),2):
            write(work/'cases.tsv',items)
            result=run([suite["JAVA"],"-Xmx512m","-Dmask="+str(1<<bit),"-cp",cp,
                        "com.zinwa.p26touch.Probe","empty",lang,"101081","cases.tsv"],work)
            diffs=Counter()
            lines=result.splitlines()
            assert len(lines)==1250
            for line in lines:
                group,kind,raw,expected,actual=line.split('\t')
                if expected!=actual:
                    diffs[(' '.join(expected.split()[:-2]),' '.join(actual.split()[:-2]))]+=1
                    if '--verbose' in sys.argv: print(lang,raw,expected,actual,sep='\t')
            count=sum(diffs.values())
            errors+=count
            print(lang,1250-count,'/1250',diffs.most_common(10),flush=True)
        if errors: raise SystemExit(f'{errors} differences')


if __name__=='__main__':
    main()
