"""Deterministic, language-balanced windows for the shared recurrent model."""
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
from hashlib import sha256
from pathlib import Path
import struct
import sys
import numpy as np
from train_lm import LANGS

V, D, H, STEPS = 1536, 32, 48, 8
WORDS = len(LANGS)*V
BUCKETS = 4096
PAD = WORDS + BUCKETS


def key(word):
    # FNV-1a on Java UTF-16 code units, followed by a high-bit fold.
    h = 2166136261
    for (unit,) in struct.iter_unpack('<H', word.encode('utf-16le')):
        h = ((h ^ unit) * 16777619) & 0xffffffff
    return h ^ (h >> 16)


def pieces(lang, word):
    if lang not in (2, 7):
        return PAD, PAD, PAD
    # Position and language matter: a Turkish suffix should not share its
    # entire namespace with Korean endings or with a word-initial syllable.
    offset = WORDS + (2048 if lang == 7 else 0)
    head = word[:2 if lang == 7 else 3]
    return (offset + (key(head) & 1023), offset + 1024 + (key(word[-1]) & 255),
            offset + 1280 + key(word[-2:]) % 768 if len(word) > 1 else PAD)


def encode(job):
    idx, lang, src, dest = job
    path = src/f'text_{lang}.txt'
    freq = Counter()
    sources = Counter()
    for line in path.open():
        if line[0] not in '12345678' or sha256(line[2:].rstrip('\n').encode()).digest()[0] < 13:
            raise ValueError(f'Invalid training partition {lang}')
        sources[line[0]] += 1
        freq.update(line.split()[1:])
    vocab = [''] + [w for w, _ in freq.most_common(V-1)]
    if len(vocab) != V or len({key(w) for w in vocab}) != V:
        raise ValueError(f'Invalid vocabulary {lang}')
    ids = {w: i for i, w in enumerate(vocab)}
    # Preserve the small dialogue sources. Limit the effect of much larger
    # monolingual streams. Use a digest independent of the test partition.
    thresholds = {k: min(1., (200000 if k == '1' else 24000)/n)*65536 for k, n in sources.items()}
    encoded = {}
    counts = Counter()
    windows = bytearray()
    pack = struct.Struct('<5H').pack
    lengths = Counter()
    for line in path.open():
        text = line[2:].rstrip('\n')
        h = sha256(text.encode()).digest()
        if int.from_bytes(h[4:6], 'big') >= thresholds[line[0]]:
            continue
        counts[line[0]] += 1
        seq = []
        for word in text.split(' '):
            if word not in encoded:
                encoded[word] = (idx*V+ids.get(word, 0), *pieces(idx, word))
            seq.append(encoded[word])
        # Every adjacent training transition is represented once. Overlap
        # input and target windows by one token. Ignore padding in the loss.
        for start in range(0, len(seq)-1, STEPS):
            stop = min(start+STEPS, len(seq)-1)
            for i in range(start, stop):
                windows.extend(pack(*seq[i], seq[i+1][0]-idx*V))
            used = stop-start
            lengths[used] += 1
            windows.extend(pack(PAD, PAD, PAD, PAD, V)*(STEPS-used))
    x = np.frombuffer(windows, '<u2').reshape(-1, STEPS, 5)
    np.save(dest/f'x_{lang}.npy', x)
    np.save(dest/f'words_{lang}.npy', np.array([key(w) for w in vocab], dtype=np.uint32))
    print(lang, 'windows', len(x), 'targets', sum(n*l for l, n in lengths.items()),
          'sources', sorted(counts.items()), sha256(windows).hexdigest(), flush=True)


if __name__ == '__main__':
    source, dest = map(Path, sys.argv[1:])
    dest.mkdir(exist_ok=True, parents=True)
    with ProcessPoolExecutor(4) as executor:
        list(executor.map(encode, [(i, lang, source, dest) for i, (lang, _) in enumerate(LANGS)]))
