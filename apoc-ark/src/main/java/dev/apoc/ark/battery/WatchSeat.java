package dev.apoc.ark.battery;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkStyleBlocks;
import dev.apoc.ark.block.SuiteDetail;
import dev.apoc.ark.block.BathFitting;
import dev.apoc.ark.block.HomeBlock;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.lib.event.PlayerActionEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A temporary pivot under an occupied seat. A passenger remains a player with both hands and free look. */
public final class WatchSeat extends Entity {
    private static final EntityDataAccessor<Boolean> GUN = SynchedEntityData.defineId(WatchSeat.class, EntityDataSerializers.BOOLEAN);

    public WatchSeat(EntityType<? extends WatchSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public static boolean sit(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        var state = level.getBlockState(pos);
        // A bath seat is anchored to the pool bed, one block below the vanilla water source.
        if (state.is(net.minecraft.world.level.block.Blocks.WATER)) {
            state = level.getBlockState(pos.below());
            if (!BathFitting.seat(state) || state.getValue(BathFitting.CELL) > BathFitting.HOT) return false;
        }
        boolean gun = state.is(Machinery.MAIN_GUN.get());
        boolean bench = SuiteDetail.bench(state) || BathFitting.seat(state) || HomeBlock.seat(state);
        if ((!gun && !bench && !state.is(ArkStyleBlocks.BRIDGE_CHAIR.get())) || player.isPassenger() || !player.isAlive()
                || player.isSpectator() || !pos.getCenter().closerThan(player.position(), gun ? 2.65 : 4.5)
                || level.players().stream().anyMatch(p -> p.getVehicle() instanceof WatchSeat s && s.blockPosition().equals(pos))) return false;
        Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
        if (gun) {
            Vec3 delta = player.position().subtract(pos.getCenter());
            if (!level.dimension().equals(ArkDimension.key()) || Math.abs(delta.dot(Vec3.atLowerCornerOf(facing.getClockWise().getNormal()))) > 1.35
                    || delta.y < -.7 || delta.y > 1 || delta.dot(Vec3.atLowerCornerOf(facing.getNormal())) > .9) return false;
        }
        if (!PlayerActionEvent.allowed(player, ApocArk.id(gun ? "man_main_gun" : bench ? "sit_in_foyer" : "sit_at_console"))) return false;
        WatchSeat seat = new WatchSeat(Machinery.SEAT.get(), level);
        seat.entityData.set(GUN, gun);
        seat.moveTo(pos.getX() + .5, pos.getY() + (gun ? .89 : HomeBlock.seatHeight(state)), pos.getZ() + .5, facing.toYRot(), 0);
        if (!level.addFreshEntity(seat)) return false;
        if (!player.startRiding(seat)) {
            seat.discard();
            return false;
        }
        player.setYRot(facing.toYRot());
        player.setYHeadRot(facing.toYRot());
        player.setXRot(gun ? 70 : bench ? 0 : 29);
        player.connection.teleport(player.getX(), player.getY(), player.getZ(), facing.toYRot(), player.getXRot());
        return true;
    }

    public boolean gun() {
        return entityData.get(GUN);
    }

    public boolean valid() {
        BlockState state = level().getBlockState(blockPosition());
        if (!gun() && state.is(net.minecraft.world.level.block.Blocks.WATER)) {
            var floor = level().getBlockState(blockPosition().below());
            return BathFitting.seat(floor) && floor.getValue(BathFitting.CELL) <= BathFitting.HOT;
        }
        return gun() ? state.is(Machinery.MAIN_GUN.get()) : state.is(ArkStyleBlocks.BRIDGE_CHAIR.get()) || SuiteDetail.bench(state) || BathFitting.seat(state) || HomeBlock.seat(state);
    }

    @Override
    public void tick() {
        if (level().isClientSide) return;
        if (!(getFirstPassenger() instanceof Player player) || !player.isAlive() || player.isSpectator() || !valid()) {
            ejectPassengers();
            discard();
        }
    }

    @Override
    protected void positionRider(Entity rider, MoveFunction move) {
        move.accept(rider, getX(), getY() - .52, getZ());
        rider.setYBodyRot(getYRot());
    }

    @Override
    public boolean shouldRiderSit() {
        return true;
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity rider) {
        Direction front = Direction.fromYRot(getYRot());
        for (Direction direction : new Direction[]{front.getOpposite(), front.getClockWise(), front.getCounterClockWise(), front}) {
            BlockPos next = blockPosition().relative(direction);
            double y = level().getBlockState(next).getCollisionShape(level(), next).max(Direction.Axis.Y);
            if (!Double.isFinite(y)) {
                if (!level().getBlockState(next.below()).isFaceSturdy(level(), next.below(), Direction.UP)) continue;
                y = 0;
            }
            if (y > .55) continue;
            Vec3 at = Vec3.atBottomCenterOf(next).add(0, y, 0);
            if (level().noCollision(rider, rider.getDimensions(rider.getPose()).makeBoundingBox(at))) return at;
        }
        return Vec3.atBottomCenterOf(blockPosition().above());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        data.define(GUN, false);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
