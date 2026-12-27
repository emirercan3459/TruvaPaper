package net.truva.truvapaper.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;

/**
 * Prototype, off by default: a heavy skyblock island no longer slows down the others in the same world.
 *
 * <p>A region is a group of ticking chunks that touch each other, so nothing that ticks reaches from one region into another. While the
 * server is fast enough this only measures. Once it is not, the time of a tick is shared fairly: cheap regions get all they need, the
 * expensive ones get an equal part of the rest, and their game tick (a "pass") is spread over several server ticks.
 *
 * <p>Within a region everything keeps its pace relative to each other: a pass is one step of scheduled ticks, random ticks and block
 * events, then every entity once, then every block entity once. Players always tick. Everything stays on the main thread, so plugins
 * see nothing but slow mobs and blocks.
 */
public final class FairRegions {

    /** -Dtruvapaper.fairRegions=true, not together with parallel world ticking. */
    public static final boolean ENABLED = Boolean.getBoolean("truvapaper.fairRegions");
    /** Milliseconds a server tick may take before regions are slowed down. */
    private static final long TARGET = TimeUnit.MILLISECONDS.toNanos(Math.max(5, Integer.getInteger("truvapaper.fairRegions.target", 40)));
    /** Ticks between two measurements or searches for regions. */
    private static final int MEASURE = 10, SEARCH = 20;
    private static final long UNLIMITED = Long.MAX_VALUE;

    private static final class Region {
        final LongArrayList chunks = new LongArrayList();
        int sumX, sumZ;
        /** Nanoseconds of this server tick, plus what the ticks before took too much. */
        long spent;
        long budget = UNLIMITED;
        /** Smoothed nanoseconds of a complete pass. */
        double cost;
        long passSpent;
        long pass = ++passes;
        /** This server tick begins a pass, only then blocks tick. */
        boolean starting = true;
        boolean entitiesDone, complete, left;
    }

    /** All passes of all regions have different numbers, so an entity that changes the region is not skipped. */
    private static long passes;

    // Server-wide state, main thread only
    private static boolean measuring, throttling;
    private static int tickCount, tooMuch;
    /** Smoothed time of a server tick outside of all regions. */
    private static double other;
    private static long worked;
    private static Region current;
    private static long since;
    private static long lastLog;

    private final ServerLevel level;
    private Long2ObjectOpenHashMap<Region> byChunk = new Long2ObjectOpenHashMap<>();
    private List<Region> regions = new ArrayList<>();

    private FairRegions(final ServerLevel level) {
        this.level = level;
    }

    public static FairRegions create(final ServerLevel level) {
        return ENABLED && !SparklyPaperParallelWorldTicking.enabled ? new FairRegions(level) : null;
    }

    // ---- once per server tick

    public static void beginTick(final MinecraftServer server) {
        tickCount++;
        measuring = throttling || tickCount % MEASURE == 0;
        worked = 0;
        current = null;
        for (final ServerLevel level : server.getAllLevels()) {
            final FairRegions fair = level.truvapaper$fair;
            if (fair == null) {
                return;
            }
            if (tickCount % SEARCH == 0) {
                fair.search();
            }
            for (final Region region : fair.regions) {
                fair.begin(region);
            }
        }
    }

    private void begin(final Region region) {
        if (region.budget == UNLIMITED) {
            region.spent = 0;
            region.starting = true;
        } else {
            region.spent = Math.max(0L, region.spent - region.budget);
            region.starting = region.complete && region.spent < region.budget;
        }
        region.left = false;
        if (region.starting) {
            region.passSpent = 0;
            region.pass = ++passes;
            region.entitiesDone = false;
            region.complete = false;
        } else {
            // Time stands still for the scheduled ticks here
            for (int i = 0; i < region.chunks.size(); i++) {
                final long chunk = region.chunks.getLong(i);
                this.level.getBlockTicks().truvapaper$hold(chunk);
                this.level.getFluidTicks().truvapaper$hold(chunk);
            }
        }
    }

