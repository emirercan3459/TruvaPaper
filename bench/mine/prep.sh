#!/usr/bin/env bash
# bench.sh PREP=bench/mine/prep.sh ile cagirir: gercek CataMines + FAWE (run/eklenti-box) kurar, MineTest'in madenini CataMines madeni yapar. -Dbench.mine.catamines=true ile kullanilir.
set -e; R=$(cd "$(dirname "$0")/../.." && pwd); D=$1; case $D in "$R"/run/bench-*) ;; *) echo "beklenmeyen klasor: $D"; exit 1;; esac
rm -rf "$D"/plugins/{CataMines,FastAsyncWorldEdit,bStats}; mkdir -p "$D"/plugins/{CataMines/mines,bStats}
printf 'enabled: false\nserverUuid: 00000000-0000-0000-0000-000000000000\nlogFailedRequests: false\n' > "$D/plugins/bStats/config.yml"
cp "$R"/run/eklenti-box/{CataMines,FAWE}.jar "$D/plugins/"
{ cat <<Y
Mine:
  ==: de.c4t4lysm.catamines.utils.mine.mines.CuboidCataMine
  name: testmadeni
  region:
    type: CUBOID
    world: world
    minP: 40,-59,40
    maxP: 61,-48,61
  composition:
Y
for b in "stone 50.0" "coal_ore 17.0" "iron_ore 17.0" "diamond_ore 16.0"; do printf '  - block: minecraft:%s\n    chance: %s\n    addLootTable: false\n    lootTable: []\n' $b; done
cat <<Y
  resetMode: TIME
  resetDelay: 100000
  countdown: 100000
  resetPercentage: 0.0
  replaceMode: false
  teleportPlayers: true
  teleportPlayersToResetLocation: false
  isStopped: false
  warn:
    warnHotbar: true
    warnHotbarMessage: default
    enableWarn: false
    warnGlobal: false
    warnMessage: default
    resetMessage: default
    warnSeconds: []
    warnDistance: 5
  minEfficiencyLvl: 0
  teleportLocation: null
  teleportResetLocation: null
Y
} > "$D/plugins/CataMines/mines/testmadeni.yml"
# Box sunucusundaki ayarlar (dosyalar ilk kosudan sonra olusur): Paper esya kucultme ve Leaf async tracker acik
python3 -I - "$D" <<'P'
import re, sys, os
def edit(name, *rules):
    p = os.path.join(sys.argv[1], "config", name)
    if not os.path.exists(p): print("ayar dosyasi henuz yok, bir kez daha calistir:", name); return
    s = open(p).read()
    for a, b in rules: s = re.sub(a, b, s)
    open(p, "w").write(s)
edit("paper-global.yml", (r"enable-item-obfuscation: false", "enable-item-obfuscation: true"), (r"sanitize-count: false", "sanitize-count: true"),
     (r"(all-models:\n\s+also-obfuscate:) \[\]", r'\1 ["minecraft:custom_data", "minecraft:lore", "minecraft:attribute_modifiers"]'))
edit("leaf-global.yml", (r"(async-entity-tracker:\n(?:\s+#.*\n)*\s+enabled: )false", r"\1true"))
P
