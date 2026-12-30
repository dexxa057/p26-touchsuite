"""Full, paired replay of the archived v3.7.6 context suites for each ranking profile.

Use an evaluation directory with the original 23 series in its data/ subdirectory.
No APK, phone or network is required. The output contains aggregate counts only.
"""
import argparse
import csv
from pathlib import Path
import sys

import gate375

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root / "experiments/v375"))
import measure


def compare(before, after, profile):
    results = []
    for (_, mode, lang, name), new in sorted(after.items()):
        old = before["ref", mode, lang, name]
        assert len(old) == len(new)
        if not new:
            continue
        won = sum(a == '0' and b != '0' for a, b in zip(old, new))
        lost = sum(a != '0' and b == '0' for a, b in zip(old, new))
        results.append([profile, mode, lang, name, len(old), old.count('1'), new.count('1'),
                        measure.hit(old), measure.hit(new), won, lost])
    assert len(results) == 231 and sum(r[4] for r in results) == 733152
    return results


def report(rows, out):
    with out.open("w", newline="") as stream:
        writer = csv.writer(stream, lineterminator="\n")
        writer.writerow(['profile', 'mode', 'lang', 'series', 'n', 'first_3711', 'first_380',
                         'trio_3711', 'trio_380', 'new_hits', 'lost_hits'])
        writer.writerows(rows)
    failed = [r for r in rows if r[5] > r[6] or r[7] > r[8]]
    print(len(rows), "nonempty comparisons across both profiles,", len(failed), "regressions")
    if failed:
        raise SystemExit(failed[:10])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('reference', type=Path)
    parser.add_argument('evaluation', type=Path)
    parser.add_argument('out', type=Path)
    args = parser.parse_args()
    kwargs = dict(groups=gate375.SAMPLES + gate375.ADDITIONAL + ["messages"],
                  multilingual=["eval", "new", "messages"])
    rows = []
    for profile, flags in [("stable", []), ("hybrid", ["hybrid"])]:
        before = measure.collect(args.reference.resolve(), args.evaluation.resolve(), {"ref": flags}, **kwargs)
        after = measure.collect(root, args.evaluation.resolve(), {"candidate": flags}, **kwargs)
        rows.extend(compare(before, after, profile))
    report(rows, args.out)