    public static void endTick(final MinecraftServer server, final long nanos) {
        if (!measuring) {
            return;
        }
        switchTo(null);
        double wanted = 0;
        final List<Region> all = new ArrayList<>();
        for (final ServerLevel level : server.getAllLevels()) {
            final FairRegions fair = level.truvapaper$fair;
            if (fair == null) {
                return;
            }
            for (final Region region : fair.regions) {
                if (region.budget == UNLIMITED || region.complete) {
                    if (region.passSpent != 0) {
                        region.cost += (region.passSpent - region.cost) * 0.3;
                        region.passSpent = 0;
                    }
                }
                wanted += region.cost;
                all.add(region);
            }
        }
        if (tickCount % MEASURE != 0) {
            return;
        }
        other += (Math.max(0L, nanos - worked) - other) * 0.3;
        final double available = Math.max(TARGET - other, TARGET / 4.0);
        // A single long tick, for example a garbage collection, changes nothing
        tooMuch = wanted > available ? Math.min(3, tooMuch + 1) : wanted < available * 0.9 ? Math.max(0, tooMuch - 1) : tooMuch;
        if (!throttling && tooMuch == 3) {
            throttling = true;
        } else if (throttling && tooMuch == 0) {
            throttling = false;
            all.forEach(region -> {
                region.budget = UNLIMITED;
                region.complete = true;
            });
            System.out.println("[TruvaPaper] Butun bolgeler yeniden tam hizda");
        }
        if (throttling) {
            share(all, available);
            log(server);
        }
    }

    /** Nobody gets more than he needs, and nobody who gets less than he needs gets less than another. */
    private static void share(final List<Region> all, double available) {
        all.sort(Comparator.comparingDouble(region -> region.cost));
        int left = all.size();
        for (final Region region : all) {
            final double part = Math.max(100_000.0, available / left--);
            if (region.cost <= part) {
                available -= region.cost;
                if (region.budget != UNLIMITED) {
                    region.budget = UNLIMITED;
                    region.complete = true;
                }
            } else {
                available -= part;
                if (region.budget == UNLIMITED) {
                    region.complete = true; // the pass of this tick was a whole one
                    region.spent = 0;
                }
                region.budget = (long) part;
            }
        }
    }

    private static void log(final MinecraftServer server) {
        final long now = System.nanoTime();
        if (lastLog != 0 && now - lastLog < TimeUnit.MINUTES.toNanos(1)) {
            return;
        }
        lastLog = now;
        for (final ServerLevel level : server.getAllLevels()) {
            for (final Region region : level.truvapaper$fair.regions) {
                if (region.budget != UNLIMITED) {
                    System.out.printf(java.util.Locale.ROOT, "[TruvaPaper] Agir bolge yavaslatildi: %s x=%d z=%d, %.1f ms istiyor, payi %.1f ms, yaklasik %.1f TPS%n",
                        level.dimension().identifier(), region.sumX / region.chunks.size() * 16, region.sumZ / region.chunks.size() * 16,
                        region.cost / 1e6, region.budget / 1e6, 20.0 * region.budget / region.cost);
                }
            }
        }
    }

    // ---- questions of the world

    private static void switchTo(final Region region) {
        final long now = System.nanoTime();
        if (current != null) {
            current.spent += now - since;
            current.passSpent += now - since;
            worked += now - since;
        }
        current = region;
        since = now;
    }

    /** What follows is no work of a region. */
    public void leave() {
        if (measuring) {
            switchTo(null);
        }
    }

    /** May the blocks of this chunk tick now? */
    public boolean blocksTick(final long chunk) {
        if (!throttling) {
            return true;
        }
        final Region region = this.byChunk.get(chunk);
        return region == null || region.starting;
    }

    /** The work that follows is for this chunk. */
    public void count(final long chunk) {
        if (measuring) {
            switchTo(this.byChunk.get(chunk));
        }
    }

    public boolean entityTicks(final Entity entity) {
        if (!measuring) {
            return true;
        }
        if (entity instanceof ServerPlayer || !entity.getPassengers().isEmpty() && entity.hasPassenger(passenger -> passenger instanceof ServerPlayer)) {
            // Players always tick, so their time must not use up what the region gets: it might never go on
            switchTo(null);
            return true;
        }
        final Region region = this.byChunk.get(ChunkPos.pack(entity.getBlockX() >> 4, entity.getBlockZ() >> 4));
        if (region == null || region.budget == UNLIMITED) {
            switchTo(region);
            return true;
        }
        if (region.entitiesDone || entity.truvapaper$pass == region.pass) {
            return false;
        }
        switchTo(region);
        if (region.spent >= region.budget) {
            region.left = true;
            return false;
        }
        entity.truvapaper$pass = region.pass;
        return true;
    }

    public void entitiesDone() {
        this.leave();
        if (throttling) {
            for (final Region region : this.regions) {
                if (region.budget != UNLIMITED && !region.left) {
                    region.entitiesDone = true;
                }
            }
        }
    }

