"""Replay v3.7.6 against the matching keyboard for each profile, then check P26 results."""
import argparse
from pathlib import Path
import sys
import gate375 as gate

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'experiments/v375'))
import measure

PROFILES = {'stable': '374', 'hybrid': '375'}
FILES = {'scores': gate.SAMPLES, 'extra': gate.ADDITIONAL, 'messages': ['messages']}


def host(home, profile, source, prior):
    dest = home/profile
    dest.mkdir(exist_ok=True, parents=True)
    groups = [g for subset in FILES.values() for g in subset]
    kwargs = dict(groups=groups, multilingual=['eval', 'new', 'messages'])
    base = measure.collect(source, home, {'ref': []}, **kwargs)
    flags = ['hybrid'] if profile == 'hybrid' else []
    current = measure.collect(ROOT, home, {'candidate': flags}, **kwargs)
    for name, subset in FILES.items():
        measure.summarize({k:v for k,v in {**base, **current}.items() if k[3] in subset},
                          dest/(name+'.txt'))
    panels = gate.read_panels(dest)
    total = sum(v[0] for v in panels.values())
    print(profile, 'nonempty panels', sum(v[0]>0 for v in panels.values()), 'predictions', total)
    for (mode, group, lang), (n, a, b, x, y, _, _) in panels.items():
        if prior:
            ref = prior[mode, group, lang]
            idx = 1 if profile=='stable' else 2
            if (n, a, x) != (ref[0], ref[idx], ref[idx+2]):
                raise ValueError(f'Baseline drift: {profile} {mode} {lang} {group}')
    changes = 0
    for (_, mode, lang, group), scores in current.items():
        before = base['ref',mode,lang,group]
        if before != scores:
            diff = sum(a!=b for a,b in zip(before, scores, strict=True))
            print('DIFFERENT', profile, mode, lang, group, diff)
            changes += diff
    print(profile, 'changed top-1/top-3 outcomes', changes, flush=True)
    return changes != 0


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('stage', choices=['host','device'])
    parser.add_argument('home', type=Path)
    parser.add_argument('--ref374', type=Path)
    parser.add_argument('--ref375', type=Path)
    parser.add_argument('--previous', type=Path, help='optional v3.7.5 historical score directory')
    parser.add_argument('--profile', choices=list(PROFILES))
    args = parser.parse_args()
    prior = gate.read_panels(args.previous) if args.previous else None
    failed = False
    for profile, version in PROFILES.items():
        if args.profile and args.profile!=profile:
            continue
        print(profile, 'reference', version, 'candidate 376', flush=True)
        if args.stage=='host':
            path = getattr(args, 'ref'+version)
            if path is None:
                parser.error('missing --ref'+version)
            failed |= host(args.home.resolve(), profile, path.resolve(), prior)
        else:
            folder = args.home/profile
            failed |= gate.verify(folder, gate.read_panels(folder), int(version), 376)
    sys.exit(int(failed))
