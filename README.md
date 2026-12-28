<div align="center">

![TruvaPaper](public/banner.png)

**A Paper-compatible Minecraft server built around how real servers are actually played**

Minecraft 26.3 · Java 25 · based on [Leaf](https://github.com/Winds-Studio/Leaf)

[Türkçe](README.tr.md) · **English**

</div>

> [!WARNING]
> **Experimental.** TruvaPaper has been tested with bots and real plugins on a test machine, not yet on a live server. Take backups and try it on a test server first.

> [!NOTE]
> **This is an AI project.** The code, tests and measurements are written by [Claude](https://claude.com/claude-code) (Anthropic), directed by [@emirercan3459](https://github.com/emirercan3459), founder of Truva Network. Claude is a co-author of every commit of ours.

## Why we started

Paper, Purpur, Leaf and others do great work, and TruvaPaper would not exist without them. But running our own network we kept hitting the same walls:

- **Forks are built for the general case.** A box mining server, a skyblock server, a lobby full of armor stands and a mob arena are slow for completely different reasons. We found few optimizations that were made for, and measured on, these game modes one by one.
- **One heavy player slows everybody down.** All islands of a skyblock server share one world and one tick. When a single island builds a giant farm, everyone lags with it.
- **All worlds wait for each other.** A slow world takes the TPS of every other world with it. Existing answers either ask plugins to be rewritten or wait for the slowest world anyway.
- **"Faster" is rarely shown.** Many settings promise performance without saying how much, in which situation, or what they change in the game.

So we set these rules:

1. **Measure by game mode.** Box, skyblock, farms, lobby, many worlds, with connected bot players and real plugins.
2. **Same result as before.** Performance patches are run next to the original code and compared, often millions of times. One difference means the patch is not done.
3. **Everything has a switch.** Every patch can be turned off in `config/truvapaper.yml`.
4. **No gain, no patch.** What does not help is removed, and the report says so.
5. **Plugins must not notice.** The Bukkit, Spigot and Paper APIs stay as they are.

## What it does

Each number compares the same server **with and without that one patch** (usually two rounds, 50 bots). These are not comparisons with other forks, and they do not add up.

| Patch | Where it helps | Result |
|---|---|---|
| Armor stands that stand still sleep | Lobby, decoration | tick −46% / −55% |
| Skip visibility checks that cannot change | Lobby / box / mobs | tick −39% / −24% / −13% or better |
| The same for players, and without checking the whole world again when somebody enters another chunk | 200 players in one place | tick −16%, total CPU −7% |
| Wake up entities around players in one pass | Lobby / mobs | tick −39% / −14% or better |
| Update the locator bar once per tick instead of on every step | 200 / 50 players in one place, locator bar on | tick −62% / −16%, total CPU −65% / −23% |
| Keep the locator bar in arrays instead of hash tables, sort viewers faster | 200 players in one place, box mining / lobby | tick about −9% / −10% |
| Items lying on the ground sleep | Box mining | tick −11% / −15% |
| Send packets of a tick as one buffer | Many players and mobs | total CPU −36% (mobs), −13% / −26% (box) |
| Hand one packet group to all viewers | Mob farms | tick −7.5% / −10.5%, CPU −21% / −26% |
| Send only the visible part of the items of others (`minimalItems`, off by default) | Box mining, crowds with heavy items | traffic −68%, total CPU −59% (stress test, one round) |
| Do not send unchanged attributes again, ask only the advancements an item matters for | Box mining (50 bots in one mine) | total traffic −31% / −30%, tick −49% / −28% |
| Faster grass and farmland ticks | Skyblock | tick −6% / −11% |

All patches, failed attempts and open questions are in the [work report](GECE-RAPORU.md) (Turkish).

### Experimental, off by default

**Fair islands** (`fairRegions`, in development): groups of chunks that touch each other form a region. While the server keeps up, nothing changes. When it does not, the time of a tick is shared fairly, so only the heavy island slows down. Everything stays on the main thread, so plugins still see a single thread.

| First test: 10 real skyblock islands, 4000 mobs on one | Heavy island | Other 9 islands |
|---|---|---|
| Off | 3.6 TPS | 3.6 TPS |
| On (BSkyBlock) | 0.7 TPS | **20 TPS** |
| On (SuperiorSkyblock2) | 1.4 TPS | **20 TPS** |

**Independent worlds** (`worldThreads`): a slow world no longer holds up the others. Plugin calls go through a translation layer, so plugins still see a single thread.

| 15 worlds, one of them very slow, a plugin that touches all of them | Slow world | Other 14 worlds |
|---|---|---|
| Waiting for all worlds | 6.4 TPS | 6.4 TPS |
| Independent | 5.0 TPS | **20 TPS** |

## Download

Test builds are under [Releases](https://github.com/emirercan3459/TruvaPaper/releases). They are pre-releases: back up your worlds first, because worlds opened with 26.3 cannot go back to an older version.

## Build

Needs Java 25 and Git.

```bash
./gradlew applyAllPatches       # generates the sources
./gradlew createLeafclipJar     # jar in truvapaper-server/build/libs/
```

Start it like any Paper server. Settings are written to `config/truvapaper.yml` on the first start.

## Test it yourself

```bash
S=skyblock BOTS=50 bench/bench.sh my-test server.jar     # speed of one scenario
bench/verify.sh server.jar                               # compares the patches with the original code
bench/ab.sh "box farm" old.jar new.jar                   # two jars, one after another
```

Results depend on the machine. The same jar varied by about 7% between runs on ours, so small differences mean little.

## Where is what

| Folder | Content |
|---|---|
| `truvapaper-server/src/main/java` | Our own server classes |
| `truvapaper-server/minecraft-patches` | Our changes to Minecraft |
| `truvapaper-server/paper-patches` | Our changes to Paper / CraftBukkit |
| `bench` | Scenarios, bots, verification and measuring tools |

## Credits and license

TruvaPaper stands on [Leaf](https://github.com/Winds-Studio/Leaf), [Paper](https://github.com/PaperMC/Paper) and all projects they build on. Thank you.

The license comes from Leaf: patches are MIT unless their header says otherwise, the compiled jar is GPL-3.0. Texts are in [`licenses`](licenses). Banner background made with Google Antigravity.

Not affiliated with Mojang, Microsoft, PaperMC or Winds Studio.
