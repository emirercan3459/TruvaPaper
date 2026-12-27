package net.truva.truvapaper.world;

import java.util.ArrayDeque;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.truva.truvapaper.util.Verify;
import org.dreeam.leaf.config.modules.async.SparklyPaperParallelWorldTicking;

/**
 * Prototype, off by default: a slow world no longer slows down the others. Builds on Leaf's parallel world ticking, which waits for
 * all worlds in every tick. Here the main thread goes on after {@link #PATIENCE} without the worlds that are not finished ("busy").
 *
 * <p>Only the main thread starts world ticks, so every world that is not busy belongs to it as before. A busy world is left alone:
 * packets and ticks of its players wait. If a plugin touches it anyway, {@link WorldGate} makes the plugin wait for it.
 */
public final class WorldThreads {

    /** -Dtruvapaper.worldThreads=true, needs async.parallel-world-ticking.enabled in leaf-global.yml as well. */
    public static final boolean REQUESTED = Boolean.getBoolean("truvapaper.worldThreads");
    /** Milliseconds the main thread waits for slow worlds, -Dtruvapaper.worldThreads.patience. Leaves it some time for its own work in a tick of 50 ms. */
    private static final long PATIENCE = TimeUnit.MILLISECONDS.toNanos(Long.getLong("truvapaper.worldThreads.patience", 40L));
    /** Test only: -Dtruvapaper.worldThreads.slow=minecraft:the_nether:150 makes every tick of this world take 150 ms longer. */
    private static final String SLOW = System.getProperty("truvapaper.worldThreads.slow", "");

    /** -Dtruvapaper.worldThreads.verify=true checks at every change of an entity or player inventory that the thread owns the world. */
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.worldThreads.verify") ? new Verify("world threads") : null;

    private static volatile Thread main;

    private WorldThreads() {}

    public static boolean active() {
        return main != null;
    }

    /** Main thread, start of every tick. */
    public static void start(final MinecraftServer server) {
        if (REQUESTED && main == null && SparklyPaperParallelWorldTicking.enabled && !server.hasStopped()) {
            WorldGate.lockPlugins();
            main = Thread.currentThread();
        }
    }

    /** Main thread, start of the shutdown: from here on everything runs on one thread again. */
    public static void stop(final MinecraftServer server) {
        if (main != Thread.currentThread()) {
            return;
        }
        printWaits();
        letGo();
        for (final ServerLevel level : server.getAllLevels()) {
            finish(level, Long.MAX_VALUE);
            level.truvapaper$gate.checkKept();
        }
        main = null;
    }

    private static void letGo() {
        WorldGate.unlockPlugins();
    }

    /** The unsynchronised chunk maps of a world follow its owner. */
    public static void take(final ServerLevel level) {
        level.getChunkSource().fullChunksNonSync.setThread();
        level.moonrise$getChunkTaskScheduler().chunkHolderManager.chunkHoldersNoSync.setThread();
    }

    private static void comeBack(final MinecraftServer server) {
        WorldGate.lockPlugins();
        for (final ServerLevel level : server.getAllLevels()) {
            level.truvapaper$gate.checkKept();
            if (!busy(level)) {
                take(level);
            }
        }
    }

    /** Main thread: is a tick of this world still running, or does another world thread use it? */
    public static boolean busy(final Level level) {
        return level instanceof ServerLevel world && (world.truvapaper$ticking != null || world.truvapaper$gate.isKept());
    }

    public static boolean busy(final Connection connection) {
        return active() && connection.getPacketListener() instanceof ServerGamePacketListenerImpl listener && busy(listener.player.level());
    }

    public static void begin(final ServerLevel level) {
        level.truvapaper$gate.beginTick();
    }

