"""Sparse context evidence for GO74. Read only the WB teacher training output,
the original indices and the verified GRU spellings. Class zero is never proposed.
"""
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
import math
import struct
import sys
from pack_skip374 import vocabulary, ASSETS, HEADER, MASK
from train_lm import LANGS

LIMITS = dict(fr=38, en=65, tr=40, de=24, es=20, it=46, zh=23, ko=8, ja=30)
PAGES = 1 << 12


def pack(job):
    language, src, forms = job
    ids, known, seen, _ = vocabulary(language)
    skip = (ASSETS/f'skip_{language}.idx').read_bytes()
    pages = struct.unpack_from('<4097I', skip, 16)
    raw = HEADER+6*pages[-1]
    _, first, _, end = struct.unpack_from('<4I', skip)
    base = raw+3*(end-first+1)
    for i in range(first, end):
        p = raw+3*(i-first)
        a, b = [int.from_bytes(skip[k:k+3], 'little') for k in (p, p+3)]
        ids[skip[base+a:base+b].decode()] = i
    for j in range(PAGES):
        for i in range(pages[j], pages[j+1]):
            p = HEADER+6*i
            h = j << 24 | int.from_bytes(skip[p:p+3], 'little')
            seen.add((h << 16) | struct.unpack_from('<H', skip, p+3)[0])
    words = ['']+[s.split()[0] for s in (src/(language+'.vocab')).read_text().splitlines()]
    index = {word: j for j, word in enumerate(forms) if j}
    options = []
    for h, wid, n, hits, prob, prior, _, depth, utility in struct.iter_unpack(
            '<QIIIfffIf', (src/language).read_bytes()):
        word = words[wid]
        code = index.get(word)
        if not code:
            continue
        token = ids.get(word)
        if token and (token in known.get(h & ((1 << 44)-1), ()) or
                      ((h & MASK) << 16 | token) in seen):
            continue
        # A long context shared by two examples is more informative than
        # an observed pair after just one word. Carry a separate repeat flag.
        if depth < 2 or prob < .07 or (hits == 1 and (depth < 3 or prob < .12)):
            continue
        if hits == 1:
            utility *= 1.15
        utility *= prob**.35
        level = max(0, min(15, round(15+2.5*math.log2(prob))))
        tag = code | level << 11 | (hits >= 2) << 15
        options.append((utility, h, tag, depth))
    used = {}
    counts = Counter()
    pairs = []
    for _, h, tag, depth in sorted(options, reverse=True):
        if len(pairs) == LIMITS[language]*1000:
            break
        # 12 directory bits and a 20-bit key in each record.
        key = h & 0xffffffff
        full, n = used.get(key, (h, 0))
        if h != full or n == 3:
            continue
        used[key] = full, n+1
        counts[depth] += 1
        pairs.append((key, tag))
    directory = [0]*(PAGES+1)
    data = bytearray()
    for key, tag in sorted(pairs):
        directory[1+(key >> 20)] += 1
        data.extend(struct.pack('<IB', (key & 0xfffff) | tag << 20 & 0xffffffff, tag >> 12))
    for p in range(PAGES):
        directory[p+1] += directory[p]
    print(language, len(pairs), 'biases', len(used), 'contexts', sorted(counts.items()), flush=True)
    return struct.pack('<4097I', *directory)+data


if __name__ == '__main__':
    source, outputs, dest = map(Path, sys.argv[1:])
    b = outputs.read_bytes()
    assert struct.unpack_from('<4sII', b) == (b'GO74', len(LANGS), 1536)
    raw = 16+3*(len(LANGS)*1536+1)
    offsets = [raw+int.from_bytes(b[i:i+3], 'little') for i in range(16, raw, 3)]
    words = [b[i:j].decode() for i, j in zip(offsets, offsets[1:])]
    with ProcessPoolExecutor(3) as executor:
        blocks = list(executor.map(pack, [(l, source, words[i*1536:(i+1)*1536])
                                          for i, (l, _) in enumerate(LANGS)]))
    limits = [48]
    for block in blocks:
        limits.append(limits[-1]+len(block))
    dest.write_bytes(struct.pack('<4sI10I', b'OB74', len(LANGS), *limits)+b''.join(blocks))
