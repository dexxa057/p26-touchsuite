#!/bin/bash
set -euo pipefail
training="$1"
work="$2"
dest="$3"
mkdir -p "$work" "$dest"
c++ -O3 -Wall -Werror -ffp-contract=off -std=c++17 scripts/residual383.cpp -o "$work/residual"
langs=(fr en tr de es it zh ko ja)
budgets=(15500 17500 18000 15500 14000 14000 12000 12000 12000)
for i in {0..8}; do
  lang="${langs[$i]}"
  "$work/residual" "$i" "${budgets[$i]}" "$training/train_$lang" "$training/suffix_$lang" "$work/residual_$lang" "$work/$lang.bin"
  cp "$work/$lang.bin" "$dest/residual_$lang.idx"
done
