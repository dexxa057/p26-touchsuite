"""Combine the six long tails without changing the editable UTF-8 dictionaries."""
from train_lm import ASSETS, hash64, LANGS
import struct
from collections import Counter

masks={}
rich=[]
for i,(lang,_) in enumerate(LANGS[:6]):
    rows=(ASSETS/f'dict_{lang}.tsv').read_text().splitlines()
    for line in rows[36000:]:
        w,f=line.split('\t')
        lower=w.strip().lower()
        freq=int(f)
        key=hash64(lower.replace('’',"'"))
        flags=1<<i
        if w!=lower: flags|=1<<(8+i)
        masks[key]=masks.get(key,0)|flags
        if (w!=lower and freq>=62 or not lower.isascii() and (freq>=70 or i==2 and len(lower)>=7 and freq>=60)):
            rich.append((i,freq,w.encode()))
counts=Counter(v&63 for v in masks.values())
with (ASSETS/'tail.idx').open('wb') as out:
    def put(fmt,*v): out.write(struct.pack('>'+fmt,*v))
    put('4sII',b'TL71',len(masks),len(rich))
    for i in range(64): put('I',counts[i])
    for key in sorted(masks): put('q',key)
    for key in sorted(masks): put('H',masks[key])
    for i,freq,b in rich:
        put('BBB',i,freq,len(b))
        out.write(b)
print(len(masks),len(rich))
