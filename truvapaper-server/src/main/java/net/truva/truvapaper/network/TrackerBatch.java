package net.truva.truvapaper.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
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

    private final List<Connection> connections = new ArrayList<>();
    private Thread owner;
    private boolean open;

    public void start(final List<ServerPlayer> players) {
        this.owner = Thread.currentThread();
        this.open = true;
        for (final ServerPlayer player : players) {
            final ServerGamePacketListenerImpl listener = player.connection;
            // Subclasses are fake players of plugins with their own send method
            if (listener != null && listener.getClass() == ServerGamePacketListenerImpl.class && listener.truvapaper$waitsForFlush()
                && listener.connection.truvapaper$startBatch(this)) {
                this.connections.add(listener.connection);
            }
        }
    }

    /** For the thread that runs the tracker only; other threads always get false. */
    public boolean accepts() {
        return Thread.currentThread() == this.owner && this.open;
    }

    /** Plugins may write to the channel directly: before they run, everything collected has to be on its way. */
    public TrackerBatch pause() {
        if (Thread.currentThread() == this.owner && this.open) {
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
        this.open = false;
        for (final Connection connection : this.connections) {
            connection.truvapaper$stopBatch();
        }
        this.connections.clear();
        this.owner = null;
    }
}
