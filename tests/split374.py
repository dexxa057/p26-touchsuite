"""Verify the frozen historical cases and disjointness at sentence level.
Only aggregate counts leave the preparation machine.
"""
import bz2
from hashlib import sha256
from pathlib import Path
import re
import sys
import unicodedata

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'scripts'))
from train_lm import LANGS, TOKEN

HAN = re.compile('[一-鿿ぁ-ヿ]')


def check_language(data, manifest, lang, code, wb=False, enriched=None):
    hashes = [bytes.fromhex(line) for line in (manifest / f'calibrate_{lang}.hashes').read_text().splitlines()]
    calibration = set(hashes)
    assert len(calibration) == len(hashes) == len((data / f'calibrate_{lang}.tsv').read_text().splitlines())
    assert all(len(h) == 12 and h[0] < 3 for h in hashes)
    expected = (data / f'eval_{lang}.tsv').read_text().splitlines()
    assert len(expected) == (664 if lang == 'ko' else 1000)
    tokenizer = HAN if lang in ('zh', 'ja') else TOKEN
    historical = set()
    with bz2.open(data / f'{code}.tsv.bz2', 'rt') as stream:
        for record in stream:
            fields = record.rstrip('\n').split('\t')
            if len(fields) != 6 or fields[3] in ('', r'\N') or len(fields[2]) > 180:
                continue
            t = tokenizer.findall(unicodedata.normalize("NFC", fields[2].replace("’", "'")).lower())
            if not 3 <= len(t) <= 22:
                continue
            h = sha256(' '.join(t).encode()).digest()[:12]
            if h[0] >= 13 or h in historical:
                continue
            i = 1 + int.from_bytes(h[1:4], 'big') % (len(t)-1)
            assert expected[len(historical)] == '\t'.join([
                t[i-2] if i > 1 else '', t[i-1], t[i], ' '.join(t[max(0, i-5):i])])
            historical.add(h)
            if len(historical) == 1000:
                break
    assert len(historical) == len(expected) and not historical.intersection(calibration)
    total = 0
    sources=('text',) if wb else ('text','nonfiction','adapted/text')
    for name in sources:
        with (data / f'{name}_{lang}.txt').open('rb') as stream:
            for record in stream:
                assert sha256(record.rstrip(b'\r\n')[2:]).digest()[0] >= 13
                total += 1
    if enriched is not None:
        added = 0
        # A GR74 stream appends entire dialogue segments after SK74.
        # Check their partition and provenance, not just the sentence hash.
        parts = enriched/f'parts_{lang}.txt'
        seen = set() if parts.is_file() else None
        with (enriched/f'text_{lang}.txt').open('rb') as stream:
            with (data/f'text_{lang}.txt').open('rb') as base:
                for row in base:
                    assert row == next(stream)
                    if seen is not None:
                        seen.add(sha256(row[2:].rstrip(b'\n')).digest()[:12])
            dialogues = False
            extras = []
            for record in stream:
                kind = record[:2]
                sentence = record[2:].rstrip(b'\n')
                length = len(sentence.split())
                digest = sha256(sentence).digest()[:12]
                assert digest[0] >= 13
                if kind in (b'6 ', b'7 ', b'8 '):
                    assert seen is not None and 3 <= length <= 48
                    dialogues = True
                    extras.append((kind[:1], digest))
                    continue
                assert not dialogues
                assert (kind == b'5 ' and 23 <= length <= 36 or
                        kind == b'4 ' and lang == 'ko' and 3 <= length <= 30)
                if seen is not None:
                    seen.add(digest)
                added += 1
        if seen is not None:
            eligible = []
            with parts.open('rb') as source:
                for row in source:
                    kind, block, sentence = row.rstrip(b'\n').split(b' ', 2)
                    assert kind in (b'6', b'7', b'8') and 0 <= int(block) <= 255
                    h = sha256(sentence).digest()[:12]
                    if h in seen:
                        continue
                    seen.add(h)
                    if int(block) >= 32 and h[0] >= 13:
                        eligible.append((kind, h))
            assert extras == eligible and len(extras) > 0
            total += len(extras)
        assert added > 0
        total += added
    print(lang, len(historical), len(calibration), total, flush=True)
    return len(historical), len(calibration)


if __name__ == '__main__':
    data = Path(sys.argv[1])
    wb = '--wb' in sys.argv[2:]
    args = [arg for arg in sys.argv[2:] if arg!='--wb']
    enriched = None
    if '--enriched' in args:
        if not wb:
            raise ValueError('Use --wb for the enriched stream')
        i = args.index('--enriched')
        enriched = Path(args[i+1])
        del args[i:i+2]
    paths = [arg for arg in args]
    manifest = Path(paths[0]) if paths else data
    rows = [check_language(data, manifest, lang, code, wb, enriched) for lang, code in LANGS]
    assert tuple(map(sum, zip(*rows))) == (8664, 30895 if wb else 88397)
    print('Historical cases reproduced, zero sentence overlap with calibration and new training streams.')
