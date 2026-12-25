"""Reproduce the candidate models and the shipping subset outside the APK tree."""
import argparse
from pathlib import Path
import shutil
import struct
from pack374 import pack

LIMITS = dict(fr=1910, en=2150, tr=2100, de=1810, es=1780, it=1770, zh=1700, ko=1270, ja=1700)
# Original LM74 budgets from pack374.py and extra space for independent evidence.
RESERVES = {"ko": (1200000, 225000), "ja": (1640000, 172000)}
KEY_MASK = (1 << 44) - 1


def variants(data, work):
    for number in (1, 2, 4, 5):
        dest = work / f"opt{number}"
        dest.mkdir(parents=True, exist_ok=True)
        for lang, limit in LIMITS.items():
            pack(data, lang, 1000 * limit, mixed=True, adapted=number in (2, 5),
                 output=dest, counts_folder=data / "conv" if number >= 4 else data)


def extend(data, work, dest, lang, old_budget, extra):
    """Keep the original contexts. Spend extra space on well-supported missing ones."""
    scratch = work / "reserve"
    scratch.mkdir(exist_ok=True)
    pack(data, lang, old_budget, output=scratch)
    raw = (scratch / f"predict_{lang}.idx").read_bytes()
    network_bytes = struct.unpack_from("<I", raw, 24)[0]
    directory = struct.unpack_from("<4097I", raw, 32 + network_bytes)
    index = 32 + network_bytes + 4097 * 4
    known = {(page << 32) | struct.unpack_from("<I", raw, index + 8 * j)[0]
             for page in range(4096) for j in range(directory[page], directory[page + 1])}
    with (scratch / f"residual_{lang}.txt").open("w") as stream:
        with (data / f"residual_{lang}.txt").open() as old:
            for line in old:
                if int(line.split(" ", 1)[0]) & KEY_MASK in known:
                    stream.write(line)
        with (data / f"evidence_{lang}.txt").open() as evidence:
            for line in evidence:
                key, total, types, reference, *words = line.split()
                mass = float(total)
                # The default evidence builder assigns 0.30 to reference prose.
                support = round(mass / .30)
                if int(key) & KEY_MASK in known or support < 6 or float(reference) < .97 * mass:
                    continue
                if float(words[1]) < .10 * mass:
                    continue
                pairs = [(word, max(1, round(float(n) / .30))) for word, n in zip(words[::2], words[1::2])]
                print(key, support, types, *(i for pair in pairs for i in pair), file=stream)
    pack(data, lang, len(raw) + extra, output=dest, counts_folder=scratch)


def assemble(data, work):
    dest = work / "assets"
    dest.mkdir(exist_ok=True)
    for lang in LIMITS:
        if lang in RESERVES:
            extend(data, work, dest, lang, *RESERVES[lang])
        else:
            src = work / ("opt2" if lang == "zh" else "opt4")
            name = f"predict_{lang}.idx"
            shutil.copyfile(src / name, dest / name)
    shutil.copyfile(work / "shortlist.idx", dest / "shortlist.idx")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("step", choices=("variants", "assemble"))
    parser.add_argument("data", type=Path)
    parser.add_argument("work", type=Path)
    args = parser.parse_args()
    (variants if args.step == "variants" else assemble)(args.data, args.work)
