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

    /** No search for the nearest biome cell where there is only one biome around. */
    public static final boolean FLAT_BIOME = on("flatBiome");
    /** -Dtruvapaper.flatBiome.verify=true searches anyway and compares. */
    public static final Verify FLAT_BIOME_VERIFY = Boolean.getBoolean("truvapaper.flatBiome.verify") ? new Verify("flat biome") : null;
    /** Crops roll the dice first and look at the blocks around only if they may grow. */
    public static final boolean ROLL_FIRST = on("rollFirst");
    /** -Dtruvapaper.rollFirst.verify=true looks at them anyway and checks that the crop would not have grown. */
    public static final Verify ROLL_FIRST_VERIFY = Boolean.getBoolean("truvapaper.rollFirst.verify") ? new Verify("roll first") : null;
    /** Mob spawning makes its callbacks once per tick, not for every chunk and kind of mob. */
    public static final boolean REUSE_SPAWN_CALLBACKS = on("reuseSpawnCallbacks");
    /** Natural spawning: look for the ground before the biome, and for the players near a chunk once instead of for every category. */
    public static final boolean GROUND_BEFORE_BIOME = on("groundBeforeBiome");
    /** An experience orb on the ground only looks for players and other orbs. */
    public static final boolean RESTING_ORB = on("restingOrb");
    public static final Verify RESTING_ORB_VERIFY = Boolean.getBoolean("truvapaper.restingOrb.verify") ? new Verify("resting orb") : null;
    /** Chunk sections with only one block (nearly always air) or one biome share one object that says so. */
    public static final boolean COMPACT_SECTIONS = on("compactSections");
    public static final Verify COMPACT_SECTIONS_VERIFY = Boolean.getBoolean("truvapaper.compactSections.verify") ? new Verify("compact sections") : null;
    /** ReferenceList (players near a chunk and so on) has no hash table while it is short. */
    public static final boolean SMALL_LISTS = on("smallLists");
    /** A chunk remembers which of its sections have blocks that tick randomly. */
    public static final boolean TICKING_SECTIONS = on("tickingSections");
    public static final Verify TICKING_SECTIONS_VERIFY = Boolean.getBoolean("truvapaper.tickingSections.verify") ? new Verify("ticking sections") : null;
    /** No new object for a position or movement that is the same as before. */
    public static final boolean REUSE_POSITIONS = on("reusePositions");

    /** Attributes of an entity are sent only if they differ from what players already know. Changing an item takes them off and puts the same back. */
    public static final boolean SAME_ATTRIBUTES = on("sameAttributes");
    /** -Dtruvapaper.sameAttributes.verify=true remembers what every viewer was told and compares it with the truth. */
    public static final Verify SAME_ATTRIBUTES_VERIFY = Boolean.getBoolean("truvapaper.sameAttributes.verify") ? new Verify("same attributes") : null;
    /** A changed inventory slot asks only the advancements that this kind of item can matter for. */
    public static final boolean TRIGGER_INDEX = on("triggerIndex");
    /** -Dtruvapaper.triggerIndex.verify=true asks all of them and checks that nothing is missed. */
    public static final Verify TRIGGER_INDEX_VERIFY = Boolean.getBoolean("truvapaper.triggerIndex.verify") ? new Verify("trigger index") : null;

    private Flags() {}

    private static boolean on(final String name) {
        return Boolean.parseBoolean(System.getProperty("truvapaper." + name, "true"));
    }
}
