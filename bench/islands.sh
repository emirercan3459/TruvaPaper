#!/usr/bin/env bash
# ISLANDS=superior: farmer ve fkapali testleri SuperiorSkyblock2 adalariyla
# Kullanim: bench/islands.sh <jar> ["adil kapali"]  Ayni dunyada 5 uzak ada, ilki agir (~1 dk). MOBS=2500, EXTRA=ek JVM ayari
cd "$(dirname "$0")/.."; J=$1; ONLY=${2:-adil kapali}
one() { WAIT=300 HEAP=2G S=islands PLUGIN=1 WTEST=1 SLOWWORLD=bench:w0 PORT=$2 bench/bench.sh is-$1 "$J" -Dbench.islands=true -Dbench.islands.mobs=${MOBS:-2500} -Dtruvapaper.fairRegions=$3 ${EXTRA:-} > run/is-$1.txt 2>&1; grep -h 'bolge' run/bench-is-$1/out.log >> run/is-$1.txt; }
# "farmer": gercek BSkyBlock adalari ve gercek Farmer, ilk ada agir (FMOBS). fkapali: ayni, ozellik kapali
farm() { STAY=1 WAIT=300 HEAP=2G BOTS=10 S=worlds PREP=bench/farmer/prep.sh PLUGIN=1 WTEST=1 SLOWWORLD=bench:w0 PORT=$2 bench/bench.sh is-$1 "$J" -Dbench.worlds=true -Dbench.worlds.delay=600 -Dbench.worlds.seconds=40 -Dbench.farmer.mobs=${FMOBS:-2500} -Dtruvapaper.fairRegions=$3 ${EXTRA:-} > run/is-$1.txt 2>&1; grep -h 'bolge' run/bench-is-$1/out.log >> run/is-$1.txt; }
rm -f run/is-{adil,kapali,farmer,fkapali}.txt
[[ " $ONLY " == *" farmer "* ]] && farm farmer 25623 true &
[[ " $ONLY " == *" fkapali "* ]] && farm fkapali 25624 false &
[[ " $ONLY " == *" adil "* ]] && one adil 25621 true &
[[ " $ONLY " == *" kapali "* ]] && one kapali 25622 false &
wait; cat run/is-{adil,kapali,farmer,fkapali}.txt 2>/dev/null
