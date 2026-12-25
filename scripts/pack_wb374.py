"""Distil Witten-Bell posteriors into additional votes over LM74 + PC74.

Input is the training-only output of wittenbell374.cpp. The compiler shares
the two existing vocabularies and never enumerates evaluation contexts.
"""
from pathlib import Path
from concurrent.futures import ProcessPoolExecutor
from collections import Counter
import math, struct, sys
from pack_continuations374 import read_base, ASSETS

LIMITS = dict(fr=495,en=920,tr=449,de=942,es=403,it=445,zh=265,ko=146,ja=330)
MASK = (1<<36)-1
HEADER = 16+4097*4


def eligible(lang, depth, score, support):
    """Drop unavailable evidence at build time. Keep runtime lookup bounded."""
    level, log_p = divmod(score,32)
    if lang=='it':
        return level>=1
    if lang=='ko':
        return support<6 and level>=1
    if lang=='tr':
        return support<6 and depth>=2 and level>=2
    if support>=3 or level==0:
        return False
    if lang=='fr' and level==1 and depth<3:
        return False
    # A two- or three-hit character continuation needs more confidence
    # than a word continuation, especially for short Chinese histories.
    if level==1 and lang in ('zh','ja'):
        return log_p>=(30 if lang=='zh' else 20)
    return True


def previous(lang, support):
    ids, known = read_base(lang, support)
    b = (ASSETS/f'phrases_{lang}.idx').read_bytes()
    magic,base,rows,size = struct.unpack_from('<4s3I',b)
    assert magic==b'PC74' and base==len(ids)
    d = struct.unpack_from('<4097I',b,16)
    start = HEADER+6*rows
    pool = start+3*(size-base+1)
    offsets = [int.from_bytes(b[i:i+3],'little') for i in range(start,pool,3)]
    for i,(l,r) in enumerate(zip(offsets,offsets[1:])):
        ids[b[pool+l:pool+r].decode()]=base+i
    pc=set()
    for page in range(4096):
        for i in range(d[page],d[page+1]):
            p=HEADER+6*i
            h=(page<<24)|int.from_bytes(b[p:p+3],'little')
            pc.add((h<<16)|struct.unpack_from('<H',b,p+3)[0])
    assert len(ids)==size
    return ids,known,pc


def build(job):
    language,src,dest=job
    limit=LIMITS[language]*1000
    support={}
    ids,known,pc=previous(language,support)
    base=len(ids)
    vocab=['']+[s.split()[0] for s in (src/(language+'.vocab')).read_text().splitlines()]
    tokens=[ids.get(w,0) for w in vocab]
    options=[]
    for h,v,n,hits,p,prior,escape,depth,utility in struct.iter_unpack(
            '<QIIIfffIf',(src/language).read_bytes()):
        token=tokens[v]
        short=h&MASK
        if token:
            if token in known.get(h&((1<<44)-1),()) or ((short<<16)|token) in pc:
                continue
        else:
            if len(vocab[v])>24:
                continue
            utility*=.72
        if hits==1 and p<.105:
            continue
        if depth==1:
            utility*=.32
        if depth>1 and prior>.45:
            utility*=.58
        level=min(7,hits.bit_length()-1)
        probability=max(0,min(31,round(31+math.log2(p)*4)))
        options.append((utility,h,v,(level<<5)|probability,depth))
    options.sort(reverse=True)
    records,raw,offsets=[],bytearray(),bytearray()
    # Keep the calibrated utility cut independent of the runtime guards.
    # Do not backfill a discarded vote with a lower-quality candidate.
    reserved=HEADER+3
    available=set(ids)
    keys={}
    for _,h,v,score,depth in options:
        key=h&MASK
        prev,count=keys.get(key,(h,0))
        if prev!=h or count>=3:
            continue
        word=vocab[v]
        if word not in available:
            if len(available)>=65535:
                continue
            available.add(word)
            reserved+=3+len(word.encode())
        reserved+=6
        if reserved>limit:break
        keys[key]=(h,count+1)
        if not eligible(language,depth,score,support.get(h&((1<<44)-1),0)):
            continue
        if word not in ids:
            ids[word]=len(ids)
            offsets+=len(raw).to_bytes(3,'little')
            raw+=word.encode()
        records.append((key,ids[word],score))
    offsets+=len(raw).to_bytes(3,'little')
    directory=[0]*4097
    payload=bytearray()
    for key,ident,score in sorted(records):
        directory[1+(key>>24)]+=1
        payload+=(key&0xffffff).to_bytes(3,'little')+struct.pack('<HB',ident,score)
    for i in range(4096):directory[i+1]+=directory[i]
    header=struct.pack('<4s3I4097I',b'WB74',base,len(records),len(ids),*directory)
    result=header+payload+offsets+raw
    assert len(result)<=limit and 0<len(records)<=500000
    (dest/f'wb_{language}.idx').write_bytes(result)
    print(language,len(result),len({x[0] for x in records}),len(records),len(ids)-base,
          sorted(Counter(x[2]>>5 for x in records).items()),flush=True)


if __name__=='__main__':
    source=Path(sys.argv[1])
    target=Path(sys.argv[2]) if len(sys.argv)>2 else ASSETS
    target.mkdir(exist_ok=True,parents=True)
    with ProcessPoolExecutor(3) as pool:
        list(pool.map(build,[(lang,source,target) for lang in LIMITS]))
