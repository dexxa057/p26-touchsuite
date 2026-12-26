"""Replay signed release DEXes under the isolated local.p26.benchmark application ID.
Run on the same awake device with the two test APKs built with the same test key.
The output directory belongs to a single experiment. Successful calls are resumable.
"""
import argparse
from hashlib import sha256
from pathlib import Path
import subprocess
import time

MASKS = [1 << n for n in range(9)]
PACKAGE = 'local.p26.benchmark'


def run(args):
    def adb(*command):
        return subprocess.check_output(['adb', '-s', args.serial, *command],
                                       stderr=subprocess.STDOUT, text=True, timeout=160)

    directory = args.results
    directory.mkdir(exist_ok=True, parents=True)
    identity = directory/'apks.txt'
    profile = args.profile
    old = 375 if profile == 'hybrid' else 374
    new = 376 if profile else 375
    apks = {old: args.baseline, new: args.candidate}
    signature = args.serial+'\n'+''.join(f'{v} {sha256(p.read_bytes()).hexdigest()}\n'
                                        for v, p in apks.items())
    if profile:
        signature += profile+'\n'
    if identity.exists() and identity.read_text() != signature:
        raise ValueError('Different device or benchmark binaries, use a new directory')
    identity.write_text(signature)
    current = None

    def measure(version, name, mask, **options):
        nonlocal current
        path = directory/(name+'.txt')
        path.parent.mkdir(parents=True, exist_ok=True)
        if path.exists() and 'INSTRUMENTATION_CODE: -1' in path.read_text():
            return
        if current != version:
            result = adb('install', '-r', '-t', '--no-incremental', str(apks[version]))
            if 'Success' not in result:
                raise RuntimeError(result)
            current = version
        print(time.strftime('%H:%M:%S'), version, name, flush=True)
        if 'mWakefulness=Awake' not in adb('shell', 'dumpsys power | grep mWakefulness='):
            raise RuntimeError('The P26 needs to be awake')
        flags = ['-e', 'mask', str(mask)]
        if profile and version == new:
            flags.extend(('-e', 'ranking', '1' if profile == 'hybrid' else '0'))
        for flag, value in options.items():
            flags.extend(('-e', flag, str(value)))
        result = adb('shell', 'am', 'instrument', '-w', '-r', *flags, PACKAGE+'/.Measure')
        path.write_text(result)
        if 'INSTRUMENTATION_CODE: -1' not in result or 'INSTRUMENTATION_FAILED' in result:
            raise RuntimeError(result)

    for phase, v in enumerate([old, new, new, old], 1):
        for trial in range(1, 4):
            for mask in [1, 3, 63, 511]:
                measure(v, f'repeat/{v}-{phase}-{trial}-{mask}', mask, fixed=1)
            measure(v, f'french/{v}-{phase}-predict-{trial}', 1, predictions=1)
            measure(v, f'french/{v}-{phase}-sample-{trial}', 1)
    for v in apks:
        for mask in MASKS:
            pair = mask | (1 if mask == 2 else 2)
            for mode, active in [('solo', mask), ('pair', pair), ('all', 511)]:
                for group in ('new', 'eval'):
                    measure(v, f'targets/{v}-{mode}-{group}-{mask}', active,
                            predictions=1, target=mask, novel=int(group == 'new'))
            measure(v, f'targets/{v}-swipe-{mask}', mask)
        for mask in [1, 128, 256]:
            measure(v, f'paired/draw-{v}-{mask}', mask, paths=1)
    measure(new, 'sections', 511, sections=1)
    for mask in [*MASKS, 3, 63, 511]:
        measure(new, f'{new}-{mask}', mask)
        if mask in MASKS:
            measure(new, f'replay-{mask}', mask, replay=1)
    for layout in range(3):
        measure(new, f'dict-{layout}', 511, audit=1, layout=layout)
    for n in range(1, 31):
        for fresh in (1, 0):
            measure(new, f'load-{fresh}-{n}', 511, quick=1, fresh=fresh)
    for n in range(1, 6):
        for fresh in (1, 0):
            measure(new, f'hud-{n}-{fresh}', 511, quick=1, fresh=fresh, draw=1)
    measure(new, 'damage', 511, quick=1, damage=1)
    for layout in range(3):
        measure(new, f'change-{layout}', 511, quick=1, layout=layout)
        measure(new, f'stable-{layout}', 511, quick=1, layout=layout)
    measure(new, 'six', 63, quick=1)
    measure(new, 'back-511', 511, quick=1)
    measure(new, 'cached', 511)
    for layout in range(3):
        assert 'cached=true' in (directory/f'stable-{layout}.txt').read_text()
        if layout:
            assert 'cached=false' in (directory/f'change-{layout}.txt').read_text()
    assert 'cached=false' in (directory/'back-511.txt').read_text()
    print(f'DEX_{new}_OK', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('serial')
    for argument in ('baseline', 'candidate', 'results'):
        parser.add_argument(argument, type=Path)
    parser.add_argument('--profile', choices=('stable','hybrid'),
                        help='test v3.7.6 against v3.7.4 (stable) or v3.7.5 (hybrid)')
    run(parser.parse_args())
