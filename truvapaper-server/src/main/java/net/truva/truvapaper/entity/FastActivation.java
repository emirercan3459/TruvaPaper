package net.truva.truvapaper.entity;

import ca.spottedleaf.moonrise.common.PlatformHooks;
import ca.spottedleaf.moonrise.patches.chunk_system.level.ChunkSystemLevel;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.truva.truvapaper.util.Verify;
import org.dreeam.leaf.config.modules.opt.DynamicActivationofBrain;

/**
 * Activation range with the loops swapped: the original collects all entities around every single player, so players that
 * stand together collect the same entities again and again. Here every entity is visited once and compared with the players.
 */
public final class FastActivation {

    /** -Dtruvapaper.fastActivation=false turns the fast path off. */
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("truvapaper.fastActivation", "true"));
    /** -Dtruvapaper.fastActivation.verify=true also runs the original code and compares every entity. */
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.fastActivation.verify") ? new Verify("fast activation") : null;

    private static final AABB EVERYWHERE = new AABB(Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY,
        Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);

    private FastActivation() {}

    /** @param ranges blocks by ActivationType ordinal; returns the check to run after the original code in verify mode */
    public static Runnable activate(final Level world, final int maxRange, final int[] ranges) {
        final long currentTick = MinecraftServer.currentTick;
        final int height = world.getHeight();
        final var players = world.players();
        final double[] minX = new double[players.size()], minY = new double[minX.length], minZ = new double[minX.length];
        final double[] maxX = new double[minX.length], maxY = new double[minX.length], maxZ = new double[minX.length];
        final Player[] active = new Player[minX.length];
        final LongOpenHashSet chunks = new LongOpenHashSet();
        final ObjectArrayList<Entity> entities = new ObjectArrayList<>(256);
        int count = 0;
        for (final Player player : players) {
            player.activatedTick = currentTick;
            if (world.spigotConfig.ignoreSpectatorActivation && player.isSpectator() || !world.purpurConfig.idleTimeoutTickNearbyEntities && player.isAfk()) {
                continue;
            }
            final AABB box = player.getBoundingBox();
            minX[count] = box.minX;
            minY[count] = box.minY - height;
            minZ[count] = box.minZ;
            maxX[count] = box.maxX;
            maxY[count] = box.maxY + height;
            maxZ[count] = box.maxZ;
            active[count++] = player;
            ((ChunkSystemLevel) world).moonrise$getEntityLookup().leaf$getEntities(box.inflate(maxRange, height, maxRange), chunks, entities);
        }
        if (count != 0) {
            // Dragon parts are not part of the chunk lists
            PlatformHooks.get().addToGetEntities(world, null, EVERYWHERE, null, entities);
        }

        final boolean tickMarkers = world.paperConfig().entities.markers.tick;
        final boolean dab = DynamicActivationofBrain.enabled;
        final boolean dontEnableIfInWater = DynamicActivationofBrain.dontEnableIfInWater;
        final double startSq = DynamicActivationofBrain.startDistanceSquared;
        final double scale = Math.pow(2.0, -DynamicActivationofBrain.activationDistanceMod);
        final int maxPriority = DynamicActivationofBrain.maximumActivationPrio;
        final int size = entities.size();
        final long[] ticks = VERIFY == null ? null : new long[size];
        final int[] priorities = VERIFY == null ? null : new int[size];
        for (int i = 0; i < size; ++i) {
            final Entity entity = entities.get(i);
            long activatedTick = entity.activatedTick;
            int priority = entity.activatedPriority;
            if (tickMarkers || !(entity instanceof Marker)) {
                final AABB box = entity.getBoundingBox();
                final int range = ranges[entity.activationType.ordinal()];
                final boolean byDistance = dab && entity.getType().dabEnabled
                    && (!dontEnableIfInWater || !entity.isInWater() || entity.is(EntityTypeTags.CAN_BREATHE_UNDER_WATER));
                double nearest = Double.MAX_VALUE;
                boolean found = false;
                for (int p = 0; p < count; ++p) {
                    if (!(minX[p] - maxRange < box.maxX && maxX[p] + maxRange > box.minX && minZ[p] - maxRange < box.maxZ && maxZ[p] + maxRange > box.minZ
                        && minY[p] < box.maxY && maxY[p] > box.minY)) {
                        continue;
                    }
                    found = true;
                    if (activatedTick < currentTick && (entity.defaultActivationState
                        || minX[p] - range < box.maxX && maxX[p] + range > box.minX && minZ[p] - range < box.maxZ && maxZ[p] + range > box.minZ)) {
                        activatedTick = currentTick;
                    }
                    if (byDistance) {
                        nearest = Math.min(nearest, active[p].distanceToSqr(entity));
                    } else if (activatedTick >= currentTick) {
                        break; // other players cannot change anything
                    }
                }
                if (found) {
                    final int distance = byDistance ? (int) nearest : 0;
                    priority = byDistance && distance > startSq ? Math.min(maxPriority, Math.max((int) (distance * scale), 1)) : 1;
                }
            }
            if (VERIFY == null) {
                entity.activatedTick = activatedTick;
                entity.activatedPriority = priority;
            } else {
                ticks[i] = activatedTick;
                priorities[i] = priority;
            }
        }
        return VERIFY == null ? null : () -> {
            for (int i = 0; i < size; ++i) {
                final Entity entity = entities.get(i);
                VERIFY.check(entity.activatedTick == ticks[i] && entity.activatedPriority == priorities[i], entity);
            }
        };
    }
}
