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
import net.minecraft.world.level.Level;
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
        letGo();
        for (final ServerLevel level : server.getAllLevels()) {
            finish(level, Long.MAX_VALUE);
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
            if (!busy(level)) {
                take(level);
            }
        }
    }

    /** Main thread: is a tick of this world still running? */
    public static boolean busy(final Level level) {
        return level instanceof ServerLevel world && world.truvapaper$ticking != null;
    }

    public static boolean busy(final Connection connection) {
        return active() && connection.getPacketListener() instanceof ServerGamePacketListenerImpl listener && busy(listener.player.level());
    }

    public static void begin(final ServerLevel level) {
        level.truvapaper$gate.beginTick();
    }

    public static void end(final ServerLevel level) {
        if (!SLOW.isEmpty() && SLOW.startsWith(level.dimension().identifier() + ":")) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(Long.parseLong(SLOW.substring(SLOW.lastIndexOf(':') + 1))));
        }
        level.truvapaper$gate.endTick();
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
            if (busy(level) && level.truvapaper$ticking.isDone()) {
                finish(level, Long.MAX_VALUE);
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

    /** For all thread checks: may this thread touch the world? Plugin code waits here until it may. */
    public static boolean owns(final Level level) {
        final WorldGate gate = ((ServerLevel) level).truvapaper$gate;
        if (gate.isOwner()) {
            return true;
        }
        if (!WorldGate.insidePlugins()) {
            return false;
        }
        if (Thread.currentThread() != main || busy(level)) {
            gate.enter();
        }
        return true;
    }

    /** Event from a world thread: plugins must not notice that there is more than one. */
    public static void callEvent(final ServerLevel level, final Runnable handler) {
        level.truvapaper$gate.callPlugins(handler);
    }
}
