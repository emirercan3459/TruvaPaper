#!/usr/bin/env bash
# Kullanim: bench/verify.sh <jar> [senaryolar]. Butun dogrulama modlarini acar; fark, hata veya hic kontrol yapilmamasi basarisizliktir.
cd "$(dirname "$0")/.."; J=$1; shift; bad=0
V=$(grep -rhoE 'truvapaper\.[A-Za-z]+\.verify' truvapaper-server/src/main/java | sort -u | sed 's/^/-D/;s/$/=true/')
for s in ${*:-terrain box farm worlds skyblock decor}; do
  o=$(S=$s WARM=600 TICKS=600 bench/bench.sh v-$s "$J" $V ${EXTRA:-}); echo "$o" | grep -vE '^CPU|^GC'
  n=$(echo "$o" | grep -c 'verify: checked=[1-9][0-9]* mismatched=0$'); all=$(echo "$o" | grep -c 'verify: checked=')
  [ "$n" -ge 1 ] && [ "$(echo "$o" | grep -cE 'mismatched=[1-9]| mismatch: |Exception|bitmedi|acilmadi')" = 0 ] && [ "$(echo "$o" | grep -c 'Sprint completed')" -ge 1 ] || { echo "!! BASARISIZ: $s ($n/$all)"; bad=1; }
done; exit $bad
