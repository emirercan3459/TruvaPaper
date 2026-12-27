#!/usr/bin/env bash
# Kullanim: bench/worlds.sh <jar>  Bagimsiz dunya testi (~1,5 dk). Iki sunucu ayri portlarda ayni anda calisir:
#   ayri: ana thread yavas dunyayi beklemez.  bekle: kontrol, Leaf'teki gibi hepsi beklenir.
cd "$(dirname "$0")/.."; W=bench:w0
one() { mkdir -p run/bench-wt-$1/config; cp run/bench-A-box/config/leaf-global.yml run/bench-wt-$1/config/
  S=worlds BOTS=10 PLUGIN=1 WTEST=1 SLOWWORLD=$W PORT=$2 LEAFCFG='/^  parallel-world-ticking:/,/threads:/{s/enabled: .*/enabled: true/;s/threads: .*/threads: 16/}' \
  bench/bench.sh wt-$1 "$J" -Dbench.worlds=true -Dtruvapaper.worldThreads=true -Dtruvapaper.worldThreads.slow=$W:150 -Dtruvapaper.worldThreads.patience=$3 ${EXTRA:-}; }
J=$1; one ayri 25611 40 > run/wt-ayri.txt 2>&1 & one bekle 25612 100000 > run/wt-bekle.txt 2>&1 & wait; cat run/wt-ayri.txt run/wt-bekle.txt
