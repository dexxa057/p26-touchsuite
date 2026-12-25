"""Training streams for the backoff expert. Use only public training data.
No benchmark inputs, evaluation contexts or user text are read here.
"""
import bz2
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
import csv
from hashlib import sha256
from pathlib import Path
import sys
import unicodedata

from pack_context import HAN
from train_lm import LANGS, TOKEN


def build(job):
    (lang, code), src, out = job
    tokenizer = HAN if lang in ('zh', 'ja') else TOKEN
    seen = set()
    counts = Counter()
    authors = set()
    target = out / f'text_{lang}.txt'
    with target.open('w') as stream:
        def add(kind, text):
            sentence = ' '.join(tokenizer.findall(
                unicodedata.normalize('NFC', text.replace('’', "'")).lower()))
            length = sentence.count(' ') + 1
            if not (23 <= length <= 36 if kind == 5 else 3 <= length <= 30):
                return False
            h = sha256(sentence.encode()).digest()[:12]
            if h[0] < 13 or h in seen:
                return False
            seen.add(h)
            counts[kind] += 1
            print(kind, sentence, file=stream)
            return True

        with (src/f'text_{lang}.txt').open() as base:
            for line in base:
                h = sha256(line[2:].rstrip('\n').encode()).digest()[:12]
                if h[0] < 13 or h in seen or line[0] not in '123':
                    raise ValueError(f'Invalid training row in {lang}')
                seen.add(h)
                stream.write(line)
                counts[int(line[0])] += 1
        with bz2.open(src/f'{code}.tsv.bz2', 'rt') as raw:
            for line in raw:
                fields = line.rstrip('\n').split('\t')
                if len(fields) == 6 and fields[3] not in ('', r'\N') and len(fields[2]) <= 240:
                    if add(5, fields[2]):
                        authors.add(fields[3])
        if lang == 'ko':
            corpus = src/'ko_chat.csv'
            if sha256(corpus.read_bytes()).hexdigest() != '287eb129695b577321c80ad397bb3c2279164d4ca577874d129fd3db5b30afe2':
                raise ValueError('Unexpected Chatbot_data snapshot')
            with corpus.open() as chat:
                for pair in csv.DictReader(chat):
                    for key in ('Q', 'A'):
                        add(4, pair[key])
    print(lang, 'sources', sorted(counts.items()), sha256(target.read_bytes()).hexdigest(), flush=True)
    return authors


if __name__ == '__main__':
    source, dest = map(Path, sys.argv[1:])
    dest.mkdir(exist_ok=True, parents=True)
    if dest.resolve() == source.resolve():
        raise ValueError('Use a separate training directory')
    with ProcessPoolExecutor(4) as executor:
        writers = set().union(*executor.map(build, [(pair, source, dest) for pair in LANGS]))
    (dest/'TATOEBA-LONG.txt').write_text(
        'Tatoeba contributors • https://tatoeba.org/ • https://tatoeba.org/en/downloads\n'
        'CC BY 2.0 FR • https://creativecommons.org/licenses/by/2.0/fr/\n'
        'P26 3.7.4 • long sentences, tokenization and statistical aggregation\n'
        'Source: https://downloads.tatoeba.org/exports/per_language/{code}/{code}_sentences_detailed.tsv.bz2\n'
        + ', '.join(sorted(writers)) + '\n')
