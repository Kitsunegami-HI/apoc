package dev.apoc.medical.drug;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * What a player lying on a surgery bed rides: nothing to see or touch, at the bed's head, facing as the bed does. Being
 * a ride, it is got off as any is, by sneaking or going down. It goes when nobody is on it any more (dead, or moved
 * elsewhere), or the bed is gone. How its rider lies is {@link Lying}'s. One down (a non-player with a body too) may be
 * laid on it by whoever carries them ({@link dev.apoc.medical.downed.Carry}); a non-player laid on it while down gets
 * off once up again ({@code Downed}). A non-player who is up lies on it awake, laid there by her owner or lying down on
 * it herself ({@link #lieDown}, lib 1.32.0 {@code MedicalApi#lieOnSurgeryBed}), until she gets off.
 *
 * <p>Saved with the chunk, so one laid on it (a companion held there) is saved and read back on it: vanilla saves riders
 * with their mount, and a mount that is not saved takes them with it. One read back with nobody on it (a player lying on
 * it is never saved with a chunk) goes on its first tick.
 */
public final class SurgeryBedSeat extends Entity {
    /** Where a player's middle is as they lie on a bed, over its floor: as on vanilla's. */
    private static final double HEIGHT = 0.6875;

    public SurgeryBedSeat(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** {@code player} lies down (or is laid) on the bed whose head is at {@code head}; false if someone else lies there, or it will not take them. */
    public static boolean lie(net.minecraft.world.entity.LivingEntity player, BlockPos head, Direction facing) {
        for (SurgeryBedSeat seat : player.level().getEntitiesOfClass(SurgeryBedSeat.class, new AABB(head))) {
            if (seat.isVehicle()) return seat.hasPassenger(player);
        }
        SurgeryBedSeat seat = new SurgeryBedSeat(MedicalItems.SURGERY_BED_SEAT.get(), player.level());
        seat.moveTo(head.getX() + 0.5, head.getY() + HEIGHT, head.getZ() + 0.5, facing.toYRot(), 0);
        if (!player.level().addFreshEntity(seat)) return false;
        if (player.startRiding(seat, true)) return true;
        seat.discard();
        return false;
    }

    /**
     * {@code entity}, a non-player with a body who is up, lies down on the surgery bed at {@code pos} (either half) by herself,
     * awake (lib 1.32.0 {@code MedicalApi#lieOnSurgeryBed}): within reach of it, nobody on it, she riding nothing and not
     * asleep. Whether she lies there. Server side.
     */
    public static boolean lieDown(net.minecraft.world.entity.LivingEntity entity, BlockPos pos) {
        if (entity instanceof Player || entity.level().isClientSide() || !entity.isAlive() || !dev.apoc.medical.body.Bodies.has(entity)
                || dev.apoc.medical.downed.Downed.is(entity) || dev.apoc.medical.downed.Downed.out(entity) || entity.isPassenger() || entity.isSleeping()) return false;
        BlockPos head = SurgeryBedBlock.headOf(entity.level(), pos);
        if (head == null || occupied(entity.level(), head)
                || entity.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos)) > dev.apoc.medical.downed.Carry.BED_REACH * dev.apoc.medical.downed.Carry.BED_REACH) return false;
        if (entity instanceof net.minecraft.world.entity.Mob mob) mob.getNavigation().stop();
        Direction facing = SurgeryBedBlock.facing(entity.level(), head);
        // Where she will lie first: the seat goes at once with nobody near it.
        entity.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        entity.resetFallDistance();
        entity.moveTo(head.getX() + 0.5, head.getY() + HEIGHT, head.getZ() + 0.5, facing.toYRot(), entity.getXRot());
        entity.setYBodyRot(facing.toYRot());
        entity.setYHeadRot(facing.toYRot());
        return lie(entity, head, facing);
    }

    /** Whether someone lies on the bed whose head is at {@code head}. */
    public static boolean occupied(Level level, BlockPos head) {
        for (SurgeryBedSeat seat : level.getEntitiesOfClass(SurgeryBedSeat.class, new AABB(head))) if (seat.isVehicle()) return true;
        return false;
    }

    /** The one {@code player} lies on, if any. Either side. */
    public static @Nullable SurgeryBedSeat of(Entity player) {
        return player.getVehicle() instanceof SurgeryBedSeat seat ? seat : null;
    }

    /** From the bed's foot to its head. */
    public Direction facing() {
        return Direction.fromYRot(getYRot());
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        Entity rider = getFirstPassenger();
        // Moved off it, perhaps, by something that does not trouble to get them off first.
        boolean there = rider != null && rider.isAlive() && rider.distanceToSqr(this) < 1;
        if (!there || !blockPosition().equals(SurgeryBedBlock.headOf(level(), blockPosition()))) discard();
    }

    @Override
    protected void positionRider(Entity rider, MoveFunction move) {
        move.accept(rider, getX(), getY(), getZ());
    }

    /** Rides lying, so not with its legs folded. */
    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
