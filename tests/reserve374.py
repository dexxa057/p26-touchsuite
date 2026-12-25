"""After freezing the APK, sample another position from reserved Tatoeba
sentences. Eliminate all prefix/answer pairs in earlier public trials. The
sentences themselves are not necessarily new. No training assets are written.
"""
import bz2
from concurrent.futures import ProcessPoolExecutor
from hashlib import sha256
from pathlib import Path
import sys
import unicodedata

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'scripts'))
from train_lm import LANGS, TOKEN
from pack_context import HAN


def collect(job):
    (lang, code), data, blocks, long_input, output = job
    tokenizer = HAN if lang in ('zh', 'ja') else TOKEN
    known = set()
    prior = [data/f'{p}_{lang}.tsv' for p in
             ('eval','assistant_test','conversation','assistant_dev','chat_test','trees',
              'requests','korean','unseen','calibrate')]
    prior += [block/f'held_{lang}.tsv' for block in blocks]
    prior.append(long_input/f'unseen_{lang}.tsv')
    for path in prior:
        for record in path.read_text().splitlines():
            fields = record.split('\t')
            known.add((' '.join(fields[3].split()[-5:]), fields[2]))
    seen = set()
    samples = []
    with bz2.open(data/f'{code}.tsv.bz2', 'rt') as stream:
        for line in stream:
            fields = line.rstrip('\n').split('\t')
            if len(fields)!=6 or fields[3] in ('',r'\N') or len(fields[2])>180:
                continue
            t = tokenizer.findall(unicodedata.normalize('NFC',fields[2].replace('’',"'")).lower())
            if not 3 <= len(t) <= 22:
                continue
            h = sha256(' '.join(t).encode()).digest()[:12]
            if not 3 <= h[0] < 13 or h in seen:
                continue
            seen.add(h)
            # Original position uses bytes 1..3. Draw once from the remaining
            # positions with another part of the digest, without replacement.
            original = 1 + int.from_bytes(h[1:4], 'big') % (len(t)-1)
            i = 1 + int.from_bytes(h[4:8], 'big') % (len(t)-2)
            i += int(i>=original)
            key = (' '.join(t[max(0,i-5):i]), t[i])
            if key in known:
                continue
            known.add(key)
            samples.append((h, '\t'.join([t[i-2] if i>1 else '', t[i-1], t[i], key[0]])))
    selected = sorted(samples)[:5000]
    (output/f'unseen_{lang}.tsv').write_text(''.join(line+'\n' for _,line in selected))
    print(lang,len(seen),len(samples),len(selected),flush=True)


if __name__ == '__main__':
    data, long_input, output, *blocks = map(Path, sys.argv[1:])
    if len(blocks)!=4:
        raise ValueError('Specify data, long inputs, a new output directory and all four blocks')
    output.mkdir()
    with ProcessPoolExecutor(3) as pool:
        list(pool.map(collect, [(pair,data,blocks,long_input,output) for pair in LANGS]))
