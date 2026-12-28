"""bench.sh icin senaryo dosyalarini yazar: setup.txt, load.txt, check.txt ve veri paketi."""
import json, os, sys
S, D = sys.argv[1:3]
pack = os.path.join(D, "world/datapacks/bench")

def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        f.write(text)

def func(name, lines): write(f"{pack}/data/bench/function/{name}.mcfunction", "\n".join(lines) + "\n")
def tick(*names): write(f"{pack}/data/minecraft/tags/function/tick.json", json.dumps({"values": [f"bench:{n}" for n in names]}))

write(f"{pack}/pack.mcmeta", json.dumps({"pack": {"description": "bench", "min_format": 121, "max_format": 121}}))
setup = ["gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false", "gamerule mob_griefing false",
         "gamerule random_tick_speed 0", "time set midnight", "forceload add 0 0 127 127"]
load, check = [], ["execute if entity @e[type=!player]"]
NBT = "{PersistenceRequired:1b,Invulnerable:1b}"
MOBS = ["zombie", "zombie", "cow", "sheep", "skeleton", "pig"]

if S in ("mob", "terrain"):
    i = 0
    for x in range(2, 126, 3):
        for z in range(2, 127, 2):
            m = MOBS[i % 6]; i += 1
            load.append(f"summon {m} {x} -60 {z} {NBT}" if S == "mob" else
                        f"execute positioned {x} 0 {z} positioned over motion_blocking run summon {m} ~ ~ ~ {NBT}")
