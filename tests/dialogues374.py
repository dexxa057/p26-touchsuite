"""Post-freeze, public Aya holdout. This utility does not write training data."""
from pathlib import Path
from hashlib import sha256
import sys

LANGS = 'fr en tr de es it zh ko ja'.split()


def collect(source, target, lang):
    # Recheck the entire sequence, including identity with another source.
    prior = set()
    with (source/f'text_{lang}.txt').open('rb') as trained:
        for record in trained:
            h = sha256(record[2:].rstrip(b'\n')).digest()[:12]
            if h[0] < 13 or h in prior:
                raise ValueError(f'Bad split {lang}')
            prior.add(h)
    seen = set()
    initial, extra = [], []
    with (source/f'parts_{lang}.txt').open() as more:
        for row in more:
            kind, block, text = row.rstrip('\n').split(' ', 2)
            if kind != '8' or int(block) >= 32:
                continue
            h = sha256(text.encode()).digest()[:12]
            if h in prior or h in seen or h[0] < 3:
                continue
            seen.add(h)
            tokens = text.split(' ')
            i = 1 + int.from_bytes(h[1:4], 'big') % (len(tokens)-1)
            case = '\t'.join([tokens[i-2] if i>1 else '', tokens[i-1], tokens[i],
                              ' '.join(tokens[max(0, i-8):i])])
            (initial if h[0] < 13 else extra).append(case)
    # Retain exactly the original narrow slice, alongside the additional
    # pair-held-out positions that also differ from every training sentence.
    narrow = (source/f'dialogue_{lang}.tsv').read_text().splitlines()
    assert set(narrow).issubset(initial) and len(narrow) == len(set(narrow))
    (target/f'dialogue_{lang}.tsv').write_text(''.join(f'{r}\n' for r in narrow))
    (target/f'aya_{lang}.tsv').write_text(''.join(f'{r}\n' for r in extra))
    print(lang, 'training', len(prior), 'narrow', len(narrow), 'additional', len(extra), flush=True)


if __name__ == '__main__':
    source, target = map(Path, sys.argv[1:])
    if source.resolve() == target.resolve():
        raise ValueError('Use a new directory')
    target.mkdir(exist_ok=True, parents=True)
    for code in LANGS:
        collect(source, target, code)
