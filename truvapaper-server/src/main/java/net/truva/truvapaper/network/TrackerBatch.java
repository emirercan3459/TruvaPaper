package net.truva.truvapaper.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.network.ServerPlayerConnection;
import net.truva.truvapaper.util.Verify;

/**
 * While the entity tracker runs, every player gets thousands of small packets from the same thread. The original gives each of them
 * to the network thread as its own task. Here they are collected per player and handed over in groups. The order stays the same:
 * whatever else this thread sends to a player first hands over what was collected.
 */
public final class TrackerBatch {

    /** -Dtruvapaper.trackerBatch=false turns this off. */
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("truvapaper.trackerBatch", "true"));
    /** -Dtruvapaper.trackerBatch.verify=true checks that packets reach the pipeline in the order in which the main thread sent them. */
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.trackerBatch.verify") ? new Verify("tracker batch order") : null;
    /** Small enough that the network threads start to encode while the tracker is still running. */
    public static final int SIZE = 128;

    /** -Dtruvapaper.groupPackets=false turns the groups off: every packet is then given to every viewer on its own. */
    private static final boolean GROUPS = Boolean.parseBoolean(System.getProperty("truvapaper.groupPackets", "true"));
    /** -Dtruvapaper.sameViewers=false ends every group after one entity, otherwise the next entity joins it if the same players see it. */
    public static final boolean SAME_VIEWERS = GROUPS && Boolean.parseBoolean(System.getProperty("truvapaper.sameViewers", "true"));
    private static final int GROUP_SIZE = SAME_VIEWERS ? 64 : 8;
    /** Hands over after this many packets, however large the groups are. */
    public static final int MAX_PACKETS = 512;

    /** The packets of the current entities and who gets them. */
    private final Packet<?>[] group = new Packet<?>[GROUP_SIZE];
    private int groupCount;
    private Object groupTarget;
    private ServerPlayerConnection[] viewers;

    private final List<Connection> connections = new ArrayList<>();
    private Thread owner;
    private boolean open;
    /** Whether everything for every player of this world goes through this batch. Only then may groups contain several entities. */
    private boolean complete;

    public void start(final List<ServerPlayer> players) {
        this.owner = Thread.currentThread();
        this.open = true;
        this.complete = true;
        for (final ServerPlayer player : players) {
            final ServerGamePacketListenerImpl listener = player.connection;
            // Subclasses are fake players of plugins with their own send method
            if (listener != null && listener.getClass() == ServerGamePacketListenerImpl.class && listener.truvapaper$waitsForFlush()
                && listener.connection.truvapaper$startBatch(this)) {
                this.connections.add(listener.connection);
            } else {
                this.complete = false;
            }
        }
    }

    /** For the thread that runs the tracker only; other threads always get false. */
    public boolean accepts() {
        return Thread.currentThread() == this.owner && this.open;
    }

    /**
     * Keeps the packet until {@link #seal}, which has to come before anything else is sent to one of the viewers and before they change.
     * @return false if the caller has to send it
     */
    public boolean group(final Object target, final java.util.function.Supplier<ServerPlayerConnection[]> current, final Packet<?> packet) {
        if (!GROUPS) {
            return false;
        }
        if (this.groupTarget != target || this.groupCount == GROUP_SIZE) {
            final ServerPlayerConnection[] viewers = current.get();
            if (!SAME_VIEWERS || !this.complete || this.groupTarget == null || this.groupCount == GROUP_SIZE || !same(this.viewers, viewers)) {
                this.seal();
                this.viewers = viewers;
            }
            this.groupTarget = target;
        }
        this.group[this.groupCount++] = packet;
        return true;
    }

    private static boolean same(final ServerPlayerConnection[] a, final ServerPlayerConnection[] b) {
        if (a == b) {
            return true;
        }
        if (a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; ++i) {
            if (a[i] != b[i]) {
                return false;
            }
        }
        return true;
    }

    /** The same players have to be in the same order for {@link #same}. */
    public static ServerPlayerConnection[] sort(final ServerPlayerConnection[] viewers) {
        if (SAME_VIEWERS && viewers.length > 1) {
            final long[] order = new long[viewers.length]; // entity id and place in the original, every id is read only once
            for (int i = 0; i < order.length; i++) {
                order[i] = (long) viewers[i].getPlayer().getId() << 32 | i;
            }
            java.util.Arrays.sort(order);
            final ServerPlayerConnection[] sorted = new ServerPlayerConnection[viewers.length]; // someone may be iterating over the original
            for (int i = 0; i < order.length; i++) {
                sorted[i] = viewers[(int) order[i]];
            }
            return sorted;
        }
        return viewers;
    }

    /** After every entity. */
    public void entityDone() {
        if (!SAME_VIEWERS || !this.complete) {
            this.seal();
        }
    }

    /** Gives the packets of the current entities to their viewers. */
    public void seal() {
        final int count = this.groupCount;
        if (this.groupTarget == null || Thread.currentThread() != this.owner) {
            return;
        }
        final ServerPlayerConnection[] viewers = this.viewers;
        this.groupTarget = null;
        this.viewers = null;
        this.groupCount = 0;
        if (count == 0) {
            return;
        }
        final Packet<?>[] packets = java.util.Arrays.copyOf(this.group, count);
        java.util.Arrays.fill(this.group, 0, count, null);
        final Object entry = count == 1 ? packets[0] : new PacketGroup(packets);
        for (final ServerPlayerConnection viewer : viewers) {
            if (viewer instanceof ServerGamePacketListenerImpl listener && listener.connection.truvapaper$collect(entry, packets)) {
                continue;
            }
            for (final Packet<?> packet : packets) {
                viewer.send(packet);
            }
        }
    }

    /** Plugins may write to the channel directly: before they run, everything collected has to be on its way. */
    public TrackerBatch pause() {
        if (Thread.currentThread() == this.owner && this.open) {
            this.seal();
            this.open = false;
            for (final Connection connection : this.connections) {
                connection.truvapaper$handOver();
            }
        }
        return this;
    }

    public void resume() {
        if (Thread.currentThread() == this.owner) {
            this.open = true;
        }
    }

    public void finish() {
        this.seal();
        this.open = false;
        for (final Connection connection : this.connections) {
            connection.truvapaper$stopBatch();
        }
        this.connections.clear();
        this.owner = null;
    }
}
