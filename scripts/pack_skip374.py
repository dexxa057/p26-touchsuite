"""Pack gapped and literal continuations into a shared-vocabulary SK74 index."""
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
import math
from pathlib import Path
import struct
import sys
import zlib

from pack_wb374 import ASSETS, HEADER, MASK, previous

# Per-language maximum number of literal and gapped records, in thousands.
LIMITS = dict(fr=(88,22), en=(111,30), tr=(93,25), de=(43,12), es=(34,10),
              it=(72,18), zh=(29,13), ko=(12,3), ja=(58,22))


def vocabulary(lang):
    support = {}
    ids, lm, extras = previous(lang, support)
    b = (ASSETS/f'wb_{lang}.idx').read_bytes()
    magic, base, n, size = struct.unpack_from('<4s3I', b)
    assert magic == b'WB74' and base == len(ids)
    d = struct.unpack_from('<4097I', b, 16)
    start = HEADER + 6*n
    pool = start + 3*(size-base+1)
    offsets = [int.from_bytes(b[i:i+3], 'little') for i in range(start,pool,3)]
    for i, (l,r) in enumerate(zip(offsets, offsets[1:])):
        ids[b[pool+l:pool+r].decode()] = base+i
    for page in range(4096):
        for i in range(d[page], d[page+1]):
            p = HEADER+6*i
            key = page << 24 | int.from_bytes(b[p:p+3], 'little')
            extras.add((key<<16) | struct.unpack_from('<H', b, p+3)[0])
    assert len(ids) == size
    return ids, lm, extras, support


def build(job):
    language, src, dest = job
    ids, known, seen, support = vocabulary(language)
    base = len(ids)
    vocab = [''] + (src/(language+'.vocab')).read_text().splitlines()
    tokens = [ids.get(w, 0) for w in vocab]
    limits = [n*1000 for n in LIMITS[language]]
    options = []
    for h,v,hits,n,layout,p,prior,gain,utility in struct.iter_unpack(
            '<QIIIIffff', (src/language).read_bytes()):
        gap = layout > 5
        word = tokens[v]
        short = h & MASK
        context = h & ((1<<44)-1)
        if word:
            if word in known.get(context, ()) or ((short<<16)|word) in seen:
                continue
        else:
            if len(vocab[v]) > 24 or hits < 2:
                continue
            utility *= .55
        if not gap:
            if support.get(context,0) >= 3:
                utility *= .14
            if layout == 1:
                utility *= .35
            if hits == 1:
                if layout < 2 or p < .055:
                    continue
                utility *= min(1., n**.5/2)
        elif p < .025:
            continue
        level = min(7, hits.bit_length()-1)
        prob = max(0, min(31, round(31+math.log2(p)*4)))
        options.append((utility, h, v, (level<<5)|prob, layout))
    records, raw, offsets = [], bytearray(), bytearray()
    contexts = {}
    counts = Counter()
    options.sort(reverse=True)
    for _,h,v,score,layout in options:
        gap = layout > 5
        if not limits[gap]:
            if not any(limits):
                break
            continue
        key = h & MASK
        prev,count = contexts.get(key, (h,0))
        if prev != h or count >= 2:
            continue
        # Do not backfill discarded rows. The selection boundary must
        # stay fixed when a weak pattern is removed by a runtime guard.
        contexts[key] = (h,count+1)
        limits[gap] -= 1
        if language == 'tr' and layout % 8 < 3:
            continue
        if language == 'zh' and layout % 8 < 3:
            continue
        if language == 'es' and (score >> 5) == 0:
            continue
        if language == 'ko' and not gap and (score >> 5) < 2:
            continue
        word = vocab[v]
        if word not in ids:
            if len(ids) == 65535:
                continue
            ids[word] = len(ids)
            offsets += len(raw).to_bytes(3, 'little')
            raw += word.encode()
        records.append((key, ids[word], score))
        counts[layout] += 1
    offsets += len(raw).to_bytes(3,'little')
    directory = [0]*4097
    payload = bytearray()
    for key,ident,score in sorted(records):
        directory[1+(key>>24)] += 1
        payload += (key&0xffffff).to_bytes(3,'little')+struct.pack('<HB',ident,score)
    for i in range(4096):
        directory[i+1] += directory[i]
    header = struct.pack('<4s3I4097I', b'SK74', base, len(records), len(ids), *directory)
    result = header+payload+offsets+raw
    assert 0 < len(records) <= 500000
    (dest/f'skip_{language}.idx').write_bytes(result)
    print(language, len(result), len(zlib.compress(result,9)), len({key for key,_,_ in records}), len(records),
          len(ids)-base, sorted(counts.items()), flush=True)


if __name__ == '__main__':
    source = Path(sys.argv[1])
    target = Path(sys.argv[2]) if len(sys.argv)>2 else ASSETS
    target.mkdir(exist_ok=True, parents=True)
    with ProcessPoolExecutor(3) as pool:
        list(pool.map(build, [(lang,source,target) for lang in LIMITS]))
