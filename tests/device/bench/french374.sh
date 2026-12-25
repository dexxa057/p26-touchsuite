#!/usr/bin/env bash
# Same-session comparison of two signed 3.7.4 builds via disposable test APKs.
# Never replace the production keyboard or modify its dictionary.
set -euo pipefail
serial=${1:?P26 serial}
initial=${2:?Directory containing the initial benchmark.apk}
current=${3:?Directory containing the new benchmark.apk}
results=${4:?New output directory}
mkdir "$results"
device_adb() { adb -s "$serial" "$@"; }
measure() {
    local target="$results/$1.txt"
    shift
    device_adb shell 'dumpsys power | grep "mWakefulness=Awake"' >"$target"
    device_adb shell am instrument -w -r -e mask 1 "$@" local.p26.benchmark/.Measure >>"$target"
    grep -q '^INSTRUMENTATION_CODE: -1' "$target"
}
for phase in 1 2 3 4
do
    case "$phase" in
        1|4) build=initial; directory=$initial ;;
        2|3) build=current; directory=$current ;;
    esac
    # Keep each block in the same awake state, without changing Android's
    # timeout or sending events to the editor.
    device_adb shell 'dumpsys window | grep mCurrentFocus' | grep com.zinwa.p26touch
    device_adb shell input keyevent KEYCODE_SLEEP
    sleep 1
    device_adb shell 'input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; am start -W -n com.zinwa.p26touch/.MainActivity'
    sleep 1
    device_adb install -r -t --no-incremental "$directory/benchmark.apk"
    for run in 1 2 3
    do
        measure "$build-$phase-fixed-$run" -e fixed 1
        measure "$build-$phase-predict-$run" -e predictions 1
        measure "$build-$phase-sample-$run"
    done
done
python3 - "$results" <<'PY'
from pathlib import Path
import re, statistics, sys
root=Path(sys.argv[1])
def read(trial, metric):
    return float(re.search(r'\b'+metric+r'=([\d.]+)',trial)[1])
for variant in ('initial','current'):
    for series in ('fixed','predict','sample'):
        rows=[f.read_text() for f in sorted(root.glob(variant+'-*-'+series+'-*.txt'))]
        assert len(rows)==6 and all('mWakefulness=Awake' in r and 'INSTRUMENTATION_CODE: -1' in r for r in rows)
        if series=='fixed':
            assert all(read(r,'hits')==600 for r in rows)
            columns=['p50_us','p95_us']
        elif series=='predict':
            assert all(read(r,'n')==1000 for r in rows)
            columns=['top1','top3','p50_ms','p95_ms']
        else:
            assert all(read(r,'exact')==2500 for r in rows)
            rows=[r.split(' SAMPLE ')[1] for r in rows]
            assert all(read(r,'n')==1200 for r in rows)
            columns=['top1','top3','timed1','timed3','path50','path95']
        for k in columns:
            x=[read(r,k) for r in rows]
            print(variant,series,k,statistics.median(x),min(x),max(x))
PY
