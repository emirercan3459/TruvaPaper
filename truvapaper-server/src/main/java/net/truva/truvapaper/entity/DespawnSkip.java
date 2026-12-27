package net.truva.truvapaper.entity;

import io.papermc.paper.configuration.WorldConfiguration;
import io.papermc.paper.configuration.type.DespawnRange;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.Mob;
import net.truva.truvapaper.util.Verify;

/**
 * Every mob searches the nearest of all players every tick, only to find out that somebody is near enough to keep it.
 * If the player found last time is still so near that nobody nearer could change the answer, the search is not needed.
 */
public final class DespawnSkip {

    /** -Dtruvapaper.despawnSkip=false turns this off. */
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("truvapaper.despawnSkip", "true"));
    /** -Dtruvapaper.despawnSkip.verify=true searches anyway and compares. */
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.despawnSkip.verify") ? new Verify("despawn skip") : null;

    private DespawnSkip() {}

    /** @return true if the nearest player is certainly inside both despawn ranges */
    public static boolean staysNear(final Mob mob, final Entity player) {
        if (player.level() != mob.level() || !EntitySelector.PLAYER_AFFECTS_SPAWNING.test(player)) {
            return false;
        }
        // The nearest player is at most this far away, in an unknown direction. For both shapes the worst directions are
        // straight sideways and straight up. The factor covers rounding.
        final double distanceSquared = player.distanceToSqr(mob.getX(), mob.getY(), mob.getZ()) * (1.0 + 1.0E-9);
        final WorldConfiguration.Entities.Spawning config = mob.level().paperConfig().entities.spawning;
        final WorldConfiguration.Entities.Spawning.DespawnRangePair ranges = config.despawnRanges.get(mob.getType().getCategory());
        final boolean near = inside(ranges.soft(), config.despawnRangeShape, distanceSquared) && inside(ranges.hard(), config.despawnRangeShape, distanceSquared);
        if (near && VERIFY != null) {
            final Entity nearest = mob.level().findNearbyPlayer(mob, -1.0, EntitySelector.PLAYER_AFFECTS_SPAWNING);
            VERIFY.check(nearest != null && !despawns(ranges.soft(), config.despawnRangeShape, mob, nearest)
                && !despawns(ranges.hard(), config.despawnRangeShape, mob, nearest), mob);
        }
        return near;
    }

    private static boolean inside(final DespawnRange range, final DespawnRange.Shape shape, final double distanceSquared) {
        return !range.shouldDespawn(shape, distanceSquared, 0.0, 0.0, 0.0)
            && !range.shouldDespawn(shape, 0.0, distanceSquared, 0.0, Math.sqrt(distanceSquared));
    }

    private static boolean despawns(final DespawnRange range, final DespawnRange.Shape shape, final Mob mob, final Entity player) {
        final double dy = Math.abs(player.getY() - mob.getY());
        return range.shouldDespawn(shape, Mth.square(player.getX() - mob.getX()), dy * dy, Mth.square(player.getZ() - mob.getZ()), dy);
    }
}
