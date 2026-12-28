package net.truva.truvapaper.world;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.waypoints.WaypointTransmitter;
import org.jspecify.annotations.Nullable;

/**
 * Copy of the connections of the locator bar in plain arrays. Every source has a number, so that 200 players looking at 200 players read
 * 200 arrays from start to end instead of searching 40000 times in hash tables. The position that a player knows of a source is next to it.
 */
public final class WaypointSlots {

    /** -Dtruvapaper.waypointSlots=false searches in the table. Only used together with waypointBatch. */
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("truvapaper.waypointSlots", "true"));

    /** No valid block has this value, see {@link #key}. */
    public static final long UNKNOWN = Long.MIN_VALUE;

    /** What one player knows. */
    public static final class Row {
        public WaypointTransmitter.@Nullable Connection[] connections = new WaypointTransmitter.Connection[16];
        /** The {@link #key} that was sent last. {@link #UNKNOWN} if the connection is not about a block or if there is none. */
        public long[] keys = filled(16);

        private void grow(final int slots) {
            final int old = this.keys.length;
            if (slots > old) {
                final int size = Math.max(slots, old * 2);
                this.connections = Arrays.copyOf(this.connections, size);
                this.keys = Arrays.copyOf(this.keys, size);
                Arrays.fill(this.keys, old, size, UNKNOWN);
            }
        }

        private void set(final int slot, final WaypointTransmitter.@Nullable Connection connection) {
            this.connections[slot] = connection;
            this.keys[slot] = connection instanceof WaypointTransmitter.EntityBlockConnection block ? key(block.truvapaper$lastPosition()) : UNKNOWN;
        }
    }

    private final Reference2IntOpenHashMap<WaypointTransmitter> slots = new Reference2IntOpenHashMap<>();
    private final Map<ServerPlayer, Row> rows = new Reference2ObjectOpenHashMap<>();
    private final BitSet used = new BitSet();

    public WaypointSlots() {
        this.slots.defaultReturnValue(-1);
    }

    private static long[] filled(final int size) {
        final long[] keys = new long[size];
        Arrays.fill(keys, UNKNOWN);
        return keys;
    }

    /** Different for every block that has one, {@link #UNKNOWN} for positions far above or below the world. */
    public static long key(final BlockPos position) {
        return position.getY() > -2000 && position.getY() < 2000 ? position.asLong() : UNKNOWN;
    }

    public void add(final WaypointTransmitter waypoint, final Map<ServerPlayer, WaypointTransmitter.Connection> known) {
        if (this.slots.containsKey(waypoint)) {
            return;
        }
        final int slot = this.used.nextClearBit(0);
        this.used.set(slot);
        this.slots.put(waypoint, slot);
        for (final Map.Entry<ServerPlayer, Row> entry : this.rows.entrySet()) {
            entry.getValue().grow(slot + 1);
            entry.getValue().set(slot, known.get(entry.getKey()));
        }
    }

    public void remove(final WaypointTransmitter waypoint) {
        final int slot = this.slots.removeInt(waypoint);
        if (slot >= 0) {
            this.used.clear(slot);
            for (final Row row : this.rows.values()) {
                row.set(slot, null);
            }
        }
    }

    public void addPlayer(final ServerPlayer player, final Map<WaypointTransmitter, WaypointTransmitter.Connection> known) {
        if (!this.rows.containsKey(player)) {
            final Row row = new Row();
            row.grow(this.used.length());
            this.rows.put(player, row);
            known.forEach((waypoint, connection) -> this.set(player, waypoint, connection));
        }
    }

    public void removePlayer(final ServerPlayer player) {
        this.rows.remove(player);
    }

    /** Call after every change of a connection, also if it only sent a new position. */
    public void set(final ServerPlayer player, final WaypointTransmitter waypoint, final WaypointTransmitter.@Nullable Connection connection) {
        final Row row = this.rows.get(player);
        final int slot = this.slots.getInt(waypoint);
        if (row != null && slot >= 0) {
            row.set(slot, connection);
        }
    }

    public void clear() {
        for (final Row row : this.rows.values()) {
            Arrays.fill(row.connections, null);
            Arrays.fill(row.keys, UNKNOWN);
        }
    }

    public @Nullable Row row(final ServerPlayer player) {
        return this.rows.get(player);
    }

    public int slot(final WaypointTransmitter waypoint) {
        return this.slots.getInt(waypoint);
    }
}
