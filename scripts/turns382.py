"""Public training folds only. No evaluation folder or personal data."""
import bz2, unicodedata, sys, re
from hashlib import sha256
from pathlib import Path
from train_lm import LANGS, TOKEN
from pack_context import HAN
from bridge381 import SUFFIXES
from collections import Counter

def build(base,raw,out,assets):
    out.mkdir(parents=True,exist_ok=True)
    assets.mkdir(parents=True,exist_ok=True)
    attribution=['Tatoeba contributors • https://tatoeba.org/en/downloads',
        'CC BY 2.0 FR • https://creativecommons.org/licenses/by/2.0/fr/',
        'Additional short replies. Tokenization, aggregation, distillation.']
    for i,(lang,code) in enumerate(LANGS):
        seen,speakers,counts=set(),set(),Counter()
        tokenizer=HAN if lang in ('zh','ja') else TOKEN
        with (out/('train_'+lang)).open('wb') as dst:
            def add(origin, phrase, author=None, parent=None):
                key=sha256(phrase).digest()
                if key[0]<13 or key[:12] in seen:return
                if parent and (parent[0]<13 or (key[2]<32)!=(parent[2]<32)):return
                seen.add(key[:12])
                if author:speakers.add(author)
                usage='v' if key[2]<32 else origin
                counts[usage]+=1
                dst.write(usage.encode()+b' '+phrase+b'\n')
            for line in (base/f'text_{lang}.txt').open('rb'):
                assert line[:2] in [b'1 ',b'2 ',b'3 ']
                phrase=line[2:].rstrip(b'\n')
                if sha256(phrase).digest()[0]<13:raise ValueError('invalid training fold')
                add(chr(line[0]),phrase)
            src=raw/(code+'.tsv.bz2')
            # Short turns skipped by prepare374. Keep complete exchanges together.
            with bz2.open(src,'rt') as stream:
                for line in stream:
                    f=line.rstrip('\n').split('\t')
                    if len(f)!=6 or f[3] in ('',r'\N') or len(f[2])>240:continue
                    s=unicodedata.normalize('NFC',f[2].lower().replace('’',"'"))
                    if any(c in s for c in ('@','http','www.',chr(96))):continue
                    parts=re.split(r'[?!？！。…]+|[«»“”"\n]',s)
                    tokens=tokenizer.findall(s)
                    if len(tokens)==2:add('4',' '.join(tokens).encode(),f[3])
                    elif len(parts)>1 and 3<=len(tokens)<=36:
                        key=sha256(' '.join(tokens).encode()).digest()
                        for segment in parts:
                            t=tokenizer.findall(segment)
                            if 2<=len(t)<len(tokens) and len(t)<=14:
                                add('4',' '.join(t).encode(),f[3],key)
        attribution.extend([code+' SHA256 '+sha256(src.read_bytes()).hexdigest(),', '.join(sorted(speakers))])
        (out/('suffix_'+lang)).write_text(SUFFIXES[i]+'\n')
        print(lang,dict(counts),flush=True)
    (assets/'TATOEBA-382.txt').write_text('\n'.join(attribution)+'\n')

if __name__=='__main__':build(*map(Path,sys.argv[1:]))
