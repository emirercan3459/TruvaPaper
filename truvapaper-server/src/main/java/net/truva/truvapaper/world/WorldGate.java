package net.truva.truvapaper.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Prototype of the translation layer between Bukkit plugins and worlds that tick on their own threads. Not connected to the server yet.
 *
 * <p>Rules:
 * <ol>
 *   <li>A world has at most one owner thread at a time. Its own thread owns it during a tick.</li>
 *   <li>Plugin code only runs under one global lock, so plugins still see a single thread.</li>
 *   <li>Only the holder of that lock may take worlds that belong to other threads, and gives them back together with the lock.</li>
 *   <li>A world thread that waits for the lock lends its world meanwhile. An event handler may change the world at this point
 *       anyway, so the code around the event already has to expect it.</li>
 * </ol>
 * The holder of the lock therefore only waits for worlds that are running, and running worlds never wait while keeping their world:
 * there is no circle, so no deadlock.
 */
public final class WorldGate {

    private static final ReentrantLock PLUGINS = new ReentrantLock(true);
    /** Worlds taken by the holder of the plugin lock. Guarded by that lock. */
    private static final List<WorldGate> TAKEN = new ArrayList<>();
    private static final ThreadLocal<Boolean> INSIDE = ThreadLocal.withInitial(() -> false);

    private final String name;
    private final ReentrantLock state = new ReentrantLock();
    private final Condition changed = this.state.newCondition();
    private volatile Thread owner;
    private boolean wanted;

    public WorldGate(final String name) {
        this.name = name;
    }

    public boolean isOwner() {
        return this.owner == Thread.currentThread();
    }

    /** World thread: start of a tick. Lets a waiting plugin go first, otherwise a busy world would never let it in. */
    public void beginTick() {
        this.acquire(false);
    }

    /** World thread: end of a tick. */
    public void endTick() {
        this.release();
    }

    /** World thread: runs an event handler. The world is still owned by this thread afterwards. */
    public void callPlugins(final Runnable handler) {
        if (!this.isOwner()) {
            throw new IllegalStateException("Event of " + this.name + " from a thread that does not own it");
        }
        if (INSIDE.get()) {
            // Handler inside a handler: the outer call gives everything back
            handler.run();
            return;
        }
        if (!PLUGINS.tryLock()) {
            this.release();
            PLUGINS.lock();
            this.acquire(true);
        }
        runAndUnlock(handler);
    }

    private static void runAndUnlock(final Runnable handler) {
        INSIDE.set(true);
        try {
            handler.run();
        } finally {
            INSIDE.set(false);
            giveBack();
            PLUGINS.unlock();
        }
    }

    /** Main thread: scheduler tasks, commands and everything else that belongs to plugins. */
    public static void runPlugins(final Runnable task) {
        if (INSIDE.get()) {
            task.run();
            return;
        }
        PLUGINS.lock();
        runAndUnlock(task);
    }

    /** Plugin code: has to run before the world is touched. Cheap if it is already ours. */
    public void enter() {
        if (this.isOwner()) {
            return;
        }
        if (!INSIDE.get()) {
            throw new IllegalStateException("Access to " + this.name + " from outside of plugin code");
        }
        this.acquire(true);
        TAKEN.add(this);
    }

    private static void giveBack() {
        for (final WorldGate gate : TAKEN) {
            gate.release();
        }
        TAKEN.clear();
    }

    private void acquire(final boolean first) {
        this.state.lock();
        try {
            if (first) {
                this.wanted = true;
            }
            while (this.owner != null || !first && this.wanted) {
                this.changed.awaitUninterruptibly();
            }
            if (first) {
                this.wanted = false;
            }
            this.owner = Thread.currentThread();
        } finally {
            this.state.unlock();
        }
    }

    private void release() {
        this.state.lock();
        try {
            if (this.owner != Thread.currentThread()) {
                throw new IllegalStateException(this.name + " belongs to " + this.owner);
            }
            this.owner = null;
            this.changed.signalAll();
        } finally {
            this.state.unlock();
        }
    }
}
