#!/usr/bin/env bash
# Kullanim: bench/packets.sh <jar>. Ag yamalari paket eklentileriyle uyumlu mu? run/eklenti icindeki jar'lar (PacketEvents, ViaVersion) gerekir.
# sikistirma: eklentisiz, sikistirma acik. pe: PacketEvents + paketleri degistiren test eklentisi. hepsi: + ViaVersion + sikistirma. kapali: ag yamalari kapali kontrol.
cd "$(dirname "$0")/.."; J=$1; R=$PWD; P=/usr/lib/jvm/java-25-openjdk/bin; T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
PE=$(ls $R/run/eklenti/packetevents-*.jar) VIA=$(ls $R/run/eklenti/ViaVersion-*.jar)
$P/javac -nowarn -proc:none -cp "$PE:$(ls truvapaper-api/build/libs/truvapaper-api-*.jar | grep -v sources | head -1):$(find -L run/shared/libraries -name '*.jar' | tr '\n' ':')" -d "$T" bench/packets/PaketTest.java 2>&1 | grep -A3 error && exit 1
$P/jar cf run/eklenti/PaketTest.jar -C "$T" paket -C bench/packets plugin.yml; X=$R/run/eklenti/PaketTest.jar
V="-Dtruvapaper.coalesceFrames.verify=true -Dtruvapaper.trackerBatch.verify=true -Dtruvapaper.encodeOnce.verify=true"; OFF="-Dtruvapaper.coalesceFrames=false -Dtruvapaper.trackerBatch=false -Dtruvapaper.lazyPackets=false -Dtruvapaper.encodeOnce=false -Dtruvapaper.groupPackets=false -Dtruvapaper.sameViewers=false"
one() { HEAP=1536M S=box BOTS=20 RANGES=32 WARM=200 TICKS=300 PORT=$2 bench/bench.sh pk-$1 "$J" ${@:3} 2>&1 | grep -vE '^CPU|^GC' > run/pk-$1.txt; grep -E 'PAKET T|Could not load|Error occurred' run/bench-pk-$1/out.log | cut -c1-300 >> run/pk-$1.txt; }
COMPRESS=256 one sikistirma 25621 $V & ADD="$PE $X" one pe 25622 $V & wait
COMPRESS=256 ADD="$PE $X $VIA" one hepsi 25623 $V & COMPRESS=256 ADD="$PE $X $VIA" one kapali 25624 $OFF & wait
cat run/pk-{sikistirma,pe,hepsi,kapali}.txt
