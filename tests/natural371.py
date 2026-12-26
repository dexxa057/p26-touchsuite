"""Diagnostic preservation test on unseen ASCII-only Tatoeba sentences.

Measure changes, not grammatical correctness. Publish counts, never messages.
"""
from pathlib import Path
from hashlib import sha256
import bz2, csv, re, runpy, sys, tempfile

here=Path(__file__).resolve().parent
suite=runpy.run_path(str(here.parent/'scripts/verify_v3_audit.py'))
run=suite['run']

def examples(path,lang):
    seen=set()
    with bz2.open(path,'rt') as f:
        for line in f:
            fields=line.rstrip('\n').split('\t')
            if len(fields)!=6 or fields[3] in ('',r'\N'): continue
            raw=fields[2].strip().rstrip('?!.,')
            if not re.fullmatch('[a-zA-Z]+( [a-zA-Z]+){2,9}',raw): continue
            if len(raw)>75 or any(w.isupper() and len(w)>1 for w in raw.split()): continue
            text=raw.lower()
            key=sha256(text.encode()).digest()[:12]
            if key[0]>=13 or key[0]<3 or key in seen: continue
            seen.add(key)
            yield lang,'conserver',text,text
            if len(seen)==1000: return


def main():
    with tempfile.TemporaryDirectory() as temp:
        work=Path(temp)
        suite['prepare_java'](work)
        cp='out:'+suite['ANDROID_JAR']
        run([suite['JAVAC'],'--release','11','-cp',cp,'-d','out',str(here/'Probe.java')],work)
        (work/'empty').touch()
        for i,code in enumerate(('fra','eng','tur','deu','spa','ita')):
            lang=code[:2]
            data=list(examples(Path(sys.argv[1])/(code+'.tsv.bz2'),lang))
            with (work/'input.tsv').open('w') as f:
                csv.writer(f,delimiter='\t',lineterminator='\n').writerows(data)
            lines=run([suite['JAVA'],'-Xmx512m',f'-Dmask={1<<i}','-cp',cp,
                       'com.zinwa.p26touch.Probe','empty',lang,'101081','input.tsv'],work)
            changed=tokens=aligned_edits=split=0
            assert len(lines.splitlines())==len(data)>0
            for line in lines.splitlines():
                group,kind,raw,expected,actual=line.split('\t')
                actual=actual.lower().replace("i\u0307","i")
                changed+=expected!=actual
                words=expected.split()
                result=actual.split()
                if len(words)==len(result):
                    tokens+=len(words)
                    aligned_edits+=sum(a!=b for a,b in zip(words,result))
                else: split+=1
            print(code,'sentences',len(data),'changed',changed,'length_changed',split,
                  'aligned',tokens,'token_changes',aligned_edits,flush=True)


if __name__ == '__main__':
    main()
