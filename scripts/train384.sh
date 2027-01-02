#!/bin/bash
set -euo pipefail
data="$1"
work="$2"
dest="$3"
mkdir -p "$dest" "$work"
c++ -O3 -Wall -Werror -ffp-contract=off -std=c++17 scripts/subword384.cpp -o "$work/subword"
langs=(fr en tr de es it zh ko ja)
for i in 0 2 3 4 5 6 7 8 1; do
  lang="${langs[$i]}"
  "$work/subword" "$i" 128000 "$data/train_$lang" "$data/suffix_$lang" "$work/residual_$lang" "$dest/subword_$lang.idx"
done
