package dev.apoc.ark.boat;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A place to sit on a boat, the helm's among them: nothing to see, there as long as the boat is, and where the boat has it.
 * Each is a vehicle of its own, or those on one boat could not hit each other, and one who logs out would take the boat along.
 */
public final class BoatSeat extends Entity implements Deck.Seat {
    private static final EntityDataAccessor<Integer> BOAT = SynchedEntityData.defineId(BoatSeat.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PLACE = SynchedEntityData.defineId(BoatSeat.class, EntityDataSerializers.INT);

    public BoatSeat(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static BoatSeat at(CabinBoat boat, BoatShape.Place place) {
        BoatSeat seat = new BoatSeat(Boats.SEAT.get(), boat.level());
        seat.entityData.set(BOAT, boat.getId());
        seat.entityData.set(PLACE, place.ordinal());
        seat.goTo(boat);
        boat.level().addFreshEntity(seat);
        return seat;
    }

    @Nullable CabinBoat boat() {
        return level().getEntity(entityData.get(BOAT)) instanceof CabinBoat boat ? boat : null;
    }

    @Override
    public @Nullable Deck deck() {
        return boat();
    }

    public BoatShape.Place place() {
        return BoatShape.Place.values()[entityData.get(PLACE)];
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(BOAT, 0).define(PLACE, 0);
    }

    /** The server's, as the boat has moved. */
    void follow() {
        CabinBoat boat = boat();
        if (boat != null && boat.now != boat.prev) goTo(boat);
    }

    private void goTo(CabinBoat boat) {
        Vec3 at = boat.now.out(place().seat);
        setPos(at.x, at.y, at.z);
        setYRot((float) boat.now.yaw() + place().turn);
    }

    @Override
    public void tick() {
        CabinBoat boat = boat();
        if (boat == null) {
            if (!level().isClientSide()) discard();
        } else if (level().isClientSide()) goTo(boat);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {}

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (player.isSecondaryUseActive() || isVehicle()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer carrier && boat() instanceof CabinBoat boat) {
            if (boat.sinking() && Aboard.boat(player) != boat) return InteractionResult.PASS;
            if (carries(player) instanceof LivingEntity carried) {
                Fittings.lay(boat, carrier, carried, place());
                return InteractionResult.CONSUME;
            }
            if (Fittings.lies(boat, place())) return InteractionResult.PASS;
        }
        return level().isClientSide() || player.startRiding(this) ? InteractionResult.sidedSuccess(level().isClientSide()) : InteractionResult.PASS;
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        if (place() == BoatShape.Place.HELM && passenger instanceof ServerPlayer player && boat() instanceof CabinBoat boat) player.displayClientMessage(boat.state(), true);
    }

    /** Whom {@code player} has on their shoulder, whoever put them there, if this is where one lays them; null if nobody. */
    private @Nullable LivingEntity carries(Player player) {
        return place().onBench() && player.getFirstPassenger() instanceof LivingEntity carried ? carried : null;
    }

    /** What the use key does here. */
    public Component use(Player player) {
        return Component.translatable("apoc_ark.boat.use." + (!place().onBench() ? "helm" : carries(player) != null ? "lay" : "sit"));
    }

    /** To the crosshair only: whatever flies goes by it, TaCZ's bullets too, which ask this on the server. */
    @Override
    public boolean isPickable() {
        return level().isClientSide() && !isVehicle();
    }

    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        return true;
    }

    /** What is thrown or shot from here has the boat's own way on it, as from any vehicle. */
    @Override
    public Vec3 getKnownMovement() {
        return boat() instanceof CabinBoat boat ? boat.pace(place().seat) : Vec3.ZERO;
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        move.accept(passenger, getX(), getY() - 0.6, getZ());
        if (level().isClientSide() && boat() instanceof CabinBoat boat) {
            // The view goes round with the boat.
            float by = (float) (boat.now.yaw() - boat.prev.yaw());
            passenger.setYRot(passenger.getYRot() + by);
            passenger.setYHeadRot(passenger.getYHeadRot() + by);
        }
        passenger.setYBodyRot(getYRot());
    }

    /** Beside it, on the boat: said of the boat, or whoever gets up would be set down where only the server has it. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        if (!(boat() instanceof CabinBoat boat)) return super.getDismountLocationForPassenger(passenger);
        Vec3 beside = place().beside;
        if (passenger instanceof ServerPlayer player) Carrying.aboard(player, boat, beside, (float) (player.getYRot() - boat.now.yaw()));
        return boat.now.out(beside);
    }

    /** Who sits at {@code boat}. */
    static List<Entity> sitting(CabinBoat boat) {
        return boat.seats().stream().flatMap(seat -> seat.getPassengers().stream()).toList();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
