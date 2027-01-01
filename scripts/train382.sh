#!/bin/bash
set -euo pipefail
work="$1"
dest="$2"
mkdir -p "$dest"
c++ -O3 -ffp-contract=off -std=c++17 scripts/turns382.cpp -o "$work/teacher"
langs=(fr en tr de es it zh ko ja)
budgets=(1800 1900 2400 2200 1800 1800 1500 1700 1500)
for i in {0..8}; do
  lang="${langs[$i]}"
  "$work/teacher" "$i" "${budgets[$i]}" "$work/train_$lang" "$work/suffix_$lang" "$dest/turns_$lang.idx.new"
  mv "$dest/turns_$lang.idx.new" "$dest/turns_$lang.idx"
done