    public boolean blockEntityTicks(final LevelChunk.RebindableTickingBlockEntityWrapper ticker) {
        if (!measuring) {
            return true;
        }
        final Region region = this.byChunk.get(ChunkPos.pack(ticker.getPos()));
        if (region == null || region.budget == UNLIMITED) {
            switchTo(region);
            return true;
        }
        if (!region.entitiesDone || region.complete || ticker.truvapaper$pass == region.pass) {
            return false;
        }
        switchTo(region);
        if (region.spent >= region.budget) {
            region.left = true;
            return false;
        }
        ticker.truvapaper$pass = region.pass;
        return true;
    }

    public void blockEntitiesDone() {
        this.leave();
        if (throttling) {
            for (final Region region : this.regions) {
                if (region.budget != UNLIMITED && region.entitiesDone && !region.left) {
                    region.complete = true;
                }
            }
        }
    }

    // ---- search

    /** Finds the groups of ticking chunks. A group goes on with the state of the old region that most of its chunks come from. */
    private void search() {
        final var ticking = this.level.moonrise$getTickingChunks();
        final LevelChunk[] chunks = ticking.getRawDataUnchecked();
        final int size = ticking.size();
        if (this.unchanged(chunks, size)) {
            return;
        }
        final Long2ObjectOpenHashMap<Region> old = this.byChunk, found = new Long2ObjectOpenHashMap<>(size * 2);
        final LongArrayList open = new LongArrayList(size);
        for (int i = 0; i < size; i++) {
            open.add(chunks[i].getPos().pack());
        }
        final it.unimi.dsi.fastutil.longs.LongOpenHashSet free = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(open);
        final List<Region> result = new ArrayList<>();
        final java.util.Set<Region> used = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        final LongArrayList group = new LongArrayList();
        for (int i = 0; i < size; i++) {
            final long start = open.getLong(i);
            if (!free.remove(start)) {
                continue;
            }
            group.clear();
            group.add(start);
            for (int next = 0; next < group.size(); next++) {
                final int x = ChunkPos.getX(group.getLong(next)), z = ChunkPos.getZ(group.getLong(next));
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        final long neighbour = ChunkPos.pack(x + dx, z + dz);
                        if (free.remove(neighbour)) {
                            group.add(neighbour);
                        }
                    }
                }
            }
            final java.util.IdentityHashMap<Region, int[]> origins = new java.util.IdentityHashMap<>();
            for (int n = 0; n < group.size(); n++) {
                final Region origin = old.get(group.getLong(n));
                if (origin != null) {
                    origins.computeIfAbsent(origin, key -> new int[1])[0]++;
                }
            }
            Region main = null;
            int most = 0;
            double cost = 0;
            for (final var entry : origins.entrySet()) {
                final Region origin = entry.getKey();
                final int count = entry.getValue()[0];
                cost += origin.cost * count / origin.chunks.size();
                if (count > most && !used.contains(origin)) {
                    main = origin;
                    most = count;
                }
            }
            final Region region = new Region();
            if (main != null) {
                used.add(main);
                region.spent = main.spent;
                region.budget = main.budget;
                region.passSpent = main.passSpent;
                region.pass = main.pass;
                region.entitiesDone = main.entitiesDone;
                region.complete = main.complete;
            }
            region.cost = cost;
            region.chunks.addAll(group);
            for (int n = 0; n < group.size(); n++) {
                final long chunk = group.getLong(n);
                region.sumX += ChunkPos.getX(chunk);
                region.sumZ += ChunkPos.getZ(chunk);
                found.put(chunk, region);
            }
            result.add(region);
        }
        this.byChunk = found;
        this.regions = result;
    }

    private boolean unchanged(final LevelChunk[] chunks, final int size) {
        if (size != this.byChunk.size()) {
            return false;
        }
        for (int i = 0; i < size; i++) {
            if (!this.byChunk.containsKey(chunks[i].getPos().pack())) {
                return false;
            }
        }
        return true;
    }

    /** For tests: what is known about the region of this chunk. */
    public static String describe(final org.bukkit.Location at) {
        final FairRegions fair = ((org.bukkit.craftbukkit.CraftWorld) at.getWorld()).getHandle().truvapaper$fair;
        final Region region = fair == null ? null : fair.byChunk.get(ChunkPos.pack(at.getBlockX() >> 4, at.getBlockZ() >> 4));
        return region == null ? "bolge yok" : String.format(java.util.Locale.ROOT, "%d chunk, %.2f ms istiyor, payi %s, borc %.2f ms, baslar %b, varliklar bitti %b, bitti %b", region.chunks.size(), region.cost / 1e6,
            region.budget == UNLIMITED ? "sinirsiz" : region.budget / 1000 / 1e3 + " ms", region.spent / 1e6, region.starting, region.entitiesDone, region.complete);
    }

    public static FairRegions of(final Level level) {
        return level instanceof ServerLevel world ? world.truvapaper$fair : null;
    }
}
