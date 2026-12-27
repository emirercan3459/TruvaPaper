package net.truva.truvapaper.util;

/** Switches for small patches that give the same result as the original code. Turn one off with -Dtruvapaper.NAME=false */
public final class Flags {

    /** Reuse the immutable bounding box given to Entity#setBoundingBox instead of copying it. */
    public static final boolean REUSE_BOX = on("reuseBox");
    /** Do not walk through all effect types when no block effect was recorded. */
    public static final boolean SKIP_EMPTY_EFFECTS = on("skipEmptyEffects");
    /** Check whether the pushing entity can be pushed once per query, not once per neighbour. */
    public static final boolean PUSH_SELF_ONCE = on("pushSelfOnce");

    private Flags() {}

    private static boolean on(final String name) {
        return Boolean.parseBoolean(System.getProperty("truvapaper." + name, "true"));
    }
}
