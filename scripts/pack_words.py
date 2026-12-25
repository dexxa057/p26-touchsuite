"""Pack rank-ordered dictionary rows and two exact, bucketed tail indexes for mmap."""
from collections import Counter, defaultdict
from itertools import accumulate
from pathlib import Path
import re,struct
from train_lm import ASSETS, LANGS, hash64

# Keep in step with PassportLayout.stripToAsciiLetters.
FOLD = str.maketrans({ch:to for chars,to in [
    ('éèêë','e'),('àáâäãå','a'),('ùúûü','u'),('îïíìı','i'),('ôöóòõø','o'),
    ('çćč','c'),('ñń','n'),('ğ','g'),('şś','s'),('ß','ss'),('œ','oe'),
    ('æ','ae'),('ÿý','y'),('žźż','z')] for ch in chars})
def ascii_key(s):
    return re.sub('[^a-z]','',s.lower().translate(FOLD))

def key(s):
    return hash64(s.replace('’',"'")) & ((1<<64)-1)

def pack():
    source=(ASSETS/'tail.idx').read_bytes()
    magic,n,rich=struct.unpack_from('>4sII',source)
    assert magic==b'TL71'
    masks={k:v for k,v in zip(struct.unpack_from(f'>{n}Q',source,268),
                              struct.unpack_from(f'>{n}H',source,268+8*n))}
    assert len(masks)==n
    counts=[0]*65536
    tail=bytearray()
    for k in sorted(masks):
        counts[k>>48]+=1
        tail+=struct.pack('>Q',((k&((1<<48)-1))<<16)|masks[k])
    pos=268+10*n
    records=defaultdict(bytearray)
    for i in range(rich):
        length=source[pos+2]
        raw=source[pos:pos+length+3]
        pos+=len(raw)
        records[key(ascii_key(raw[3:].decode()))>>16 & 65535]+=raw
    assert pos==len(source)
    offsets=[0]
    with (ASSETS/'lexicon.idx').open('wb') as out:
        out.write(b'TL72'+source[4:268])
        out.write(struct.pack('>65537I',0,*accumulate(counts)))
        out.write(tail)
        for k in range(65536):
            offsets.append(offsets[-1]+len(records[k]))
        out.write(struct.pack('>65537I',*offsets))
        for k in range(65536):out.write(records[k])
    for i,(l,c) in enumerate(LANGS):
        lines=(ASSETS/f'dict_{l}.tsv').read_text().splitlines()
        if i<6:lines=lines[:36000]
        buf=bytearray()
        count=0
        for rank,line in enumerate(lines):
            w,f,*reading=line.split('\t')
            lower=w.strip().lower()
            a=ascii_key(reading[0] if reading else lower)
            if not 0<len(a)<=24:continue
            encoded=w.strip().encode()
            assert 0<len(encoded)<128 and int(f)<=255
            flags=(masks.get(key(lower),0)&63) | (64 if i>=6 or rank<25000 else 0) | (128 if w!=lower else 0)
            buf+=bytes([int(f),flags,len(encoded)|(128 if a!=lower else 0)])+encoded
            if flags&128:
                folded=lower.encode()
                assert len(folded)<128
                buf+=bytes([len(folded)])+folded
            if a!=lower:buf+=bytes([len(a)])+a.encode()
            count+=1
        print(l,count,len(buf))
        (ASSETS/f'words_{l}.idx').write_bytes(struct.pack('>4sI',b'WD73',count)+buf)
if __name__=='__main__':pack()
