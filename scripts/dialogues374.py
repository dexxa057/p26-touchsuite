"""Build the recurrent model's additional public dialogue streams, never from test cases."""
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
from contextlib import ExitStack
from hashlib import sha256
import gzip
import json
from pathlib import Path
import sys
import unicodedata

from pack_context import BREAK, HAN
from train_lm import LANGS, TOKEN

DIGESTS = {
    'oasst.gz': '286a6e9a5a413b3272ae9c0b5a20d327983dea1c24342ae28cb244a6da65185c',
    'oasst2.gz': 'a9f240c4c77aa1378364f70d37e753c07ba284e247b019d700e1947a0e5da751',
    'aya.parquet': '51baa85043b569ba117f41516b32d1b0e4e2647fb203a08933f98a556fb1fb06',
}


def extract(src, out):
    import pyarrow.parquet as pq
    for name, digest in DIGESTS.items():
        if sha256((src/name).read_bytes()).hexdigest() != digest:
            raise ValueError(f'Unexpected snapshot: {name}')
    codes = {code if lang != 'zh' else 'zho': lang for lang, code in LANGS}
    with ExitStack() as stack:
        streams = {l: stack.enter_context((out/f'parts_{l}.txt').open('w')) for l, _ in LANGS}

        def write(lang, block, origin, text):
            if not text or len(text) > 4000:
                return
            tokenizer = HAN if lang in ('zh', 'ja') else TOKEN
            for part in BREAK.split(text):
                if not 3 <= len(part) <= 360 or any(x in part.lower() for x in ('http', '@', '`', '\t', 'www.')):
                    continue
                tokens = tokenizer.findall(unicodedata.normalize("NFC", part.replace("’", "'")).lower())
                if 3 <= len(tokens) <= 48 and max(map(len, tokens)) <= 32:
                    print(origin, block, *tokens, file=streams[lang])

        # Deduplicate the shared messages by id, and partition whole trees before tokenization.
        seen = set()
        for kind, name in [(6, 'oasst.gz'), (7, 'oasst2.gz')]:
            with gzip.open(src/name, 'rt') as f:
                for line in f:
                    r = json.loads(line)
                    if r['message_id'] in seen:
                        continue
                    seen.add(r['message_id'])
                    if (r['lang'] not in streams or r.get('deleted') or r.get('synthetic')
                            or r.get('review_result') is False):
                        continue
                    block = sha256(r['message_tree_id'].encode()).digest()[0]
                    if block >= 32:
                        write(r['lang'], block, kind, r['text'])

        # The input and the reply of each pair must stay on the same side.
        for batch in pq.ParquetFile(src/'aya.parquet').iter_batches(
                batch_size=2048, columns=['language_code', 'inputs', 'targets']):
            for r in batch.to_pylist():
                lang = codes.get(r['language_code'])
                if lang and r['inputs']:
                    block = sha256(r['inputs'].encode()).digest()[0]
                    for field in ('inputs', 'targets'):
                        write(lang, block, 8, r[field])


def merge(job):
    lang, base, out = job
    seen = set()
    counts = Counter()
    dest = out/f'text_{lang}.txt'
    with dest.open('wb') as stream, (out/f'dialogue_{lang}.tsv').open('w') as held:
        with (base/f'text_{lang}.txt').open('rb') as previous:
            for row in previous:
                key = sha256(row[2:].rstrip(b'\n')).digest()[:12]
                if key[0] < 13 or key in seen or row[0] not in b'12345':
                    raise ValueError('Invalid base stream')
                seen.add(key)
                counts['base'] += 1
                stream.write(row)
        with (out/f'parts_{lang}.txt').open() as more:
            for row in more:
                kind, block, sentence = row.rstrip('\n').split(' ', 2)
                key = sha256(sentence.encode()).digest()[:12]
                if key in seen:
                    continue
                seen.add(key)
                if int(block) < 32:
                    if kind == '8' and 3 <= key[0] < 13:
                        t = sentence.split(' ')
                        i = 1 + int.from_bytes(key[1:4], 'big') % (len(t)-1)
                        print(t[i-2] if i > 1 else '', t[i-1], t[i], ' '.join(t[max(0, i-8):i]),
                              file=held, sep='\t')
                        counts['held_aya'] += 1
                    continue
                if key[0] >= 13:
                    stream.write(f'{kind} {sentence}\n'.encode())
                    counts[kind] += 1
    print(lang, dict(counts), sha256(dest.read_bytes()).hexdigest(), flush=True)


if __name__ == '__main__':
    source, base, dest = map(Path, sys.argv[1:])
    if dest.resolve() in (source.resolve(), base.resolve()):
        raise ValueError('Use a new dialogue directory')
    dest.mkdir(exist_ok=True, parents=True)
    extract(source, dest)
    with ProcessPoolExecutor(4) as executor:
        list(executor.map(merge, [(lang, base, dest) for lang, _ in LANGS]))
