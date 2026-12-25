#!/usr/bin/env bash
# Run only the isolated DEX comparison. The production IME is never replaced.
set -euo pipefail
serial=${1:?P26 serial}
old=${2:?Directory containing the v3.7.3 benchmark.apk}
current=${3:?Directory containing the v3.7.4 benchmark.apk}
results=${4:?Results directory}
mkdir -p "$results/repeat" "$results/targets"

device_adb() {
    adb -s "$serial" "$@"
}
install_benchmark() {
    device_adb install -r -t --no-incremental "$1/benchmark.apk"
}
measure() {
    local target="$results/$1.txt"
    shift
    device_adb shell 'dumpsys power | grep "mWakefulness=Awake"' >"$target"
    device_adb shell am instrument -w -r "$@" local.p26.benchmark/.Measure >>"$target"
    grep -q '^INSTRUMENTATION_CODE: -1' "$target" || { cat "$target" >&2; exit 1; }
}

# When supplied, compare the two builds of 3.7.4 before the timed release test.
# All disposable packages must use the same test key.
if [[ -n "${5:-}" ]]; then
    mkdir -p "$results/initial" "$results/paired"
    for build in finalbench initial
    do
        if [[ "$build" == initial ]]; then install_benchmark "$5"; else install_benchmark "$current"; fi
        for mask in 1 2 4 8 16 32 64 128 256
        do
            measure "initial/$build-solo-$mask" -e predictions 1 -e mask "$mask"
            measure "initial/$build-enabled-$mask" -e predictions 1 -e mask 511 -e target "$mask"
        done
        for mask in 1 128 256
        do
            measure "paired/draw-$build-$mask" -e mask "$mask" -e paths 1
        done
    done
fi

for phase in 1 2 3 4
do
    case "$phase" in
        1|4) build=373; install_benchmark "$old" ;;
        2|3) build=374; install_benchmark "$current" ;;
    esac
    for run in 1 2 3
    do
        for mask in 1 3 63 511
        do
            measure "repeat/$build-$phase-$run-$mask" -e mask "$mask" -e fixed 1
        done
    done
done
for build in 373 374
do
    if [[ "$build" == 373 ]]; then install_benchmark "$old"; else install_benchmark "$current"; fi
    for mask in 1 2 4 8 16 32 64 128 256
    do
        measure "targets/$build-enabled-$mask" -e mask 511 -e predictions 1 -e target "$mask"
        measure "targets/$build-solo-$mask" -e mask "$mask" -e predictions 1
        measure "targets/$build-swipe-$mask" -e mask "$mask"
    done
done
for mask in 1 3 63 511 2 4 8 16 32 64 128 256
do
    measure "374-$mask" -e mask "$mask"
    if (( (mask & (mask - 1)) == 0 )); then
        measure "predict-$mask" -e predictions 1 -e mask "$mask"
        measure "replay-$mask" -e replay 1 -e mask "$mask"
    fi
done
for layout in 0 1 2
do
    measure "dict-$layout" -e audit 1 -e mask 511 -e layout "$layout"
done
for n in $(seq 1 30)
do
    for fresh in 1 0
    do
        measure "load-$fresh-$n" -e mask 511 -e quick 1 -e fresh "$fresh"
    done
done
if [[ -n "${5:-}" ]]; then
    for n in 1 2 3 4 5
    do
        for fresh in 1 0
        do
            measure "hud-$n-$fresh" -e mask 511 -e quick 1 -e draw 1 -e fresh "$fresh"
        done
    done
    measure damage -e mask 511 -e quick 1 -e damage 1
    for layout in 0 1 2
    do
        measure "change-$layout" -e mask 511 -e quick 1 -e layout "$layout"
        measure "stable-$layout" -e mask 511 -e quick 1 -e layout "$layout"
        grep -q 'cached=true' "$results/stable-$layout.txt"
        if ((layout > 0)); then grep -q 'cached=false' "$results/change-$layout.txt"; fi
    done
    measure six -e mask 63 -e quick 1
    measure back-511 -e mask 511 -e quick 1
    grep -q 'cached=false' "$results/back-511.txt"
    measure cached -e mask 511
fi
