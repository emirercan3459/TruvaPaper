#!/usr/bin/env bash
# Kullanim: bench/worlds.sh <jar> ["ayri mesaj bekle"]  Bagimsiz dunya testi (~1,5 dk). Uc sunucu ayri portlarda ayni anda calisir:
#   GEZGIN=-Dbench.worlds.seconds=100 ile uzun kosu.
#   tampon: ayri ile ayni ama dunya varlik arasinda kendini odunc vermez (kontrol, varsayilanda yok).
#   ciftci: gercek Farmer + PistonHarvest + BSkyBlock adalari (varsayilanda yok, run/eklenti-ada ve ../truva-farmer gerekir).
#   ada: ciftci ile ayni, ama yavaslatilan dunya ada dunyasinin kendisi.
#   gezgin: olay icinden baska dunyaya isinlama, dogma ve chunk yukleme (ayri calistir, varsayilanda yok).
#   mesaj: eklenti yavas dunyaya dokunmaz, yalnizca oyunculara mesaj yollar.
#   ayri: ana thread yavas dunyayi beklemez.  bekle: kontrol, Leaf'teki gibi hepsi beklenir.
cd "$(dirname "$0")/.."; W=bench:w0
one() { mkdir -p run/bench-wt-$1/config; cp run/bench-A-box/config/leaf-global.yml run/bench-wt-$1/config/
  HEAP=1536M S=worlds BOTS=10 PLUGIN=1 WTEST=1 SLOWWORLD=$W PORT=$2 LEAFCFG='/^  parallel-world-ticking:/,/threads:/{s/enabled: .*/enabled: true/;s/threads: .*/threads: 16/}' \
  bench/bench.sh wt-$1 "$J" -Dbench.worlds=true -Dtruvapaper.worldThreads=true -Dtruvapaper.worldThreads.report=true -Dtruvapaper.worldThreads.slow=$W:150 -Dtruvapaper.worldThreads.patience=$3 ${EXTRA:-}; }
J=$1; ONLY=${2:-ayri mesaj bekle}; has() { [[ " $ONLY " == *" $1 "* ]]; }; rm -f run/wt-{ayri,mesaj,gezgin,ciftci,ada,tampon,bekle}.txt; V=-Dtruvapaper.worldThreads.verify=true
has ayri && EXTRA=$V one ayri 25611 40 > run/wt-ayri.txt 2>&1 &
has mesaj && EXTRA=-Dbench.worlds.moves=0 one mesaj 25613 40 > run/wt-mesaj.txt 2>&1 &
has gezgin && EXTRA="$V -Dbench.worlds.travel=true ${GEZGIN:-}" one gezgin 25614 40 > run/wt-gezgin.txt 2>&1 &
has ciftci && PREP=bench/farmer/prep.sh EXTRA="$V -Dbench.worlds.delay=600 -Dbench.worlds.seconds=40" one ciftci 25616 40 > run/wt-ciftci.txt 2>&1 &
has ada && PREP=bench/farmer/prep.sh EXTRA="$V -Dtruvapaper.worldThreads.slow=minecraft:bskyblock_world:150 -Dbench.worlds.delay=600 -Dbench.worlds.seconds=40" one ada 25617 40 > run/wt-ada.txt 2>&1 &
has tampon && EXTRA="$V -Dtruvapaper.worldThreads.checkpoints=false" one tampon 25615 40 > run/wt-tampon.txt 2>&1 &
has bekle && EXTRA=$V one bekle 25612 100000 > run/wt-bekle.txt 2>&1 &
wait; cat run/wt-{ayri,mesaj,gezgin,ciftci,ada,tampon,bekle}.txt 2>/dev/null
