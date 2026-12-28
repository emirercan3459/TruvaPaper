#!/usr/bin/env bash
# Kullanim: [BOTS=50] bench/heap.sh <etiket> <jar> [JVM ayarlari]: farm.sh gibi, ama canli nesnelerin dokumunu da alir (run/<etiket>.hist)
# Dokum sunucuyu ~0,5 sn durdurur (gc.log: Heap Inspection), bu yuzden GC sureleri buradan okunmaz
cd "$(dirname "$0")/.."; T=$1; rm -f run/bench-$T/out.log run/$T.hist
WARM=${WARM:-600} TICKS=${TICKS:-1500} BOTS=${BOTS:-50} HEAP=${HEAP:-4G} bench/farm.sh "$@" > run/$T.txt 2>&1 & B=$!
while kill -0 $B 2>/dev/null; do [ "$(grep -ac 'Sprint completed' run/bench-$T/out.log 2>/dev/null || true)" -ge 1 ] 2>/dev/null && break; sleep 0.5; done
for P in $(pgrep -f 'server.jar nogui'); do [ "$(readlink /proc/$P/cwd)" = "$PWD/run/bench-$T" ] && /usr/lib/jvm/java-25-openjdk/bin/jcmd $P GC.class_histogram > run/$T.hist; done; wait $B
echo "== $T: canli $(tail -1 run/$T.hist | awk '{printf "%d MB, %.1f milyon nesne", $3/1048576, $2/1e6}'), bolum $(awk '/ net.minecraft.world.level.chunk.LevelChunkSection$|LevelChunkSection$/{print $2; exit}' run/$T.hist) $(grep -hoE '[0-9.]+ ms per tick|CPU: .*|hazir olmadi.*' run/$T.txt | tr '\n' ' ')"
