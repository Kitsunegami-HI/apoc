package dev.apoc.ark.tram;

import dev.apoc.ark.boat.Carrying;
import dev.apoc.ark.boat.Deck;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A place on a tram's benches: nothing to see, there as long as the tram is, and where the tram has it. */
public final class TramSeat extends Entity implements Deck.Seat {
    private static final EntityDataAccessor<Integer> TRAM = SynchedEntityData.defineId(TramSeat.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PLACE = SynchedEntityData.defineId(TramSeat.class, EntityDataSerializers.INT);
    /** How far who sits there can turn their head, in degrees. */
    private static final float NECK = 105, NECK_OF_OTHERS = 50;

    public TramSeat(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static TramSeat at(Tram tram, int place) {
        TramSeat seat = new TramSeat(TramLine.SEAT.get(), tram.level());
        seat.entityData.set(TRAM, tram.getId());
        seat.entityData.set(PLACE, place);
        seat.goTo(tram);
        tram.level().addFreshEntity(seat);
        return seat;
    }

    public @Nullable Tram tram() {
        return level().getEntity(entityData.get(TRAM)) instanceof Tram tram ? tram : null;
    }

    @Override
    public @Nullable Deck deck() {
        return tram();
    }

    int place() {
        return entityData.get(PLACE);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(TRAM, 0).define(PLACE, 0);
    }

    /** Where the tram has it now. */
    void goTo(Tram tram) {
        Vec3 at = tram.pose().out(TramShape.seat(place()));
        setPos(at.x, at.y, at.z);
        setYRot((float) tram.pose().yaw() + TramShape.turn(place()));
    }

    @Override
    public void tick() {
        Tram tram = tram();
        if (tram == null) {
            if (!level().isClientSide()) discard();
        } else if (level().isClientSide()) goTo(tram);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {}

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (player.isSecondaryUseActive() || isVehicle()) return InteractionResult.PASS;
        return level().isClientSide() || player.startRiding(this) ? InteractionResult.sidedSuccess(level().isClientSide()) : InteractionResult.PASS;
    }

    /** What the use key does here. */
    public Component use() {
        return Component.translatable("apoc_ark.boat.use.sit");
    }

    /** To the crosshair only. */
    @Override
    public boolean isPickable() {
        return level().isClientSide() && !isVehicle();
    }

    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        return true;
    }

    /** What is thrown or shot from here has the tram's own way on it. */
    @Override
    public Vec3 getKnownMovement() {
        return tram() instanceof Tram tram ? tram.way(TramShape.seat(place())) : Vec3.ZERO;
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        move.accept(passenger, getX(), getY() - 0.7, getZ());
        passenger.setYBodyRot(getYRot());
        float neck = passenger instanceof Player ? NECK : NECK_OF_OTHERS;
        float turned = Mth.wrapDegrees((passenger instanceof Player ? passenger.getYRot() : passenger.getYHeadRot()) - getYRot()), to = Mth.clamp(turned, -neck, neck);
        if (passenger instanceof Player) {
            passenger.yRotO += to - turned;
            passenger.setYRot(passenger.getYRot() + to - turned);
            passenger.setYHeadRot(passenger.getYRot());
        } else {
            passenger.setYRot(getYRot());
            passenger.setYHeadRot(getYRot() + to);
        }
    }

    /** A player gets up in the tram; anybody else, who does not find the door from there, on the platform, while it is open. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        if (!(tram() instanceof Tram tram)) return super.getDismountLocationForPassenger(passenger);
        Vec3 before = TramShape.before(place());
        if (passenger instanceof ServerPlayer player) Carrying.standing(player, tram, before, (float) (player.getYRot() - tram.pose().yaw()));
        else if (tram.open()) return tram.pose().out(TramShape.outside(tram.track().doors(), before));
        return tram.pose().out(before);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
