#!/usr/bin/env bash
# Kullanim: [S=senaryo] bench/bench.sh <etiket> <server.jar> [ek JVM ayarlari...]
# Senaryolar (S=):
#   mob      acik duz alanda 2646 mob (varsayilan)
#   terrain  ayni moblar normal arazide: hiz degil, dogruluk testi icin
#   farm     20 dar agilda 100'er mob (box/skyblock mob farmi, kalabalik arena)
#   skyblock 2048 surekli esya tasiyan hopper + 4096 bugday + 300 hayvan
#   box      maden: surekli dolan/bosalan bloklar + surekli dusen esyalar
#   spawn    arazinin ustunde bir ada, dogal mob dogmasi acik: dogan moblari sayar (PLUGIN=1 BOTS=4 ister)
#   worlds   12 ayri dunya, her birinde 150 mob (lobi/minigame)
# BOTS=n: gercek ag baglantisiyla n bot oyuncu girer ve yurur (bench/Bots.java)
# PLUGIN=1 test eklentisini yukler (bench/plugin). LEAFCFG=<sed ifadesi> leaf-global.yml dosyasini degistirir
# ADD="a.jar b.jar": baska eklentileri de yukler. COMPRESS=256: ag sikistirmasi
# READY=metin: isinmadan once gunlukte bu metni bekler
# PREP=betik: eklentilerden sonra test klasorunu hazirlar (bench/farmer/prep.sh)
# RANGES=n: entity uyandirma mesafesi (varsayilan 0 = hep uyanik). PORT: ayni anda birden cok dogrulama icin
# REAL=n: isinmadan sonra sprint yerine n saniye normal hizda (20 TPS) olcer. Botlar gercek zamanda yurudugu icin cok oyunculu olcumde
#   sprint yaniltir: hizli sunucu tick basina daha az hareket isler. n en az 62 olsun, /mspt son 60 saniyeyi verir
# JFR=1 profil alir. WARM/TICKS tick sayisi. Moblar olmez, dogmaz: yuk sabit kalir. Yalnizca 127.0.0.1 dinler.
set -u
export LC_ALL=C
TAG=$1; JAR=$(realpath -- "$2"); [ -f "$JAR" ] || { echo "jar yok: $2"; exit 1; }; shift 2
ROOT=$(cd "$(dirname "$0")/.." && pwd); D=$ROOT/run/bench-$TAG
JAVA=${JAVA:-/usr/lib/jvm/java-25-openjdk/bin/java}
S=${S:-mob}
WARM=${WARM:-2500}; TICKS=${TICKS:-3000}
mkdir -p "$D/config"; cd "$D" || exit 1
rm -rf world in out.log gc.log rec.jfr
# Indirilen kutuphaneleri kosular arasinda paylas
mkdir -p "$ROOT/run/shared/libraries" "$ROOT/run/shared/cache"; ln -sfn ../shared/libraries libraries; ln -sfn ../shared/cache cache
cp "$JAR" server.jar || exit 1
[ -f config/leaf-loader.yml ] || cp "$ROOT/run/smoke/config/leaf-loader.yml" config/
cat > server.properties <<P
server-ip=127.0.0.1
server-port=${PORT:-25599}
online-mode=false
level-seed=12345
level-type=minecraft\:flat
generator-settings={"layers"\:[{"block"\:"minecraft\:bedrock","height"\:1},{"block"\:"minecraft\:dirt","height"\:2},{"block"\:"minecraft\:grass_block","height"\:1}],"biome"\:"minecraft\:plains"}
generate-structures=false
view-distance=6
simulation-distance=6
difficulty=normal
max-players=500
white-list=false
network-compression-threshold=${COMPRESS:--1}
gamemode=creative
P
printf "settings:\n  connection-throttle: -1\n" > bukkit.yml
cp "$ROOT/bench/spigot.yml" spigot.yml
[ -n "${RANGES:-}" ] && sed -i "s/: 0$/: $RANGES/" spigot.yml
[ "$S" = spawn ] && set -- -Dbench.spawn=true "$@"
[ "$S" = terrain -o "$S" = spawn ] && sed -i '/^level-type/d;/^generator-settings/d' server.properties
mkdir -p plugins; rm -f plugins/*.jar; [ -n "${ADD:-}" ] && cp $ADD plugins/; [ -n "${PLUGIN:-}" ] && { "$ROOT/bench/plugin/build.sh" "$D/plugins/TruvaBench.jar" || exit 1; }
[ -n "${PREP:-}" ] && { "$ROOT/$PREP" "$D" || exit 1; }
if [ -n "${LEAFCFG:-}" ]; then [ -f config/leaf-global.yml ] || { echo "leaf-global.yml henuz yok: once bu etiketle LEAFCFG olmadan bir kez calistir"; exit 1; }; sed -i "$LEAFCFG" config/leaf-global.yml; fi
python3 -I "$ROOT/bench/scenario.py" "$S" "$D"
mkfifo in
"$JAVA" -Duser.language=en -Duser.country=US -Xms${HEAP:-3G} -Xmx${HEAP:-3G} -XX:+UseG1GC --add-modules=jdk.incubator.vector -Dcom.mojang.eula.agree=true \
  -Xlog:gc:file=gc.log:uptimemillis "$@" -jar server.jar nogui < in > out.log 2>&1 &
PID=$!; exec 3> in
trap 'kill $PID 2>/dev/null' EXIT
waitfor() { for _ in $(seq "$3"); do [ "$(grep -c "$1" out.log)" -ge "$2" ] && return 0; kill -0 $PID 2>/dev/null || return 1; sleep 0.5; done; return 1; }
waitfor 'Done (' 1 240 || { echo "acilmadi"; tail -20 out.log; exit 1; }
{ cat setup.txt; echo "datapack list"; } >&3
sleep 3
cat load.txt >&3
if [ -n "${BOTS:-}" ]; then
  "$JAVA" -Xmx512M -XX:+UseSerialGC "$ROOT/bench/Bots.java" "$BOTS" "${PORT:-25599}" > bots.log 2>&1 & BP=$!
  waitfor 'joined the game' "$BOTS" 120 || { echo "botlar giremedi"; tail -5 bots.log; kill $BP; exit 1; }
  for b in $(seq 0 $((BOTS-1))); do echo "tp Bot$b $((8+b%10*11)) -60 $((8+b/10*16))"; done >&3; sleep 3
fi
if [ -n "${WTEST:-}" ]; then # Bagimsiz dunya testi: sprint yok, TruvaBench'teki WorldTest gercek zamanda olcer
  [ -z "${STAY:-}" ] && for b in $(seq 0 $((${BOTS:-0}/2-1))); do echo "execute in ${SLOWWORLD} run tp Bot$b 8 -60 8"; done >&3
  waitfor 'DUNYA TPS' 1 ${WAIT:-140} || { echo "DUNYA TESTI BITMEDI"; "$(dirname "$JAVA")/jstack" $PID > stack.txt; }
  echo stop >&3; exec 3>&-; for _ in $(seq 60); do kill -0 $PID 2>/dev/null || break; sleep 0.5; done; kill $PID 2>/dev/null && echo "KAPANMADI"; trap - EXIT
  [ -n "${BOTS:-}" ] && { wait $BP; tail -3 bots.log; }
  echo "== $TAG"; grep -E 'DUNYA|HATA|BEKLEME|verify: checked' out.log | cut -c1-900; grep -E 'ERROR|Exception' out.log | sed 's/^\[[0-9: A-Z]*\]: //' | cut -c1-220 | sort | uniq -c | sort -rn | head -8; exit 0
fi
[ -n "${READY:-}" ] && { waitfor "$READY" 1 400 || { echo "hazir olmadi: $READY"; exit 1; }; }
cpu() { awk '{print $14+$15}' /proc/$PID/stat; }
echo "tick sprint $WARM" >&3; waitfor 'Sprint completed' 1 500 || { echo "isinma bitmedi"; exit 1; }
[ -n "${JFR:-}" ] && "$(dirname "$JAVA")/jcmd" $PID JFR.start name=b settings=profile filename="$D/rec.jfr" >/dev/null
heap() { "$(dirname "$JAVA")/jcmd" $PID GC.heap_info | grep -oE 'used [0-9]+K' | head -1 | tr -dc 0-9; } # MB hesabi icin KB
H0=$(heap); C0=$(cpu); G0=$(wc -l < gc.log)
if [ -n "${REAL:-}" ]; then T0=$(date +%s%N); sleep "$REAL"; C1=$(cpu); T1=$(date +%s%N); echo mspt >&3; sleep 1; echo tps >&3; sleep 1
else echo "tick sprint $TICKS" >&3; waitfor 'Sprint completed' 2 500 || { echo "olcum bitmedi"; exit 1; }; C1=$(cpu); fi
G1=$(wc -l < gc.log); H1=$(heap)
[ -n "${BOTS:-}" ] && { kill -0 $BP 2>/dev/null || echo "botlar olcum bitmeden dustu"; }
cat check.txt >&3; sleep 1; echo stop >&3; exec 3>&-; wait $PID; trap - EXIT
[ -n "${BOTS:-}" ] && { wait $BP; tail -3 bots.log; }
echo "== $TAG ($S)"
sed 's/\x1b\[[0-9;]*m//g' out.log | grep -E 'Sprint completed|Test passed|Test failed|Unknown or|Incorrect|Exception|verify:|mismatch|ERROR|PISTON TESTI|DUNYA PISTON' | sed 's/^\[[0-9: A-Z]*\]: //' | cut -c1-200 | sort | uniq -c | sort -rn | head -60
if [ -n "${REAL:-}" ]; then
  sed 's/\x1b\[[0-9;]*m//g' out.log | grep -A3 -E 'Server tick times|TPS from last' | sed 's/^\[[0-9: A-Z]*\]: //'
  awk -v d=$((C1-C0)) -v t=$((T1-T0)) 'BEGIN{printf "CPU: %.2f cekirdek (20 TPS, gercek zaman)\n", d*1e7/t}'
else awk -v d=$((C1-C0)) -v t=$TICKS 'BEGIN{printf "CPU: %.2f ms/tick\n", d*10/t}'; fi
sed -n "$((G0+1)),${G1}p" gc.log | grep -oE 'Pause.* [0-9]+M->[0-9]+M\([0-9]+M\) [0-9.]+ms' | awk -v h=$(((H1-H0)/1024)) '{split($(NF-1),a,/M->|M\(/); ms=$NF; sub("ms","",ms); al+=a[1]-a[2]; n++; t+=ms; if(ms+0>mx)mx=ms+0} END{printf "GC: %d duraklama, toplam %.1f ms, en uzun %.1f ms, cop ~%d MB\n",n,t,mx,al+h}'
