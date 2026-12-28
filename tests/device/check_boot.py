"""Check the unplugged P26 Gestes report separately from automatic startup.

Pass the arm and post-boot instrument reports, followed by the two monotonic
logcat extracts described in README.md. These checks do not operate the phone.
"""
import argparse
from pathlib import Path
import re


def require(condition, message):
    if not condition:
        raise ValueError(message)


def report(text):
    rows = [s for s in text.splitlines() if 'HANDS before=' in s]
    require(len(rows) == 1 and 'INSTRUMENTATION_CODE: -1' in text, 'Missing or ambiguous report')
    return dict(re.findall(r"(\w+)=([^\s]+)", rows[0]))


def check(armed, observed, service, events):
    a, b = report(armed), report(observed)
    require(a['before'] == a['now'] == b['before'] and a['passed'] == '0/127'
            and a['usbNow'] == '1', 'Invalid starting point')
    require(b['testedBoot'] == b['now'] and int(b['now']) > int(a['now']) >= 0,
            'No new test after reboot')
    require(b['usbTest'] == '0' and b['usbNow'] == '1', 'USB state not verified')
    ready, done = int(b['readyAt']), int(b['doneAt'])
    require(0 < ready < done and b['passed'] == '127/127' and b['virtual'] == 'true',
            'Incomplete physical test')
    print('PHYSICAL_OK 7/7 without USB')
    started = re.findall(r'^\s*([\d.]+)\s+(\d+)\s+\d+\s+I P26Shizuku\s*: Touch starter result=0\s*$',
                         service, re.M)
    require(len(started) == 1, 'Expected one successful Shizuku launch')
    when, pid = started[0]
    start = float(when) * 1000
    require(0 < start <= ready, 'Touch service started after test readiness')
    process = re.search(r'^\s*([\d.]+).*?am_proc_start\s*: \[\d+,' + pid +
                        r',\d+,com\.zinwa\.p26touch,', events, re.M)
    require(process and float(process[1]) * 1000 <= start, 'Missing keyboard process start')
    require(re.search(r'wm_(?:create|restart|resume)_activity\s*: .*local\.p26\.validation/\.Hands', events),
            'Missing P26 Gestes launch')
    opened = re.findall(r'^\s*([\d.]+).*?wm_\w+?\s*: .*(?:moe\.shizuku\.(?:privileged\.api/|manager\.)'
                        r'|com\.zinwa\.p26touch/)', events, re.M)
    require(all(float(t) * 1000 > start for t in opened),
            'Shizuku or TouchSuite opened before the service started')
    print(f'AUTOSTART_OK Shizuku at {when}s on boot {b["now"]}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('armed', 'observed', 'service', 'events'):
        parser.add_argument(name, type=Path)
    try:
        check(*(path.read_text(encoding='utf-8') for path in vars(parser.parse_args()).values()))
    except (ValueError, KeyError) as error:
        raise SystemExit(f'Boot check failed: {error}')
