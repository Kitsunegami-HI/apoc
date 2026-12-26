package dev.apoc.meme;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** One ephemeral, non-sleeping ride per soak. Only the batch survives unloading. */
@EventBusSubscriber(modid = ApocMeme.MODID)
public final class BathSeat extends Entity {
    private final Soak soak = new Soak();
    private int sample = -1;
    private Tub tub;
    private Pose previous;

    public BathSeat(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static boolean enter(Player player, Tub tub) {
        if (player.isPassenger() || !player.isAlive() || player.isSleeping() || player.getForcedPose() != null
                || tub.amount() == 0 || tub.isRemoved()) return false;
        Level level = player.level();
        BlockPos head = tub.getBlockPos();
        if (!level.getEntitiesOfClass(BathSeat.class, new AABB(head), Entity::isVehicle).isEmpty()) return false;
        if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(head),
                e -> e.isAlive() && e.getSleepingPos().filter(head::equals).isPresent()).isEmpty()) return false;
        if (player.isVehicle()) return tub.guest.enter(player, head);
        BathSeat seat = new BathSeat(ApocMeme.SEAT.get(), level);
        seat.tub = tub;
        Direction facing = tub.getBlockState().getValue(TubBlock.FACING);
        seat.moveTo(head.getX() + .5 + .12 * facing.getStepX(), head.getY() + .525,
                head.getZ() + .5 + .12 * facing.getStepZ(), facing.toYRot(), 0);
        if (!level.addFreshEntity(seat)) return false;
        if (player.startRiding(seat, true)) {
            seat.positionRider(player);
            return true;
        }
        seat.discard();
        return false;
    }

    static void empty(Tub tub) {
        if (tub.getLevel() == null) return;
        tub.guest.empty(tub.getBlockPos());
        for (BathSeat seat : tub.getLevel().getEntitiesOfClass(BathSeat.class, new AABB(tub.getBlockPos()))) {
            if (seat.tub == tub) {
                seat.ejectPassengers();
                seat.discard();
            }
        }
    }

    boolean needsSample() {
        return sample < 0 && tub != null && !tub.ready() && !tub.isRemoved();
    }

    void sample(int rgb) {
        if (needsSample() && rgb >= 0 && rgb <= 0xFFFFFF) sample = rgb;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (!(getFirstPassenger() instanceof Player rider) || !rider.isAlive() || tub == null
                || tub.isRemoved() || tub.amount() == 0 || rider.getForcedPose() != Pose.SLEEPING) {
            ejectPassengers();
            discard();
            return;
        }
        if (soak.tick(rider) && !tub.ready() && sample >= 0) {
            tub.infuse(rider.getGameProfile().getName(), sample);
        }
    }

    public Direction facing() { return Direction.fromYRot(getYRot()); }

    @Override
    protected void positionRider(Entity rider, MoveFunction move) {
        move.accept(rider, getX(), getY(), getZ());
    }

    @Override
    protected void addPassenger(Entity entity) {
        super.addPassenger(entity);
        if (entity instanceof Player player) {
            previous = player.getForcedPose();
            player.setForcedPose(Pose.SLEEPING);
            player.setPose(Pose.SLEEPING);
        }
    }

    @Override
    protected void removePassenger(Entity entity) {
        super.removePassenger(entity);
        sample = -1;
        if (entity instanceof Player player) soak.leave(player);
        if (entity instanceof Player player && player.getForcedPose() == Pose.SLEEPING) {
            player.setForcedPose(previous);
            player.setPose(previous == null ? Pose.STANDING : previous);
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        Direction d = facing();
        for (Direction side : List.of(d.getClockWise(), d.getCounterClockWise(), d)) {
            BlockPos exit = blockPosition().relative(side);
            Vec3 point = Vec3.atBottomCenterOf(exit);
            if (level().getBlockState(exit.below()).isFaceSturdy(level(), exit.below(), Direction.UP)
                    && level().noCollision(passenger, passenger.getDimensions(Pose.STANDING).makeBoundingBox(point))) return point;
        }
        return Vec3.atBottomCenterOf(blockPosition()).add(0, .75, 0);
    }

    @SubscribeEvent
    static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().getVehicle() instanceof BathSeat) event.getEntity().stopRiding();
    }

    @Override public boolean shouldRiderSit() { return false; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
