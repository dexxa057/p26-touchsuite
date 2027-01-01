"""Six comparable unigram models for ambiguous cross-language continuations."""
from collections import Counter
from hashlib import sha256
from pathlib import Path
import math,struct,sys,tempfile

def key(word):
    h=14695981039346656037
    for b in word.encode():h=(h^b)*1099511628211 & 0xffffffffffffffff
    return h

def train(src,output):
    models=[]
    vocabulary=set()
    for lang in 'fr en tr de es it'.split():
        counts=Counter()
        with (src/f'text_{lang}.txt').open('rb') as text:
            for line in text:
                h=sha256(line[2:].rstrip(b'\n')).digest()
                if h[0]<13 or line[:2] not in (b'1 ',b'2 ',b'3 '):
                    raise ValueError(f'not a training record: {lang}')
                if h[1]>=26:counts.update(line[2:].decode().split())
        models.append((counts,sum(counts.values())))
        vocabulary.update(w for w,n in counts.most_common(9000) if n>=5)
    keys=sorted((key(w),w) for w in vocabulary)
    assert len({k for k,_ in keys})==len(keys)
    output.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as stage:
        table=Path(stage)/output.name
        with table.open('wb') as f:
            f.write(struct.pack('>4sI',b'LI81',len(keys)))
            for k,w in keys:
                # One-sixth bit per unit. Floor counts to avoid overconfidence.
                f.write(struct.pack('>Q6B',k,*(round(-6*math.log2((c[w]+1)/n)) for c,n in models)))
        table.replace(output)
    print('language rows',len(keys),output.stat().st_size)

if __name__=='__main__':train(*map(Path,sys.argv[1:]))
