#!/usr/bin/env bash
# Kullanim: bench/mob-bench.sh <etiket> <server.jar> [ek JVM ayarlari...]
# TERRAIN=1: duz dunya yerine normal arazi (hiz degil, dogruluk testi icin). JFR=1: profil al.
# Sabit bir duz dunyada 2646 mob (olmez, ureme/dogma yok: yuk sabit kalir) olusturur; MSPT, CPU suresi, GC ve cop uretimini olcer. Yalnizca 127.0.0.1 dinler.
set -u
export LC_ALL=C
TAG=$1; JAR=$(realpath "$2"); shift 2
ROOT=$(cd "$(dirname "$0")/.." && pwd); D=$ROOT/run/bench-$TAG
JAVA=${JAVA:-/usr/lib/jvm/java-25-openjdk/bin/java}
WARM=${WARM:-2500}; TICKS=${TICKS:-3000}
mkdir -p "$D/config"; cd "$D" || exit 1
rm -rf world in out.log gc.log rec.jfr
# Indirilen kutuphaneleri kosular arasinda paylas
mkdir -p "$ROOT/run/shared/libraries" "$ROOT/run/shared/cache"; ln -sfn ../shared/libraries libraries; ln -sfn ../shared/cache cache
cp "$JAR" server.jar
[ -f config/leaf-loader.yml ] || cp "$ROOT/run/smoke/config/leaf-loader.yml" config/
cat > server.properties <<P
server-ip=127.0.0.1
server-port=25599
online-mode=false
level-seed=12345
level-type=minecraft\:flat
generator-settings={"layers"\:[{"block"\:"minecraft\:bedrock","height"\:1},{"block"\:"minecraft\:dirt","height"\:2},{"block"\:"minecraft\:grass_block","height"\:1}],"biome"\:"minecraft\:plains"}
generate-structures=false
view-distance=6
simulation-distance=6
difficulty=normal
P
cp "$ROOT/bench/spigot.yml" spigot.yml
[ -n "${TERRAIN:-}" ] && sed -i '/^level-type/d;/^generator-settings/d' server.properties
mkfifo in
"$JAVA" -Duser.language=en -Duser.country=US -Xms3G -Xmx3G -XX:+UseG1GC --add-modules=jdk.incubator.vector -Dcom.mojang.eula.agree=true \
  -Xlog:gc:file=gc.log:uptimemillis "$@" -jar server.jar nogui < in > out.log 2>&1 &
PID=$!; exec 3> in
trap 'kill $PID 2>/dev/null' EXIT
waitfor() { for _ in $(seq "$3"); do [ "$(grep -c "$1" out.log)" -ge "$2" ] && return 0; kill -0 $PID 2>/dev/null || return 1; sleep 0.5; done; return 1; }
waitfor 'Done (' 1 240 || { echo "acilmadi"; tail -20 out.log; exit 1; }
{
  for r in "spawn_mobs false" "advance_time false" "mob_griefing false" "random_tick_speed 0"; do echo "gamerule $r"; done
  echo "time set midnight"; echo "forceload add 0 0 127 127"
} >&3
sleep 3
i=0
for x in $(seq 2 3 125); do for z in $(seq 2 2 126); do
  case $((i % 6)) in 0|1) m=zombie;; 2) m=cow;; 3) m=sheep;; 4) m=skeleton;; 5) m=pig;; esac
  if [ -n "${TERRAIN:-}" ]; then P="execute positioned $x 0 $z positioned over motion_blocking run summon $m ~ ~ ~"; else P="summon $m $x -60 $z"; fi
  echo "$P {PersistenceRequired:1b,Invulnerable:1b}"; i=$((i+1))
done; done >&3
cpu() { awk '{print $14+$15}' /proc/$PID/stat; }
echo "tick sprint $WARM" >&3; waitfor 'Sprint completed' 1 160 || { echo "isinma bitmedi"; exit 1; }
[ -n "${JFR:-}" ] && "$(dirname "$JAVA")/jcmd" $PID JFR.start name=b settings=profile filename="$D/rec.jfr" >/dev/null
C0=$(cpu); G0=$(wc -l < gc.log)
echo "tick sprint $TICKS" >&3; waitfor 'Sprint completed' 2 160 || { echo "olcum bitmedi"; exit 1; }
C1=$(cpu); G1=$(wc -l < gc.log)
echo 'execute if entity @e[type=!player]' >&3; sleep 1; echo stop >&3; exec 3>&-; wait $PID; trap - EXIT
echo "== $TAG"
sed 's/\x1b\[[0-9;]*m//g' out.log | grep -E 'Sprint completed|Test passed|Unknown|Incorrect|Exception|verify|mismatch' | sort | uniq -c | head -12
awk -v d=$((C1-C0)) -v t=$TICKS 'BEGIN{printf "CPU: %.2f ms/tick\n", d*10/t}'
sed -n "$((G0+1)),${G1}p" gc.log | grep -oE 'Pause.* [0-9]+M->[0-9]+M\([0-9]+M\) [0-9.]+ms' | awk '{split($(NF-1),a,/M->|M\(/); ms=$NF; sub("ms","",ms); if(p!="")al+=a[1]-p; p=a[2]; n++; t+=ms; if(ms+0>mx)mx=ms+0} END{printf "GC: %d duraklama, toplam %.1f ms, en uzun %.1f ms, cop ~%d MB\n",n,t,mx,al}'
