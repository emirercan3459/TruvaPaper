#!/usr/bin/env bash
# Kullanim: [PAR=2] bench/verify.sh <jar> [senaryolar]. Butun dogrulama modlarini acar; fark, hata veya hic kontrol yapilmamasi basarisizliktir.
# Dogrulama hiz olcmez, bu yuzden senaryolar ayri portlarda PAR tanesi ayni anda calisir. Hiz olcumuyle ayni anda calistirma.
cd "$(dirname "$0")/.."; 
if [ "$1" != --one ]; then
  export J=$1; shift; i=0; for s in ${*:-terrain box farm worlds skyblock decor}; do i=$((i+1)); echo "$s $((25600+i))"; done | xargs -P "${PAR:-2}" -n 2 bench/verify.sh --one; exit $?
fi
shift; s=$1; V=$(grep -rhoE 'truvapaper\.[A-Za-z]+\.verify' truvapaper-server/src/main/java truvapaper-server/src/minecraft/java/net/minecraft | sort -u | sed 's/^/-D/;s/$/=true/')
o=$(S=$s PORT=$2 WARM=${WARM:-600} TICKS=${TICKS:-600} bench/bench.sh v-$s "$J" $V ${EXTRA:-})
n=$(echo "$o" | grep -c 'verify: checked=[1-9][0-9]* mismatched=0$'); all=$(echo "$o" | grep -c 'verify: checked='); r=0
[ "$n" -ge 1 ] && [ "$(echo "$o" | grep -cE 'mismatched=[1-9]| mismatch: |Exception|bitmedi|acilmadi|dustu')" = 0 ] && [ "$(echo "$o" | grep -c 'Sprint completed')" -ge 1 ] || { o="$o
!! BASARISIZ: $s ($n/$all)"; r=1; }
echo "$o" | grep -vE '^CPU|^GC'; exit $r
