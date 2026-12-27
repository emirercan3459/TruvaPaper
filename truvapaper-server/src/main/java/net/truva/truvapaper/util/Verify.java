package net.truva.truvapaper.util;

import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.LongAdder;
import org.slf4j.Logger;

/** Counts how often a fast path was compared with the original code and how often the results differed. */
public final class Verify {

    private static final Logger LOGGER = LogUtils.getLogger();
    private final String name;
    private final LongAdder checked = new LongAdder();
    private final LongAdder mismatched = new LongAdder();

    public Verify(final String name) {
        this.name = name;
        // The logging system is already closed in shutdown hooks, write to the raw stream
        Runtime.getRuntime().addShutdownHook(new Thread(() ->
            new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true).println(
                "[TruvaPaper] " + name + " verify: checked=" + this.checked.sum() + " mismatched=" + this.mismatched.sum())));
    }

    public void check(final boolean same, final Object context) {
        this.checked.increment();
        if (!same) {
            this.mismatched.increment();
            LOGGER.error("{} mismatch: {}", this.name, context);
        }
    }
}
