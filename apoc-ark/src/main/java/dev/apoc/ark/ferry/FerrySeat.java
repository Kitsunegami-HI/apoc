package dev.apoc.ark.ferry;

import dev.apoc.ark.ApocArk;
import dev.apoc.fx.CameraShots;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;

/**
 * Where someone sits in a ferry as it takes off, or stands once the benches are full: nothing to see, and gone as soon
 * as they leave it, or the ferry is. On clients it goes with the ferry, and so do they; on the server both stay where the ferry stood, but
 * nothing there hurts them.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class FerrySeat extends Entity {
    private static final EntityDataAccessor<Integer> FERRY = SynchedEntityData.defineId(FerrySeat.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> BENCH = SynchedEntityData.defineId(FerrySeat.class, EntityDataSerializers.BOOLEAN);
    /** How far someone on it can turn their head, in degrees. */
    private static final float NECK = 50;

    /**
     * A place in the ferry, in blocks from the middle of the pad.
     *
     * @param left  to its left
     * @param ahead towards its nose
     * @param turn  which way one faces there, in degrees clockwise from the way the ferry does
     * @param bench whether one sits
     */
    private record Place(double left, double ahead, float turn, boolean bench) {
        /** Where one's feet are, or would be if one stood; the benches are 23 pixels up, and one sinks in a little. */
        double up() {
            return bench ? 23 / 16.0 - 0.7 : 1;
        }
    }

    /** The benches, the left one first, from its middle; then the floor, along the doors. */
    private static final List<Place> PLACES = List.of(
            new Place(1.1, -0.625, 90, true), new Place(1.1, -1.375, 90, true), new Place(1.1, 0.125, 90, true),
            new Place(-1.1, -0.625, -90, true), new Place(-1.1, -1.375, -90, true), new Place(-1.1, 0.125, -90, true),
            new Place(1, 1.1, 90, false), new Place(-1, 1.1, -90, false), new Place(1, 1.7, 90, false), new Place(-1, 1.7, -90, false));

    public FerrySeat(EntityType<? extends FerrySeat> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** Puts {@code passenger}, the {@code index}th of them, in their place in {@code ferry}. */
    static void seat(Ferry ferry, Entity passenger, int index) {
        Place place = PLACES.get(index % PLACES.size());
        Direction facing = ferry.getDirection();
        Vec3 left = Vec3.atLowerCornerOf(facing.getCounterClockWise().getNormal()), ahead = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 at = ferry.position().add(left.scale(place.left())).add(ahead.scale(place.ahead())).add(0, place.up(), 0);
        FerrySeat seat = new FerrySeat(Ferries.SEAT.get(), ferry.level());
        seat.entityData.set(FERRY, ferry.getId());
        seat.entityData.set(BENCH, place.bench());
        seat.moveTo(at.x, at.y, at.z, ferry.getYRot() + place.turn(), 0);
        ferry.level().addFreshEntity(seat);
        passenger.setYRot(seat.getYRot());
        passenger.setYHeadRot(seat.getYRot());
        passenger.startRiding(seat, true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(FERRY, 0).define(BENCH, true);
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            if (getPassengers().isEmpty() || !(level().getEntity(entityData.get(FERRY)) instanceof Ferry)) discard();
            // Nobody has the controls in it, and vanilla gets a crouching rider off on their next tick: one who crouched
            // as they sat, or whose client says they crouch (toggled on, that outlasts the locked controls). It ticks
            // before them.
            else getPassengers().forEach(p -> p.setShiftKeyDown(false));
            return;
        }
        if (home == null) home = position();
        if (level().getEntity(entityData.get(FERRY)) instanceof Ferry ferry) setPos(home.add(ferry.position().subtract(ferry.pad())));
    }

    /** On a client: where the server has it. */
    private Vec3 home;

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {}

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        move.accept(passenger, getX(), getY(), getZ());
        passenger.setYBodyRot(getYRot());
        float turned = Mth.wrapDegrees(passenger.getYRot() - getYRot()), back = Mth.clamp(turned, -NECK, NECK) - turned;
        passenger.yRotO += back;
        passenger.setYRot(passenger.getYRot() + back);
        passenger.setYHeadRot(passenger.getYRot());
    }

    /** Whether it is in {@code ferry}. */
    boolean in(Ferry ferry) {
        return entityData.get(FERRY) == ferry.getId();
    }

    /** Whoever leaves it has seen enough. */
    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (passenger instanceof ServerPlayer player) CameraShots.stop(player);
    }

    @SubscribeEvent
    static void hurts(EntityInvulnerabilityCheckEvent event) {
        if (event.getEntity().getVehicle() instanceof FerrySeat && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) event.setInvulnerable(true);
    }

    @Override
    public boolean shouldRiderSit() {
        return entityData.get(BENCH);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
