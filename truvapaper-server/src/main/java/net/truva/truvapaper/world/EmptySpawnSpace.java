package net.truva.truvapaper.world;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.truva.truvapaper.util.Verify;

/**
 * Natural spawning tries random heights between the bottom of the world and the highest block. Below a skyblock island that is mostly
 * air, where no mob can appear: they all need a block below them or a fluid. An attempt keeps its height and moves a few blocks
 * sideways, so when the sections around are air it is known to fail before it starts.
 */
public final class EmptySpawnSpace {

    /** -Dtruvapaper.emptySpawnSpace=false for the original behaviour. */
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("truvapaper.emptySpawnSpace"));
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.emptySpawnSpace.verify") ? new Verify("empty spawn space") : null;
    /** Plugins that write into the sections directly are not noticed, so nothing is remembered for longer. */
    private static final int REMEMBER = 200;
    private static final int MAX_RADIUS = 4;

    private final ServerLevel level;
    /** Chunks an attempt can reach, 0: not known yet, -1: something here spawns in the air. */
    private int radius;

    public EmptySpawnSpace(final ServerLevel level) {
        this.level = level;
    }

    /** A section got its first block. */
    public void filled(final LevelChunk chunk, final int section) {
        if (section < Long.SIZE) {
            this.tellNeighbours(chunk, 1L << section);
        }
    }

    public void loaded(final LevelChunk chunk) {
        final long own = filled(chunk);
        if (own != 0L) {
            this.tellNeighbours(chunk, own);
        }
    }

    private void tellNeighbours(final LevelChunk center, final long filled) {
        if (!ENABLED || this.radius <= 0) {
            return; // nothing is remembered yet
        }
        final int x = center.getPos().x(), z = center.getPos().z();
        center.truvapaper$filledAround |= filled;
        for (int dx = -this.radius; dx <= this.radius; dx++) {
            for (int dz = -this.radius; dz <= this.radius; dz++) {
                final LevelChunk chunk = this.level.getChunkIfLoaded(x + dx, z + dz);
                if (chunk != null) {
                    chunk.truvapaper$filledAround |= filled;
                }
            }
        }
    }

    private static long filled(final LevelChunk chunk) {
        final LevelChunkSection[] sections = chunk.getSections();
        long filled = 0L;
        for (int i = 0; i < sections.length && i < Long.SIZE; i++) {
            if (!sections[i].hasOnlyAir()) {
                filled |= 1L << i;
            }
        }
        return filled;
    }

    /** True if an attempt that starts in this chunk at this height can not spawn anything. */
    public boolean hopeless(final LevelChunk chunk, final int y) {
        final int section = chunk.getSectionIndex(y), below = chunk.getSectionIndex(y - 1);
        final LevelChunkSection[] sections = chunk.getSections();
        if (below < 0 || section >= sections.length || sections.length > Long.SIZE || !sections[section].hasOnlyAir() || !sections[below].hasOnlyAir()) {
            return false;
        }
        return this.known(chunk) && (chunk.truvapaper$filledAround & (1L << section | 1L << below)) == 0L;
    }

    /** Makes sure that the filled sections around the chunk are known, false if empty space does not matter here. */
    private boolean known(final LevelChunk chunk) {
        if (this.radius <= 0 && (this.radius < 0 || (this.radius = this.findRadius()) < 0)) {
            return false;
        }
        if (com.destroystokyo.paper.event.entity.PreCreatureSpawnEvent.getHandlerList().getRegisteredListeners().length != 0) {
            return false; // they want to hear about every attempt
        }
        final int now = net.minecraft.server.MinecraftServer.currentTick;
        if (now - chunk.truvapaper$spaceTick >= REMEMBER || chunk.truvapaper$spaceTick == 0) {
            chunk.truvapaper$spaceTick = now;
            chunk.truvapaper$filledAround = this.filledAround(chunk);
        }
        return true;
    }

    private long filledAround(final LevelChunk center) {
        final int x = center.getPos().x(), z = center.getPos().z();
        long filled = 0L;
        for (int dx = -this.radius; dx <= this.radius; dx++) {
            for (int dz = -this.radius; dz <= this.radius; dz++) {
                final LevelChunk chunk = this.level.getChunkIfLoaded(x + dx, z + dz);
                if (chunk != null) {
                    filled |= filled(chunk);
                }
            }
        }
        return filled;
    }

    private int findRadius() {
        if (this.level.dimensionType().timelines().stream().anyMatch(line -> line.value().attributes().contains(EnvironmentAttributes.NATURAL_MOB_SPAWNS))) {
            return -1;
        }
        final var registries = this.level.registryAccess();
        final MobSpawnSettings none = EnvironmentAttributes.NATURAL_MOB_SPAWNS.defaultValue();
        final MobSpawnSettings base = this.level.dimensionType().attributes().applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS, none);
        int most = this.largestGroup(base);
        for (final var biome : registries.lookupOrThrow(Registries.BIOME)) {
            most = Math.max(most, this.largestGroup(biome.getAttributes().applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS, base)));
        }
        for (final var structure : registries.lookupOrThrow(Registries.STRUCTURE)) {
            for (final var override : structure.spawnOverrides().values()) {
                most = Math.max(most, this.largestGroup(override.spawns()));
            }
        }
        // Up to 4 steps before the mob is chosen, 5 blocks each
        final int chunks = most == Integer.MAX_VALUE ? Integer.MAX_VALUE : (Math.max(4, most) * 5 + 15) / 16;
        return chunks > MAX_RADIUS ? -1 : chunks;
    }

    private int largestGroup(final MobSpawnSettings settings) {
        int most = 0;
        for (final MobCategory category : MobCategory.values()) {
            most = Math.max(most, this.largestGroup(settings.getMobsToSpawn(category)));
        }
        return most;
    }

    private int largestGroup(final WeightedList<MobSpawnSettings.SpawnerData> list) {
        int most = 0;
        for (final Weighted<MobSpawnSettings.SpawnerData> entry : list.unwrap()) {
            final EntityType<?> type = entry.value().type();
            // Foxes and pandas are registered without a placement, but their own rules ask for a block below
            if (SpawnPlacements.getPlacementType(type) == SpawnPlacementTypes.NO_RESTRICTIONS && type != EntityTypes.FOX && type != EntityTypes.PANDA) {
                return Integer.MAX_VALUE;
            }
            most = Math.max(most, Math.min(1000, entry.value().count().maxInclusive()));
        }
        return most;
    }
}
