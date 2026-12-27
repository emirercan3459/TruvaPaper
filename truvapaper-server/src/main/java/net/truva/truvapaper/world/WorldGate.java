package net.truva.truvapaper.world;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Prototype of the translation layer between Bukkit plugins and worlds that tick on their own threads. {@link WorldThreads} connects it to the server.
 *
 * <p>Rules:
 * <ol>
 *   <li>A world has at most one owner thread at a time. Its own thread owns it during a tick.</li>
 *   <li>Plugin code only runs under one global lock, so plugins still see a single thread.</li>
 *   <li>Only the holder of that lock may take worlds that belong to other threads, and gives them back together with the lock.</li>
 *   <li>If a handler moves a player to another world, its thread keeps that world until the end of the tick, because the code
 *       around the event goes on with the player.</li>
 *   <li>A world thread that waits for the lock lends its worlds meanwhile. An event handler may change the world at this point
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

    /** Worlds this world thread keeps until the end of its tick. */
    private static final ThreadLocal<List<WorldGate>> KEPT = ThreadLocal.withInitial(ArrayList::new);

    private final String name;
    private final ReentrantLock state = new ReentrantLock();
    private final Condition changed = this.state.newCondition();
    private volatile Thread owner;
    private volatile boolean wanted;
    /** A thread of another world keeps or kept this one. Guarded by the plugin lock. */
    private boolean kept;

    /** Runs on the new owner every time a thread takes the world. */
    private final Runnable moved;

    public WorldGate(final String name) {
        this(name, () -> {});
    }

    public WorldGate(final String name, final Runnable moved) {
        this.name = name;
        this.moved = moved;
    }

    /** @return true if this thread runs plugin code, that means it may take worlds */
    public static boolean insidePlugins() {
        return INSIDE.get();
    }

    /** Main thread: everything until {@link #unlockPlugins} counts as plugin code. */
    public static void lockPlugins() {
        PLUGINS.lock();
        INSIDE.set(true);
    }

    public static void unlockPlugins() {
        INSIDE.set(false);
        giveBack();
        PLUGINS.unlock();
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
        final List<WorldGate> kept = KEPT.get();
        kept.forEach(WorldGate::release);
        kept.clear();
        this.release();
    }

    /**
     * World thread, between the ticks of two entities, where nothing of them is still in use: whoever waits for this world gets it now
     * instead of at the end of the tick. Anything may change here, just like in an event.
     */
    public void checkpoint() {
        final List<WorldGate> kept = KEPT.get();
        if (!kept.isEmpty()) {
            kept.forEach(WorldGate::release);
            kept.clear();
        }
        if (this.wanted) {
            this.release();
            this.acquire(false);
        }
    }

    /** World thread in plugin code: take this world until the end of the tick or the next {@link #checkpoint}. */
    public void keep() {
        if (this.isOwner() && !TAKEN.contains(this)) {
            return; // its own world or already kept
        }
        this.enter();
        TAKEN.remove(this);
        KEPT.get().add(this);
        this.kept = true;
    }

    /** Holder of the plugin lock: is another world thread still using this world? */
    public boolean isKept() {
        return this.kept;
    }

    /** Holder of the plugin lock: notice that the other thread is done with it. */
    public void checkKept() {
        if (this.kept && this.owner == null) {
            this.kept = false;
        }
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
            final List<WorldGate> kept = KEPT.get();
            kept.forEach(WorldGate::release);
            this.release();
            PLUGINS.lock();
            this.acquire(true);
            for (final WorldGate gate : kept) {
                gate.acquire(true);
                gate.kept = true;
            }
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
            this.moved.run();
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
