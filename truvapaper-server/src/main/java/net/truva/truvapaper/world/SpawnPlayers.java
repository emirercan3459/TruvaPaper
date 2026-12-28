package net.truva.truvapaper.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.truva.truvapaper.util.Verify;

/**
 * Natural spawning asks for the distance to the nearest player at every position it tries. Only distances up to 128 blocks make a
 * difference, so players on other islands are left out: every square of 64 x 64 blocks has a list of those who are near enough.
 */
public final class SpawnPlayers {

    /** -Dtruvapaper.spawnPlayers=false for the original behaviour. */
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("truvapaper.spawnPlayers"));
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.spawnPlayers.verify") ? new Verify("spawn players") : null;
    /** The largest despawn distance of a mob category. */
    private static final double RANGE = 128.0;
    /** Room for players who are moved while mobs spawn, the lists live for one tick. */
    private static final double MARGIN = 32.0;
    private static final int SHIFT = 6;
    /** Somebody is in the world, but too far away. */
    private static final double FAR = 1.0E12;
    private static final ServerPlayer[] NOBODY = {};

    private final ServerLevel level;
    private final Long2ObjectOpenHashMap<ServerPlayer[]> near = new Long2ObjectOpenHashMap<>();
    private final List<ServerPlayer> found = new ArrayList<>();
    private int tick = -1;
    private boolean anybody;
    private long lastKey;
    private ServerPlayer[] last;

    public SpawnPlayers(final ServerLevel level) {
        this.level = level;
    }

    /** Square of the distance to the nearest player, infinite if there is none; only exact up to 128 blocks. */
    public double nearestSqr(final double x, final double y, final double z) {
        final int now = MinecraftServer.currentTick;
        if (this.tick != now) {
            this.tick = now;
            this.near.clear();
            this.last = null;
            this.anybody = false;
            for (final ServerPlayer player : this.level.players()) {
                this.anybody |= this.counts(player);
            }
        }
        if (!this.anybody) {
            return Double.POSITIVE_INFINITY;
        }
        final int cellX = Mth.floor(x) >> SHIFT, cellZ = Mth.floor(z) >> SHIFT;
        final long key = (long) cellX << 32 | cellZ & 0xFFFFFFFFL;
        ServerPlayer[] players = this.last;
        if (players == null || key != this.lastKey) {
            players = this.near.get(key);
            if (players == null) {
                this.near.put(key, players = this.find(cellX, cellZ));
            }
            this.last = players;
            this.lastKey = key;
        }
        double nearest = FAR;
        for (final ServerPlayer player : players) {
            nearest = Math.min(nearest, player.distanceToSqr(x, y, z));
        }
        return nearest;
    }

    private boolean counts(final ServerPlayer player) {
        return !player.isSpectator() && !(this.level.purpurConfig.mobSpawningIgnoreCreativePlayers && player.isCreative());
    }

    private ServerPlayer[] find(final int cellX, final int cellZ) {
        final double half = (1 << SHIFT) / 2.0, x = (cellX << SHIFT) + half, z = (cellZ << SHIFT) + half, range = RANGE + MARGIN + half;
        this.found.clear();
        for (final ServerPlayer player : this.level.players()) {
            if (Math.abs(player.getX() - x) <= range && Math.abs(player.getZ() - z) <= range && this.counts(player)) {
                this.found.add(player);
            }
        }
        return this.found.isEmpty() ? NOBODY : this.found.toArray(NOBODY);
    }

    /** Both are the same for spawning if they are equal, or both too far away. */
    public static boolean same(final double expected, final double found) {
        return expected == found || expected > RANGE * RANGE && found > RANGE * RANGE && expected != Double.POSITIVE_INFINITY && found != Double.POSITIVE_INFINITY;
    }
}
