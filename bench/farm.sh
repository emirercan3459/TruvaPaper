#!/usr/bin/env bash
# Kullanim: [JFR=1] [BOTS=50] [SPEED=3] bench/farm.sh <etiket> <jar> [JVM ayarlari]
# Kullanicinin piston farmi (run/schematic/pistonfarm.bin): her bota bir SuperiorSkyblock2 adasi, 26 bin pistonlu farm, gercek Farmer + PistonHarvest
cd "$(dirname "$0")/.."; T=$1; J=$2; shift 2
ISLANDS=superior S=sfarm BOTS=${BOTS:-50} HEAP=${HEAP:-4G} PREP=bench/farmer/prep.sh READY='DUNYA KURULDU' WARM=${WARM:-1500} TICKS=${TICKS:-3000} \
  bench/bench.sh "$T" "$J" -Dbench.farmer.schem="$PWD/run/schematic/pistonfarm.bin" -Dbench.farmer.speed=${SPEED:-3} "$@"
