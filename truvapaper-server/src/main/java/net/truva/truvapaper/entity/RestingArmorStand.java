package net.truva.truvapaper.entity;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.truva.truvapaper.collision.InsideAir;
import net.truva.truvapaper.collision.RestingCollision;
import net.truva.truvapaper.util.Verify;

/**
 * Remembers what an armor stand looked like after a tick that changed nothing. While the stand and the blocks around it
 * stay exactly the same, the next tick would change nothing either and most of it can be skipped.
 */
public final class RestingArmorStand {

    /** -Dtruvapaper.restingArmorStand=false turns the fast path off. */
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("truvapaper.restingArmorStand", "true"));
    /** -Dtruvapaper.restingArmorStand.verify=true always runs the full tick and reports any change it makes. */
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.restingArmorStand.verify") ? new Verify("resting armor stand") : null;
    /** A full tick still runs this often, as a safety net. */
    public static final int FULL_TICK_INTERVAL = 20;

    private static final int MAX_FLOOR = 4;
    private static final ClassValue<Boolean> REACTS_TO_STEP = new ClassValue<>() {
        @Override
        protected Boolean computeValue(final Class<?> type) {
            for (Class<?> clazz = type; clazz != Block.class; clazz = clazz.getSuperclass()) {
                try {
                    clazz.getDeclaredMethod("stepOn", Level.class, BlockPos.class, BlockState.class, Entity.class);
                    return Boolean.TRUE;
                } catch (final NoSuchMethodException ignored) {
                    // look at the parent
                }
            }
            return Boolean.FALSE;
        }
    };

    private boolean resting;
    private boolean disturbed;
    private Vec3 position = Vec3.ZERO;
    private Vec3 movement = Vec3.ZERO;
    private AABB box;
    private float yRot;
    private float xRot;
    private boolean onGround;
    private double fallDistance;
    private int fireTicks;
    private final BlockState[] floor = new BlockState[MAX_FLOOR];
    private int floorSize;
    private Optional<BlockPos> support = Optional.empty();

    /** Something that can influence physics was changed from outside. */
    public void disturb() {
        this.resting = false;
        this.disturbed = true;
    }

    public boolean isDisturbed() {
        return this.disturbed;
    }

    /** Call before a full tick. */
    public void capture(final Entity entity) {
        this.resting = false;
        this.disturbed = false;
        this.position = entity.position();
        this.movement = entity.getDeltaMovement();
        this.box = entity.getBoundingBox();
        this.yRot = entity.getYRot();
        this.xRot = entity.getXRot();
        this.onGround = entity.onGround();
        this.fallDistance = entity.fallDistance;
        this.fireTicks = entity.getRemainingFireTicks();
    }

    /** Call after a full tick. {@code falls} is true when gravity works on the entity. */
    public void settle(final Entity entity, final boolean falls) {
        this.settle(entity, falls, this.movement.y);
    }

    /** {@code speed} is the vertical speed with which the entity hits the floor in every tick. */
    public void settle(final Entity entity, final boolean falls, final double speed) {
        this.floorSize = 0;
        if (this.disturbed || !this.sameEntity(entity)) {
            return;
        }
        if (!this.onlyAir(entity)) {
            return; // speed in water is not the speed after the water is gone
        }
        if (falls) {
            if (this.movement.x != 0.0 || this.movement.z != 0.0
                || !RestingCollision.isBlockedByFloor(entity, this.box, speed) || !this.scanFloor(entity.level(), true)) {
                return;
            }
            // Moved away and back between two ticks, the entity can still remember the block it stood on elsewhere
            final Optional<BlockPos> below = entity.level().findSupportingBlock(entity, new AABB(this.box.minX, this.box.minY - 1.0E-6, this.box.minZ, this.box.maxX, this.box.minY, this.box.maxZ));
            if (below.isEmpty() || !below.equals(entity.mainSupportingBlockPos)) {
                return;
            }
        } else if (this.onGround && !entity.noPhysics) {
            return; // would still step on the block below
        }
        this.support = entity.mainSupportingBlockPos;
        this.resting = true;
    }

    /** True when a full tick would change nothing. */
    public boolean isResting(final Entity entity) {
        return this.resting && this.sameEntity(entity)
            && (this.support == entity.mainSupportingBlockPos || this.support.equals(entity.mainSupportingBlockPos))
            && (this.floorSize == 0 || this.scanFloor(entity.level(), false))
            && this.onlyAir(entity);
    }

    private boolean onlyAir(final Entity entity) {
        return InsideAir.onlyAir((ServerLevel) entity.level(), this.box.minX, this.box.minY, this.box.minZ, this.box.maxX, this.box.maxY, this.box.maxZ);
    }

    public boolean sameEntity(final Entity entity) {
        return same(this.position, entity.position())
            && same(this.movement, entity.getDeltaMovement())
            && (this.box == entity.getBoundingBox() || this.box.equals(entity.getBoundingBox()))
            && this.yRot == entity.getYRot() && this.xRot == entity.getXRot()
            && this.onGround == entity.onGround()
            && this.fallDistance == entity.fallDistance
            && this.fireTicks == entity.getRemainingFireTicks();
    }

    /** For the verification message: before and after. */
    public String describe(final Entity entity) {
        return "disturbed=" + this.disturbed + " pos=" + this.position + "->" + entity.position() + " move=" + this.movement + "->" + entity.getDeltaMovement()
            + " box=" + this.box + "->" + entity.getBoundingBox() + " rot=" + this.yRot + "/" + this.xRot + "->" + entity.getYRot() + "/" + entity.getXRot()
            + " ground=" + this.onGround + "->" + entity.onGround() + " fall=" + this.fallDistance + "->" + entity.fallDistance + " fire=" + this.fireTicks + "->" + entity.getRemainingFireTicks();
    }

    private static boolean same(final Vec3 a, final Vec3 b) {
        return a == b || a.x == b.x && a.y == b.y && a.z == b.z;
    }

    private boolean scanFloor(final Level level, final boolean store) {
        final int y = Mth.floor(this.box.minY) - 1;
        final int x1 = Mth.floor(this.box.maxX);
        final int z1 = Mth.floor(this.box.maxZ);
        int i = 0;
        for (int x = Mth.floor(this.box.minX); x <= x1; ++x) {
            for (int z = Mth.floor(this.box.minZ); z <= z1; ++z) {
                final BlockState state = level.getBlockStateIfLoadedUnchecked(x, y, z);
                if (state == null || i == MAX_FLOOR) {
                    return false;
                }
                if (store) {
                    if (REACTS_TO_STEP.get(state.getBlock().getClass())) {
                        return false;
                    }
                    this.floor[i] = state;
                } else if (this.floor[i] != state) {
                    return false;
                }
                ++i;
            }
        }
        this.floorSize = i;
        return true;
    }
}