elif S == "farm":
    for p in range(20):
        x, z = 4 + (p % 5) * 24, 4 + (p // 5) * 24
        load.append(f"fill {x} -60 {z} {x+7} -56 {z+7} glass outline")
        m = ["zombie", "cow", "chicken", "sheep"][p % 4]
        load += [f"summon {m} {x+1.5+(k%10)*0.55:.2f} -59 {z+1.5+(k//10)*0.55:.2f} {NBT}" for k in range(100)]
elif S == "skyblock":
    setup += ["time set noon", "gamerule random_tick_speed 60"]
    # Birbirine bakan hopper ciftleri: esyalar sonsuza kadar gidip gelir
    items = '{Items:[' + ",".join(f'{{Slot:{s}b,id:"minecraft:{i}",count:32}}' for s, i in enumerate(["cobblestone", "wheat", "iron_ingot"])) + ']}'
    for z in range(0, 64, 2):
        for x in range(0, 64, 2):
            load.append(f"setblock {x} -60 {z} hopper[facing=east]{items}")
            load.append(f"setblock {x+1} -60 {z} hopper[facing=west]")
    load += ["fill 64 -61 0 127 -61 63 farmland[moisture=7]", "fill 64 -60 0 127 -60 63 wheat[age=0]"] + [f"fill {x} -61 0 {x} -61 63 water" for x in range(68, 128, 9)] + [f"fill {x} -60 0 {x} -60 63 air" for x in range(68, 128, 9)]
    # Buyuyen ekini geri ekerek yuku sabit tut
    func("t", ["scoreboard players add t bench 1"] + ["execute if score t bench matches 100.. run function bench:replant"])
    func("replant", ["scoreboard players set t bench 0", "fill 64 -60 0 127 -60 63 wheat[age=0] replace wheat"])
    tick("t"); setup.append("scoreboard objectives add bench dummy")
    load += [f"summon {['cow','sheep','chicken'][k%3]} {4+(k%20)*6} -60 {70+(k//20)*3} {NBT}" for k in range(300)]
    check.append("execute if block 0 -60 0 hopper")
elif S == "spawn":
    setup[0] = "gamerule spawn_mobs true"  # bench/plugin/SpawnTest.java
elif S == "mine":
    pass  # her sey eklentide: bench/plugin/MineTest.java
elif S == "box":
    ids = ["cobblestone", "coal", "raw_iron", "raw_gold", "diamond", "redstone", "lapis_lazuli", "emerald"]
    lines = ["scoreboard players add t bench 1"]
    for k in range(24):
        x, z = 34 + (k % 6) * 10, 34 + (k // 6) * 14
        lines.append(f'summon item {x} -58 {z} {{Item:{{id:"minecraft:{ids[k%8]}",count:1}},Age:5900,PickupDelay:32767,Motion:[{(k%5-2)*0.08:.2f},0.3,{(k%7-3)*0.06:.2f}]}}')
    # Kirilan bloklar: her tick bir dilim bosalir, 32 tick sonra maden yeniden dolar
    for k in range(32):
        lines.append(f"execute if score t bench matches {k} run fill {k} -60 0 {k} -50 31 air")
    lines += ["execute if score t bench matches 40 run fill 0 -60 0 31 -50 31 stone",
              "execute if score t bench matches 41 run fill 0 -55 0 31 -55 31 iron_ore",
              "execute if score t bench matches 50.. run scoreboard players set t bench 0"]
    # Yerde duran esyanin cevresi degisir: uyuyan esya ayni tick farkina varmali
    for n, (dy, b) in enumerate([(-1, "air"), (0, "water"), (0, "lava"), (0, "fire"), (0, "stone"), (0, "cobweb"), (-1, "magma_block"), (-1, "oak_fence"),
                                 (-1, "slime_block"), (0, "powder_snow"), (0, "light_weighted_pressure_plate"), (-1, "soul_sand"), (-1, "honey_block"), (0, "boat")]):
        x, y = 92 + (n % 5) * 7, 36 + (n // 5) * 10
        lines.append(f'execute if score t bench matches 1 run summon item {x}.5 -59.9 {y}.5 {{Item:{{id:"minecraft:stick",count:1}},Age:5955,PickupDelay:32767}}')
        if b == "boat":
            lines += [f"execute if score t bench matches 20 run summon oak_boat {x}.5 -60 {y}.5", "execute if score t bench matches 44 run kill @e[type=oak_boat]"]
        else:
            lines += [f"execute if score t bench matches {20+n%4} run setblock {x} {-60+dy} {y} {b}",
                      f"execute if score t bench matches 44 run fill {x-3} -60 {y-4} {x+3} -59 {y+4} air", f"execute if score t bench matches 44 run setblock {x} -61 {y} grass_block"]
    func("t", lines); tick("t"); setup.append("scoreboard objectives add bench dummy")
    load += [f"summon {MOBS[k%6]} {4+(k%20)*6} -60 {100+(k//20)*4} {NBT}" for k in range(100)]
elif S == "decor":
    # Ada susu: donanimli zirh askilari ve duvarda esya cerceveleri
    eq = 'equipment:{head:{id:"minecraft:player_head",count:1},mainhand:{id:"minecraft:diamond_sword",count:1}}'
    load += [f"summon armor_stand {2+(k%40)*3} -60 {2+(k//40)*2} {{{eq}}}" for k in range(1500)]
    for r in range(10):
        z = 90 + r * 3
        load.append(f"fill 2 -60 {z} 101 -60 {z} stone")
        load += [f'summon item_frame {x} -60 {z+1} {{Pos:[{x}.5,-59.5,{z+1}.03],Facing:3b,block_pos:[I;{x},-60,{z+1}],Item:{{id:"minecraft:diamond",count:1}}}}' for x in range(2, 102)]
    # Surekli rahatsiz edilen askilar: uyuyan bir aski her degisiklikte ayni tick uyanmali
    kinds = ["floor", "water", "effect", "gravity", "nograv", "tp", "motion", "rot", "fire", "item", "piston", "magma", "marker", "cart"]
    lines = ["scoreboard players add t bench 1", "execute if score t bench matches 121.. run scoreboard players set t bench 0"]
    at = lambda t, c: lines.append(f"execute if score t bench matches {t} run {c}")
    for n, k in enumerate(kinds):
        x, e = 4 + n * 6, f"@e[type=armor_stand,tag={k},limit=1]"
        load.append(f'summon armor_stand {x}.5 -60 84.5 {{Tags:["{k}"]}}')
        at(0, f"tp {e} {x}.5 -60 84.5 0 0")
        do = {"floor": [(31, f"setblock {x} -61 84 air"), (61, f"setblock {x} -61 84 grass_block")],
              "water": [(33, f"setblock {x+1} -60 84 water"), (63, f"fill {x-4} -60 80 {x+4} -60 88 air replace water")],
              "effect": [(35, f"effect give {e} levitation 1 1")],
              "gravity": [(37, f"attribute {e} gravity base set -0.02"), (57, f"attribute {e} gravity base set 0.08")],
              "nograv": [(39, f"data merge entity {e} {{NoGravity:1b}}"), (45, f"tp {e} {x}.5 -58 84.5"), (69, f"data merge entity {e} {{NoGravity:0b}}")],
              "tp": [(41, f"tp {e} {x}.5 -57 84.5")],
              "motion": [(43, f"data merge entity {e} {{Motion:[0.1,0.4,0.0]}}")],
              "rot": [(47, f"tp {e} {x}.5 -60 84.5 90 0")],
              "fire": [(49, f"data merge entity {e} {{Fire:30s}}")],
              "item": [(51, f"item replace entity {e} armor.chest with iron_chestplate"), (71, f"item replace entity {e} armor.chest with air")],
              "piston": [(53, f"setblock {x-1} -60 84 piston[facing=east]"), (54, f"setblock {x-2} -60 84 redstone_block"), (74, f"setblock {x-2} -60 84 air"), (84, f"setblock {x-1} -60 84 air")],
              "magma": [(55, f"setblock {x} -61 84 magma_block"), (75, f"setblock {x} -61 84 grass_block")],
              "marker": [(59, f"data merge entity {e} {{Marker:1b}}"), (79, f"data merge entity {e} {{Marker:0b}}")],
              "cart": [(65, f"summon minecart {x}.7 -60 84.5"), (95, "kill @e[type=minecart]")]}[k]
        for t, c in do: at(t, c)
    # Ayni sey XP kureleri icin: her turda yeniden konur, birine de ikinci kure eklenir
    orbs = ["floor", "water", "motion", "tp", "piston", "magma", "slab", "slime", "merge", "nograv", "lava", "calm"]
    at(0, "kill @e[type=experience_orb]")
    for n, k in enumerate(orbs):
        x, e = 6 + n * 8, f"@e[type=experience_orb,tag={k},limit=1]"
        at(1, f'summon experience_orb {x}.5 -60 126.5 {{Tags:["{k}"],Value:{n+1}}}')
        do = {"floor": [(41, f"setblock {x} -61 126 air"), (81, f"setblock {x} -61 126 grass_block")],
              "water": [(43, f"setblock {x+1} -60 126 water"), (83, f"fill {x-3} -60 122 {x+3} -60 127 air replace water")],
              "motion": [(45, f"data merge entity {e} {{Motion:[0.1,0.4,0.0]}}")],
              "tp": [(47, f"tp {e} {x}.5 -57 126.5")],
              "piston": [(49, f"setblock {x-1} -60 126 piston[facing=east]"), (50, f"setblock {x-2} -60 126 redstone_block"), (70, f"setblock {x-2} -60 126 air"), (80, f"setblock {x-1} -60 126 air")],
              "magma": [(51, f"setblock {x} -61 126 magma_block"), (85, f"setblock {x} -61 126 grass_block")],
              "slab": [(53, f"setblock {x} -61 126 stone_slab"), (87, f"setblock {x} -61 126 grass_block")],
              "slime": [(55, f"setblock {x} -61 126 slime_block"), (89, f"setblock {x} -61 126 grass_block")],
              "merge": [(t, f"summon experience_orb {x}.5 -60 126.5 {{Value:{n+1}}}") for t in range(42, 90)],
              "nograv": [(57, f"data merge entity {e} {{NoGravity:1b}}"), (59, f"tp {e} {x}.5 -58 126.5"), (91, f"data merge entity {e} {{NoGravity:0b}}")],
              "lava": [(61, f"setblock {x} -60 126 lava"), (93, f"fill {x-3} -60 122 {x+3} -60 127 air replace lava")],
              "calm": []}[k]
        for t, c in do: at(t, c)
    func("t", lines); tick("t"); setup.append("scoreboard objectives add bench dummy")
    check += ["execute if entity @e[type=armor_stand]", "execute if entity @e[type=item_frame]", "scoreboard players get t bench"]
elif S == "piston":
    # Kiziltassiz piston farmi: buyuyen blokla yuz yuze pistonlar, -Dbench.piston=true ile PistonTest buyumeyi iptal eder
    setup += ["time set noon", "gamerule random_tick_speed 60", "fill 0 -61 0 127 -61 63 sand"]
    for x in range(1, 64, 4): # seker kamisi: kamis, su, bos, yandan bakan piston
        load += [f"fill {x+1} -61 0 {x+1} -61 63 water", f"fill {x} -60 0 {x} -60 63 sugar_cane", f"fill {x-1} -59 0 {x-1} -59 63 piston[facing=east]"]
    for x in range(64, 128, 2): # kaktus: yanlari bos olmali, piston ustte
        load += [f"setblock {x} -60 {z} cactus" for z in range(0, 64, 2)] + [f"setblock {x} -58 {z} piston[facing=down]" for z in range(0, 64, 2)]
    for x0, stem in ((0, "melon_stem"), (64, "pumpkin_stem")):
        load += [f"fill {x0} -61 64 {x0+63} -61 127 farmland[moisture=7]", f"fill {x0} -59 64 {x0+63} -59 127 piston[facing=down]"]
        load += [f"fill {x} -60 64 {x} -60 127 {stem}[age=7]" for x in range(x0 + 1, x0 + 63, 3)]
        # Gercek tarla gibi su: her 9 sutunda bir, bir uctaki tarlalar kuru kalir
        load += [f"fill {x} -61 64 {x} -61 119 water" for x in range(x0 + 5, x0 + 63, 9)]
    check = ["execute if block 1 -60 5 sugar_cane", "execute if block 64 -60 0 cactus", "execute if block 1 -60 100 melon_stem", "execute if block 65 -60 100 pumpkin_stem"]
elif S == "worlds":
    check = []
    for w in range(12):
        write(f"{pack}/data/bench/dimension/w{w}.json", json.dumps({"type": "minecraft:overworld", "generator": {"type": "minecraft:flat", "settings": {
            "biome": "minecraft:plains", "layers": [{"block": "minecraft:bedrock", "height": 1}, {"block": "minecraft:dirt", "height": 2}, {"block": "minecraft:grass_block", "height": 1}]}}}))
        e = f"execute in bench:w{w} run "
        setup.append(e + "forceload add 0 0 63 63")
        load += [e + f"summon {MOBS[k%6]} {2+(k%15)*4} -60 {2+(k//15)*6} {NBT}" for k in range(150)]
    check.append("execute if entity @e[type=!player]")
elif S in ("islands", "sfarm"):
    check = [] # Eklenti kendisi kurar: bench/islands.sh, bench/farm.sh
else:
    sys.exit(f"bilinmeyen senaryo: {S}")
for n, l in (("setup", setup), ("load", load), ("check", check)): write(f"{D}/{n}.txt", "\n".join(l) + "\n")
