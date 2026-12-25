"""Reconstruct the ranking partition independently of the test partitions."""
from pathlib import Path
from itertools import islice
from concurrent.futures import ProcessPoolExecutor
import sys, unicodedata, bz2
from hashlib import sha256
from train_context import BREAK, HAN, sentences
from train_lm import LANGS, TOKEN

def examples(l,c):
    folder=Path(sys.argv[1])
    seen=set()
    def data():
        with bz2.open(folder/f'{c}.tsv.bz2','rt') as f:
            for line in f:
                fields=line.rstrip('\n').split('\t')
                if len(fields)!=6 or fields[3] in ('',r'\N') or len(fields[2])>180:continue
                yield fields[2]
    tokenizer=HAN if l in ('zh','ja') else TOKEN
    n=0
    for part,source,limit in [('tatoeba',data(),9000),('context',(line for _,doc in sentences(folder,l) for line in BREAK.split(doc)),6500)]:
        k=0
        for line in source:
            if part=='context' and (not 3<=len(line)<=240 or '@' in line or 'http' in line or '`' in line):continue
            t=tokenizer.findall(unicodedata.normalize("NFC",line.replace("’","'")).lower())
            if not 3<=len(t)<=(22 if part=='tatoeba' else (60 if tokenizer==HAN else 36)):continue
            h=sha256(' '.join(t).encode()).digest()[:12]
            if h[0]>=13 or h in seen:continue
            seen.add(h)
            if part=='tatoeba':
                n+=1
                if n<=1000: continue
            if h[0]>=3:continue
            i=1+int.from_bytes(h[1:4],'big')%(len(t)-1)
            yield '\t'.join([t[i-2] if i>1 else '', t[i-1], t[i],' '.join(t[max(i-8,0):i]),part])+'\n'
            k+=1
            if k>=limit:break

def generate(pair):
    out=Path(sys.argv[1])/f'rank_{pair[0]}.tsv'
    n=out.write_text(''.join(examples(*pair)))
    print(pair,n,flush=True)

if __name__=='__main__':
    with ProcessPoolExecutor(2) as pool:list(pool.map(generate,LANGS))
