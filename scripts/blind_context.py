"""Fresh, sentence-disjoint prediction check after model selection. No APK writes."""
import bz2
from concurrent.futures import ProcessPoolExecutor
from hashlib import sha256
from pathlib import Path
import sys
import unicodedata
from train_context import BREAK, HAN, sentences
from train_lm import LANGS, TOKEN


def evaluate(pair):
    lang,code=pair
    src=Path(sys.argv[1])
    out=Path(sys.argv[2])
    tokenizer=HAN if lang in ('zh','ja') else TOKEN
    reserved=set()
    samples=[]
    def split(text):
        tokens=tokenizer.findall(unicodedata.normalize("NFC",text.replace("’","'")).lower())
        return tokens,sha256(' '.join(tokens).encode()).digest()[:12]
    def pick(tokens,h,source):
        i=1+int.from_bytes(h[1:4],'big')%(len(tokens)-1)
        samples.append('\t'.join([tokens[i-2] if i>1 else '',tokens[i-1],tokens[i],
                    ' '.join(tokens[max(i-8,0):i]),source])+'\n')
    # Replay the first test block in exactly the original order. Only
    # fingerprints 3..12 are eligible, as 0..2 are used for fitting.
    block=3 if "--fourth" in sys.argv[3:] else 2 if "--third" in sys.argv[3:] else int("--next" in sys.argv[3:])
    limit=12000*(block+1)
    extra=[]
    skip=set()
    for source,doc in sentences(src,lang):
        for line in BREAK.split(doc):
            if not 3<=len(line)<=240 or '@' in line or 'http' in line or '`' in line: continue
            t,h=split(line)
            if not 3<=len(t)<=(60 if lang in ('zh','ja') else 36): continue
            if not 3<=h[0]<13 or h in skip: continue
            skip.add(h)
            if len(reserved)<10000: reserved.add(h)
            else: extra.append((t,h,source))
            if len(extra)==limit: break
        if len(extra)==limit: break
    assert len(reserved)==10000 and len(extra)==limit
    prior=[{h for _,h,_ in extra[:12000*j]} for j in range(block+1)]
    seen=set()
    with bz2.open(src/f'{code}.tsv.bz2','rt') as f:
        for line in f:
            fields=line.rstrip('\n').split('\t')
            if len(fields)!=6 or fields[3] in ('',r'\N') or len(fields[2])>180: continue
            t,h=split(fields[2])
            if not 3<=len(t)<=22 or h[0]>=13 or h in seen: continue
            seen.add(h)
            if len(seen)<=1000:
                reserved.add(h)
                continue
            if h[0]<3 or h in reserved: continue
            if h in prior[len(samples)//5000]:continue
            pick(t,h,'tatoeba')
            reserved.add(h)
            if len(samples)==5000*(block+1): break
    if block:
        # Exclude every sentence eligible for the earlier supplementary
        # evaluations, including overlaps between Tatoeba and Wikipedia.
        samples=samples[5000*block:]
        extra=extra[12000*block:]
    n=len(samples)
    for t,h,source in extra:
        if h in reserved: continue
        pick(t,h,source)
        if len(samples)==10000: break
    assert len(samples)==10000
    (out/f'held_{lang}.tsv').write_text(''.join(samples))
    print(lang,n,10000-n,flush=True)


if __name__=='__main__':
    dest=Path(sys.argv[2])
    dest.mkdir(exist_ok=True)
    with ProcessPoolExecutor(2) as pool:
        list(pool.map(evaluate,LANGS))
