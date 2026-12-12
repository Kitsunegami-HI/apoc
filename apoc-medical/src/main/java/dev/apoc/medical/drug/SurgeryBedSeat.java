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
 * elsewhere), or the bed is gone. How its rider lies is {@link Lying}'s.
 */
public final class SurgeryBedSeat extends Entity {
    /** Where a player's middle is as they lie on a bed, over its floor: as on vanilla's. */
    private static final double HEIGHT = 0.6875;

    public SurgeryBedSeat(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** {@code player} lies down on the bed whose head is at {@code head}; false if someone else lies there. */
    static boolean lie(ServerPlayer player, BlockPos head, Direction facing) {
        for (SurgeryBedSeat seat : player.level().getEntitiesOfClass(SurgeryBedSeat.class, new AABB(head))) {
            if (seat.isVehicle()) return seat.hasPassenger(player);
        }
        SurgeryBedSeat seat = new SurgeryBedSeat(MedicalItems.SURGERY_BED_SEAT.get(), player.level());
        seat.moveTo(head.getX() + 0.5, head.getY() + HEIGHT, head.getZ() + 0.5, facing.toYRot(), 0);
        player.level().addFreshEntity(seat);
        if (!player.startRiding(seat, true)) seat.discard();
        return true;
    }

    /** The one {@code player} lies on, if any. Either side. */
    public static @Nullable SurgeryBedSeat of(Player player) {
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
        if (!there || !(level().getBlockState(blockPosition()).getBlock() instanceof SurgeryBedBlock)) discard();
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