    public static void end(final ServerLevel level) {
        if (!SLOW.isEmpty() && SLOW.startsWith(level.dimension().identifier() + ":")) {
            // Like many entities that take 1 ms each
            final long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Long.parseLong(SLOW.substring(SLOW.lastIndexOf(':') + 1)));
            while (System.nanoTime() < end) {
                LockSupport.parkNanos(1_000_000L);
                checkpoint(level);
            }
        }
        level.truvapaper$gate.endTick();
    }

    private static final boolean CHECKPOINTS = Boolean.parseBoolean(System.getProperty("truvapaper.worldThreads.checkpoints", "true"));

    /** World thread, between two entities. */
    public static void checkpoint(final Level level) {
        if (active() && CHECKPOINTS && level instanceof ServerLevel world && world.truvapaper$gate.isOwner() && !WorldGate.insidePlugins()) {
            world.truvapaper$gate.checkpoint();
        }
    }

    /** Main thread, after the ticks were started. Plugins of the worlds may run meanwhile. */
    public static void await(final MinecraftServer server) {
        letGo();
        final long deadline = System.nanoTime() + PATIENCE;
        try {
            for (final ServerLevel level : server.getAllLevels()) {
                finish(level, deadline);
            }
        } finally {
            comeBack(server);
        }
        handlePackets(server);
    }

    private static void finish(final ServerLevel level, final long deadline) {
        final Future<?> tick = level.truvapaper$ticking;
        if (tick == null) {
            return;
        }
        try {
            if (deadline == Long.MAX_VALUE) {
                tick.get();
            } else {
                tick.get(Math.max(0L, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            }
            level.truvapaper$ticking = null;
        } catch (final TimeoutException stillRunning) {
            // stays busy
        } catch (final InterruptedException | ExecutionException e) {
            level.truvapaper$ticking = null;
            throw new RuntimeException(e);
        }
    }

    /** Main thread: worlds that finished since the last tick belong to it again. */
    public static void collect(final MinecraftServer server) {
        for (final ServerLevel level : server.getAllLevels()) {
            if (!busy(level)) {
                continue;
            }
            if (level.truvapaper$ticking != null && level.truvapaper$ticking.isDone()) {
                finish(level, Long.MAX_VALUE);
            }
            level.truvapaper$gate.checkKept();
            if (!busy(level)) {
                take(level);
            }
        }
        handlePackets(server);
    }

    /** Main thread, before a world is removed. */
    public static void collect(final ServerLevel level) {
        if (active() && busy(level)) {
            letGo();
            try {
                finish(level, Long.MAX_VALUE);
            } finally {
                comeBack(level.getServer());
            }
            owns(level); // waits if another world thread keeps it
        }
    }

    /** Main thread, between two ticks: plugins of busy worlds may run while it sleeps. */
    public static void park(final MinecraftServer server, final String reason, final long nanos) {
        if (main != Thread.currentThread()) {
            LockSupport.parkNanos(reason, nanos);
            return;
        }
        letGo();
        try {
            LockSupport.parkNanos(reason, nanos);
        } finally {
            comeBack(server);
        }
    }

    /** @return true if the packet has to wait because the world of the player is busy. Packets of one player stay in order. */
    public static boolean defer(final PacketListener listener, final Runnable handler) {
        if (main != Thread.currentThread() || !(listener instanceof ServerGamePacketListenerImpl game)) {
            return false;
        }
        if (!busy(game.player.level()) && (game.truvapaper$waiting == null || game.truvapaper$waiting.isEmpty())) {
            return false;
        }
        if (game.truvapaper$waiting == null) {
            game.truvapaper$waiting = new ArrayDeque<>();
        }
        game.truvapaper$waiting.add(handler);
        return true;
    }

    private static void handlePackets(final MinecraftServer server) {
        for (final ServerPlayer player : java.util.List.copyOf(server.getPlayerList().getPlayers())) {
            final ServerGamePacketListenerImpl listener = player.connection;
            if (listener == null || listener.truvapaper$waiting == null) {
                continue;
            }
            // A packet may move the player to another world
            while (!listener.truvapaper$waiting.isEmpty() && !busy(listener.player.level())) {
                listener.truvapaper$waiting.poll().run();
            }
        }
    }

    /** -Dtruvapaper.worldThreads.report=true prints at the end which code made the main thread wait for slow worlds. */
    private static final boolean REPORT = Boolean.getBoolean("truvapaper.worldThreads.report");
    private static final java.util.Map<String, long[]> WAITS = new java.util.HashMap<>();

    private static void countWait(final long nanos) {
        final String caller = StackWalker.getInstance().walk(frames -> frames.filter(f -> !f.getClassName().startsWith("net.truva.truvapaper.world"))
            .limit(9).map(f -> f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName()).collect(java.util.stream.Collectors.joining(" < ")));
        final long[] sum = WAITS.computeIfAbsent(caller, key -> new long[2]);
        sum[0]++;
        sum[1] += nanos;
    }

    private static void printWaits() {
        WAITS.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1])).limit(8).forEach(e ->
            System.out.println("[TruvaPaper] BEKLEME " + e.getValue()[0] + " kez, toplam " + e.getValue()[1] / 1_000_000 + " ms: " + e.getKey()));
    }

    /** For all thread checks: may this thread touch the world? Plugin code waits here until it may. */
    public static boolean owns(final Level level) {
        final WorldGate gate = ((ServerLevel) level).truvapaper$gate;
        if (gate.isOwner()) {
            return true;
        }
        if (!WorldGate.insidePlugins()) {
            return false;
        }
        if (Thread.currentThread() != main) {
            gate.enter();
        } else if (busy(level)) {
            final long start = System.nanoTime();
            gate.enter();
            if (REPORT) {
                countWait(System.nanoTime() - start);
            }
        }
        return true;
    }

    /** Plugin code is about to use this entity. It may move to another world while we wait for the first one. */
    public static void touch(final Entity entity) {
        if (!WorldGate.insidePlugins()) {
            return;
        }
        Level level;
        do {
            level = entity.level();
            if (!(level instanceof ServerLevel)) {
                return;
            }
            owns(level);
        } while (level != entity.level());
    }

    /**
     * A player is about to change the world.
     * @return true if this is allowed here: on the main thread, or on a world thread in plugin code, which then keeps the new world
     */
    public static boolean travel(final ServerLevel to) {
        if (!active() || !WorldGate.insidePlugins()) {
            return false;
        }
        if (Thread.currentThread() == main) {
            owns(to);
        } else {
            to.truvapaper$gate.keep();
        }
        return true;
    }

    public static <C extends java.util.Collection<? extends Entity>> C touchAll(final C entities) {
        if (active()) {
            for (final Entity entity : entities) {
                touch(entity);
            }
        }
        return entities;
    }

    public static void touch(final Container container) {
        if (!WorldGate.insidePlugins()) {
            return;
        }
        if (container instanceof Inventory inventory) {
            touch(inventory.player);
        } else if (container instanceof Entity entity) {
            touch(entity);
        } else if (container instanceof BlockEntity block && block.getLevel() instanceof ServerLevel level) {
            owns(level);
        } else if (container instanceof net.minecraft.world.CompoundContainer both) {
            touch(both.container1);
            touch(both.container2);
        }
    }

    public static void verify(final Entity entity) {
        if (active() && entity.valid && entity.level() instanceof ServerLevel level) {
            final boolean mine = level.truvapaper$gate.isOwner() || Thread.currentThread() == main && !busy(level);
            if (!mine) new Throwable("world threads").printStackTrace();
            VERIFY.check(mine, entity + " from " + Thread.currentThread().getName());
        }
    }

    /** Event from a world thread: plugins must not notice that there is more than one. */
    public static void callEvent(final ServerLevel level, final Runnable handler) {
        level.truvapaper$gate.callPlugins(handler);
    }
}
