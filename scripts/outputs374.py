"""Reproduce the 9 GR74 output vocabularies from training data and bind their
order to the quantized weights. No evaluation inputs or user words are read."""
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
from hashlib import sha256
from pathlib import Path
import struct
import sys
from inputs374 import key, LANGS, V


def recover(path):
    counts = Counter()
    with path.open() as f:
        for line in f:
            if line[0] not in '12345678' or sha256(line[2:].rstrip('\n').encode()).digest()[0] < 13:
                raise ValueError(f'Invalid training partition {path.name}')
            counts.update(line.split()[1:])
    return [''] + [w for w, _ in counts.most_common(V-1)]


def export(corpus, model, dest):
    raw = model.read_bytes()
    if struct.unpack_from('<4sII', raw) != (b'GR74', len(LANGS), V):
        raise ValueError('Incorrect sequence model')
    strings = bytearray()
    offsets = []
    with ProcessPoolExecutor(4) as executor:
        for i, vocab in enumerate(executor.map(recover, [corpus/f'text_{l}.txt' for l, _ in LANGS])):
            expected = b''.join(struct.pack('<IH', h, j)
                                for h, j in sorted((key(w), j) for j, w in enumerate(vocab) if j))
            start = 32+i*6*(V-1)
            if (len(vocab) != V or len({key(w) for w in vocab}) != V or
                    expected != raw[start:start+6*(V-1)]):
                raise ValueError(f'Output directory mismatch {LANGS[i]}')
            for j, w in enumerate(vocab):
                b = w.encode()
                if len(b) > 128 or bool(w) != bool(j) or any(c.isspace() for c in w):
                    raise ValueError('Invalid spelling')
                offsets.append(len(strings))
                strings.extend(b)
            print(LANGS[i][0], 'verified', len(vocab)-1, 'forms')
    offsets.append(len(strings))
    block = struct.pack('<4sIII', b'GO74', len(LANGS), V, len(strings))
    block += b''.join(o.to_bytes(3, 'little') for o in offsets)+strings
    dest.write_bytes(block)
    print('GO74', len(block), sha256(block).hexdigest())


if __name__ == '__main__':
    export(*map(Path, sys.argv[1:]))
