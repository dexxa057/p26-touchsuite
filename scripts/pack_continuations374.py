"""Pack phrase evidence into a sub-index for each language. Never use evaluation prompts."""
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
import math
import struct
import sys

ASSETS = Path(__file__).resolve().parents[1] / 'android/assets'
LIMITS = dict(fr=462, en=755, tr=479, de=436, es=340, it=459, zh=229, ko=126, ja=272)


def read_base(lang, support=None):
    b = (ASSETS / f'predict_{lang}.idx').read_bytes()
    magic, _, _, rows, edges, words, net, _ = struct.unpack_from('<4s7I', b)
    assert magic in (b'LQ74', b'LM74')
    if net & (1 << 31):
        from compact374 import unpack_prediction
        b = unpack_prediction(b)
        net &= 0x7fffffff
    left = 32 + net
    directory = struct.unpack_from('<4097I', b, left)
    index = left + 4097 * 4
    pos = index + 8 * (rows + 1)
    start = pos + 3 * edges
    pool = start + 3 * (words + 1)
    offsets = [int.from_bytes(b[i:i+3], 'little') for i in range(start, pool, 3)]
    ids = {b[pool+x:pool+y].decode(): i for i,(x,y) in enumerate(zip(offsets, offsets[1:]))}
    known = {}
    for page in range(4096):
        for i in range(directory[page], directory[page+1]):
            h, a, _, z = struct.unpack_from('<IIII', b, index + i * 8)
            if support is not None:
                support[(page << 32) | h]=(a >> 20) & 15
            known[(page << 32) | h] = tuple(struct.unpack_from('<H', b, pos + j * 3)[0]
                                             for j in range(a & 0xfffff, z & 0xfffff))
    return ids, known


def build(job):
    lang, folder, dest = job
    ids, known = read_base(lang)
    limit = LIMITS[lang] * 1000
    base = len(ids)
    options = []
    with (folder / f'counts_{lang}.txt').open() as stream:
        for line in stream:
            key, depth, n, k, _, *tokens = line.split()
            h, length, size, types = int(key), int(depth), int(n), int(k)
            original = known.get(h & ((1 << 44) - 1), ())
            for rank in range(len(tokens)//3):
                word, hits, prior = tokens[3*rank:3*rank+3]
                hits, prior = int(hits), float(prior)
                if ids.get(word) in original:
                    continue
                prob = hits / (size + types)
                # Short character sequences are especially ambiguous. The small
                # Korean corpus needs its singletons. Spanish also backs off to
                # single words, with a neural confidence check at prediction time.
                if lang == 'zh' and (length < 3 or hits < 4):
                    continue
                if lang not in ('ko', 'es') and (length < 2 or hits < 2):
                    continue
                if len(word) > 24 or prob < .022 or rank > 1:
                    continue
                # Favour consistent new evidence beyond the shorter history.
                value = hits ** .58 * (prob / (prob + prior + .01)) * (.19 + prob ** .5)
                value *= (1 + .21 * (length-1)) / (1 + .33 * rank)
                if length == 1:
                    value *= .55
                if size == 1:
                    value *= .44
                if word not in ids:
                    value *= .79
                level = min(7, hits.bit_length()-1)
                quantized = max(0, min(31, round(31 + math.log2(prob)*5)))
                options.append((value, h, word, (level << 5) | quantized))
    options.sort(reverse=True)
    records, offsets, raw = [], bytearray(), bytearray()
    occupied = 16 + 4097 * 4 + 3
    keys = {}
    for _, key, word, score in options:
        short = key & ((1 << 36) - 1)
        if keys.setdefault(short, key) != key:
            continue
        if word not in ids:
            if len(ids) == 65535:
                continue
            encoded = word.encode()
            if occupied + 9 + len(encoded) > limit:
                break
            occupied += len(encoded) + 3
            ids[word] = len(ids)
            offsets += len(raw).to_bytes(3, 'little')
            raw += encoded
        if occupied + 6 > limit:
            break
        records.append((short, ids[word], score))
        occupied += 6
    offsets += len(raw).to_bytes(3, 'little')
    records.sort()
    directory = [0]*4097
    payload = bytearray()
    for key, word, score in records:
        directory[1+(key >> 24)] += 1
        payload += (key & 0xffffff).to_bytes(3, 'little') + struct.pack('<HB', word, score)
    for i in range(4096):
        directory[i+1] += directory[i]
    out = struct.pack('<4s3I4097I', b'PC74', base, len(records), len(ids), *directory)
    out += payload + offsets + raw
    assert len(out) == occupied <= limit and records
    (dest / f'phrases_{lang}.idx').write_bytes(out)
    print(lang, 'bytes', len(out), 'votes', len(records), 'new words', len(ids)-base, flush=True)


if __name__ == '__main__':
    source = Path(sys.argv[1])
    target = Path(sys.argv[2]) if len(sys.argv)>2 else ASSETS
    target.mkdir(exist_ok=True, parents=True)
    with ProcessPoolExecutor(3) as pool:
        list(pool.map(build, [(lang,source,target) for lang in LIMITS]))
