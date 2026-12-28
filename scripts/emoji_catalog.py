"""Convert Unicode's emoji-test.txt to the compact, offline P26 palette.

Download https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt and pass
its local path to this script. Keep the Unicode license in android/assets.
Normal APK builds use the checked-in result without a network request.
"""
import hashlib
from pathlib import Path
import re
import sys

SOURCE_SHA256 = "1d8a944f88d7952f7ef7c5167fef3c67995bcae24543949710231b03a201acda"
GROUPS = ("Smileys & Emotion", "People & Body", "Animals & Nature", "Food & Drink",
          "Travel & Places", "Activities", "Objects", "Symbols", "Flags")


def convert(data):
    if hashlib.sha256(data).hexdigest() != SOURCE_SHA256:
        raise ValueError("Expected the Unicode Emoji 17.0 data file")
    groups = {g: {} for g in GROUPS}
    group = None
    count = 0
    for line in data.decode('utf-8').splitlines():
        if line.startswith('# group: '):
            group = line[len('# group: '):]
        if '; fully-qualified' not in line:
            continue
        emoji = ''.join(chr(int(c, 16)) for c in line.split(';')[0].split())
        # Keep the original sequences. Only the grouping key ignores tones and VS16.
        key = re.sub('[\U0001F3FB-\U0001F3FF\ufe0f]', '', emoji)
        groups[group].setdefault(key, []).append(emoji)
        count += 1
    assert count == 3944
    return ''.join(f"{i}\t{' '.join(row)}\n" for i, g in enumerate(GROUPS, 1)
                   for row in groups[g].values())


if __name__ == '__main__':
    dest = Path(__file__).resolve().parents[1] / 'android/assets/emoji.txt'
    dest.write_text(convert(Path(sys.argv[1]).read_bytes()), encoding='utf-8')
