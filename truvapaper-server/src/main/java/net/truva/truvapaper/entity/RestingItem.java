package net.truva.truvapaper.entity;

import ca.spottedleaf.moonrise.patches.collisions.CollisionUtil;
import ca.spottedleaf.moonrise.patches.collisions.block.CollisionBlockState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.truva.truvapaper.util.Verify;

/**
 * An item on the ground only moves every fourth tick. When it lies in air on top of full cubes, the searches for
 * collisions, fluids and touched blocks find nothing in the ticks between.
 */
public final class RestingItem {

    /** -Dtruvapaper.restingItem=false turns the fast path off. */
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("truvapaper.restingItem", "true"));
    /** -Dtruvapaper.restingItem.verify=true always runs the full tick and reports anything the searches find. */
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.restingItem.verify") ? new Verify("resting item") : null;

    private RestingItem() {}

    /** The blocks inside the box must already be known to be air. */
    public static boolean isFree(final Level level, final Entity entity, final AABB box) {
        final int y = Mth.floor(box.minY + CollisionUtil.COLLISION_EPSILON) - 1;
        final int x1 = Mth.floor(box.maxX);
        final int z1 = Mth.floor(box.maxZ);
        for (int x = Mth.floor(box.minX); x <= x1; ++x) {
            for (int z = Mth.floor(box.minZ); z <= z1; ++z) {
                // Fences and walls reach into the block above them
                final BlockState state = level.getBlockStateIfLoadedUnchecked(x, y, z);
                if (state == null || !state.isAir() && ((CollisionBlockState) state).moonrise$getConstantContextCollisionShape() != Shapes.block()) {
                    return false;
                }
            }
        }
        return !CollisionUtil.isCollidingWithBorder(level.getWorldBorder(), box)
            && !CollisionUtil.getEntityHardCollisions(level, entity, box, null, CollisionUtil.COLLISION_FLAG_CHECK_ONLY, null);
    }
}
