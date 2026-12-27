package net.truva.truvapaper.util;

/** Switches for small patches that give the same result as the original code. Turn one off with -Dtruvapaper.NAME=false */
public final class Flags {

    /** Reuse the immutable bounding box given to Entity#setBoundingBox instead of copying it. */
    public static final boolean REUSE_BOX = on("reuseBox");
    /** Do not walk through all effect types when no block effect was recorded. */
    public static final boolean SKIP_EMPTY_EFFECTS = on("skipEmptyEffects");
    /** Check whether the pushing entity can be pushed once per query, not once per neighbour. */
    public static final boolean PUSH_SELF_ONCE = on("pushSelfOnce");
    /** Snapshots of containers for plugins are copied directly instead of being saved to NBT and loaded again. */
    public static final boolean DIRECT_SNAPSHOT = on("directSnapshot");
    /** -Dtruvapaper.directSnapshot.verify=true makes the original snapshot as well and compares their NBT. */
    public static final Verify DIRECT_SNAPSHOT_VERIFY = Boolean.getBoolean("truvapaper.directSnapshot.verify") ? new Verify("direct snapshot") : null;

    /** Grass looks at the blocks around without making a position for each, and looks up its base block only once. */
    public static final boolean FAST_GRASS = on("fastGrass");
    /** -Dtruvapaper.fastGrass.verify=true also makes the original decision and compares. */
    public static final Verify FAST_GRASS_VERIFY = Boolean.getBoolean("truvapaper.fastGrass.verify") ? new Verify("fast grass") : null;
    /** Farmland first looks where water was found last time. */
    public static final boolean WATER_HINT = on("waterHint");
    /** -Dtruvapaper.waterHint.verify=true searches anyway and compares. */
    public static final Verify WATER_HINT_VERIFY = Boolean.getBoolean("truvapaper.waterHint.verify") ? new Verify("water hint") : null;

    private Flags() {}

    private static boolean on(final String name) {
        return Boolean.parseBoolean(System.getProperty("truvapaper." + name, "true"));
    }
}
