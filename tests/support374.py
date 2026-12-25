"""Post-fit coverage diagnostics. No contexts, targets or models are written."""
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path
import struct
import sys

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
from pack_skip374 import HEADER, vocabulary, ASSETS


def measure(job):
    language, data, training = job
    # The output vocabulary is shared across four tables. Inputs such as
    # suffix embeddings do not imply that a spelling can be generated.
    lexicon = set(vocabulary(language)[0])
    blob = (ASSETS/f'skip_{language}.idx').read_bytes()
    magic,base,rows,size = struct.unpack_from('<4s3I',blob)
    assert magic == b'SK74' and base == len(lexicon)
    start = HEADER + 6*rows
    pool = start + 3*(size-base+1)
    offsets = [int.from_bytes(blob[i:i+3],'little') for i in range(start,pool,3)]
    lexicon.update(blob[pool+l:pool+r].decode() for l,r in zip(offsets,offsets[1:]))
    assert len(lexicon) == size
    cases = [line.split('\t') for line in (data/f'eval_{language}.tsv').read_text().splitlines()]
    targets = [(r[1],r[2]) for r in cases]
    wanted = {y for _,y in targets}
    words, adjacent = set(), set()
    with (training/f'text_{language}.txt').open() as stream:
        for record in stream:
            seq = record.split()[1:]
            words.update(seq)
            for i in range(1,len(seq)):
                if seq[i] in wanted:
                    adjacent.add((seq[i-1],seq[i]))
    return (language,len(targets),sum(y not in lexicon for _,y in targets),
            sum(y not in words for _,y in targets),sum(x not in words for x,_ in targets),
            sum(pair not in adjacent for pair in targets))


if __name__ == '__main__':
    data, training = map(Path,sys.argv[1:])
    langs = 'fr en tr de es it zh ko ja'.split()
    print('lang cases outside_output unseen_target unseen_previous unseen_pair')
    with ProcessPoolExecutor(3) as pool:
        for row in pool.map(measure, [(code,data,training) for code in langs]):
            print(*row,flush=True)
