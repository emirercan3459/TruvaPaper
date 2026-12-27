package net.truva.truvapaper.collision;

import ca.spottedleaf.moonrise.patches.collisions.block.CollisionBlockState;
import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.slf4j.Logger;

/**
 * Gravity pushes an entity that stands still into the floor every tick. When its feet are exactly on top of a full
 * cube the result of that collision is always "no movement", so the entity query, the block scan and all of their
 * temporary objects can be skipped.
 */
public final class RestingCollision {

    /** -Dtruvapaper.restingCollision=false turns the fast path off. */
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("truvapaper.restingCollision", "true"));
    /** -Dtruvapaper.restingCollision.verify=true always runs the original code and reports any different result. */
    public static final boolean VERIFY = Boolean.getBoolean("truvapaper.restingCollision.verify");

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LongAdder CHECKED = new LongAdder();
    private static final LongAdder MISMATCHED = new LongAdder();

    static {
        if (VERIFY) {
            // The logging system is already closed in shutdown hooks, write to the raw stream
            Runtime.getRuntime().addShutdownHook(new Thread(() ->
                new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true).println("[TruvaPaper] resting collision verify: checked=" + CHECKED.sum() + " mismatched=" + MISMATCHED.sum())));
        }
    }

    private RestingCollision() {}

    /** Only valid for movement with x == 0, z == 0 and y != 0. */
    public static boolean isBlockedByFloor(final Entity entity, final AABB box, final double movementY) {
        if (!(movementY < 0.0)) {
            return false;
        }
        final double feet = box.minY;
        final int feetY = Mth.floor(feet);
        // Minecarts use their own block shapes
        if (feet != (double) feetY || entity instanceof AbstractMinecart) {
            return false;
        }
        // The block below the centre of the box always overlaps the box, it is enough to stop the fall
        final BlockState floor = entity.level().getBlockStateIfLoadedUnchecked(
            Mth.floor((box.minX + box.maxX) * 0.5), feetY - 1, Mth.floor((box.minZ + box.maxZ) * 0.5)
        );
        return floor != null && ((CollisionBlockState) floor).moonrise$getConstantContextCollisionShape() == Shapes.block();
    }

    public static void verify(final Entity entity, final Vec3 movement, final Vec3 original) {
        CHECKED.increment();
        if (original.x != 0.0 || original.y != 0.0 || original.z != 0.0) {
            MISMATCHED.increment();
            LOGGER.error("Resting collision mismatch: {} movement={} original={}", entity, movement, original);
        }
    }
}
