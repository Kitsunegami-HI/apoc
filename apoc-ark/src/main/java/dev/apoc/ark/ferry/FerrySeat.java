package dev.apoc.ark.ferry;

import dev.apoc.ark.ApocArk;
import dev.apoc.fx.CameraShots;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;

/**
 * Where someone sits in a ferry, or stands once the benches are full: nothing to see, and gone as soon as they leave it,
 * or the ferry is. On clients it goes with the ferry, and so do they; on the server both stay where the ferry stood.
 *
 * <p>Whoever sits down in a ferry that stands ({@link #sit}, {@link #follow}) gets up as from any seat, and
 * has to as it shuts its doors. Those it takes along ({@link #all}) are bound to theirs: they do not get off, and nothing
 * hurts them.
 *
 * <p>Saved with the chunk, though the ferry is not: vanilla saves those who ride only with what they ride, so a companion
 * who sat there would be gone. Read back it is in no ferry, and lets its rider off on its first tick.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class FerrySeat extends Entity {
    private static final EntityDataAccessor<Integer> FERRY = SynchedEntityData.defineId(FerrySeat.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PLACE = SynchedEntityData.defineId(FerrySeat.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> BOUND = SynchedEntityData.defineId(FerrySeat.class, EntityDataSerializers.BOOLEAN);
    /** How far someone on it can turn their head, in degrees: bound to it, and not (as in a boat). */
    private static final float NECK = 50, NECK_FREE = 105;
    /** How far off a place its follower may be to take it, in blocks, straight and level. */
    private static final double BESIDE = 1.6;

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

        Vec3 in(Ferry ferry) {
            return at(ferry, left, up());
        }

        /** Where one stands who gets off it, or is about to sit down: on the floor between the benches, in the blocks along its middle. */
        Vec3 before(Ferry ferry) {
            return at(ferry, bench ? Math.signum(left) * 0.4 : left, 1);
        }

        private Vec3 at(Ferry ferry, double left, double up) {
            Direction facing = ferry.getDirection();
            return ferry.position().add(Vec3.atLowerCornerOf(facing.getCounterClockWise().getNormal()).scale(left))
                    .add(Vec3.atLowerCornerOf(facing.getNormal()).scale(ahead)).add(0, up, 0);
        }
    }

    /** The benches, the left one first, from its middle; then the floor, along the doors. */
    private static final List<Place> PLACES = List.of(
            new Place(1.1, -0.625, 90, true), new Place(1.1, -1.375, 90, true), new Place(1.1, 0.125, 90, true),
            new Place(-1.1, -0.625, -90, true), new Place(-1.1, -1.375, -90, true), new Place(-1.1, 0.125, -90, true),
            new Place(1, 1.1, 90, false), new Place(-1, 1.1, -90, false), new Place(1, 1.7, 90, false), new Place(-1, 1.7, -90, false));
    /** How many of the places are on the benches: the first so many. */
    static final int BENCHES = 6;

    public FerrySeat(EntityType<? extends FerrySeat> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    // ---- Who sits where.

    /** The seats of {@code ferry} that someone is on. Either side. */
    private static List<FerrySeat> seats(Ferry ferry) {
        return ferry.level().getEntities(Ferries.SEAT.get(), ferry.getBoundingBox(), seat -> seat.in(ferry) && seat.isVehicle());
    }

    /** Whether nobody is at {@code place} in {@code ferry}. Either side. */
    static boolean free(Ferry ferry, int place) {
        return seats(ferry).stream().noneMatch(seat -> seat.entityData.get(PLACE) == place);
    }

    /** The places in {@code ferry} nobody is at, in order. */
    private static List<Integer> free(Ferry ferry) {
        Set<Integer> taken = seats(ferry).stream().map(seat -> seat.entityData.get(PLACE)).collect(Collectors.toSet());
        return IntStream.range(0, PLACES.size()).filter(place -> !taken.contains(place)).boxed().toList();
    }

    /** {@code who} sits down on the {@code bench}th place of the benches of {@code ferry}, which is not about to leave. False if they cannot. */
    static boolean sit(Ferry ferry, Entity who, int bench) {
        if (!ferry.stays() || !free(ferry, bench)) return false;
        put(ferry, who, bench, false);
        return true;
    }

    /**
     * The places in {@code ferry} for those who come with someone, in order: on the benches, as long as that leaves one for
     * each player in the cabin who stands; only then on the floor by the doors.
     */
    private static List<Integer> forFollowers(Ferry ferry) {
        List<Integer> free = free(ferry);
        long benches = free.stream().filter(place -> place < BENCHES).count();
        long stand = ferry.level().players().stream().filter(p -> !p.isSpectator() && !(p.getVehicle() instanceof FerrySeat) && ferry.inside(p)).count();
        return benches > stand ? free.subList(0, (int) (benches - stand)) : free.stream().filter(place -> place >= BENCHES).toList();
    }

    /** Where someone who comes with another walks to in {@code ferry} to take a place ({@link #follow}); empty if it is about to leave, or full. */
    static Optional<Vec3> placeToFollow(Ferry ferry) {
        return ferry.stays() ? forFollowers(ferry).stream().findFirst().map(place -> PLACES.get(place).before(ferry)) : Optional.empty();
    }

    /** {@code who}, who comes with another, takes a place in {@code ferry} they stand by; or, {@code anywhere}, whichever is free. False if there is none. */
    static boolean follow(Ferry ferry, Entity who, boolean anywhere) {
        if (!ferry.stays()) return false;
        for (int place : forFollowers(ferry)) {
            Vec3 off = PLACES.get(place).before(ferry).subtract(who.position());
            if (!anywhere && (off.horizontalDistance() > BESIDE || Math.abs(off.y) > 0.5)) continue;
            put(ferry, who, place, false);
            return true;
        }
        return false;
    }

    /**
     * {@code ferry} takes {@code passengers} along: those who sit in it keep their places, the others take what is left,
     * the first of them first, and share once it is full. All are bound to them. Anyone else gets out.
     */
    static void all(Ferry ferry, List<? extends Entity> passengers) {
        for (FerrySeat seat : seats(ferry)) {
            if (seat.getPassengers().stream().anyMatch(passengers::contains)) seat.entityData.set(BOUND, true);
            else seat.empty();
        }
        List<Entity> standing = passengers.stream().filter(p -> !(p.getVehicle() instanceof FerrySeat seat && seat.in(ferry))).collect(Collectors.toList());
        List<Integer> free = free(ferry);
        for (int i = 0; i < standing.size(); i++) put(ferry, standing.get(i), i < free.size() ? free.get(i) : i % PLACES.size(), true);
    }

    /** Those of {@code passengers} who sit in {@code ferry} already stay there from now on, as it is about to leave with them. */
    static void bind(Ferry ferry, List<? extends Entity> passengers) {
        seats(ferry).stream().filter(seat -> seat.getPassengers().stream().anyMatch(passengers::contains)).forEach(seat -> seat.entityData.set(BOUND, true));
    }

    /** Everyone still in {@code ferry} gets out of their seat, taken along or not: it goes nowhere with them. */
    static void clear(Ferry ferry) {
        seats(ferry).forEach(FerrySeat::empty);
    }

    private static void put(Ferry ferry, Entity who, int place, boolean bound) {
        Vec3 at = PLACES.get(place).in(ferry);
        FerrySeat seat = new FerrySeat(Ferries.SEAT.get(), ferry.level());
        seat.entityData.set(FERRY, ferry.getId());
        seat.entityData.set(PLACE, place);
        seat.entityData.set(BOUND, bound);
        seat.moveTo(at.x, at.y, at.z, ferry.getYRot() + PLACES.get(place).turn(), 0);
        ferry.level().addFreshEntity(seat);
        who.setYRot(seat.getYRot());
        who.setYHeadRot(seat.getYRot());
        who.startRiding(seat, true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(FERRY, 0).define(PLACE, 0).define(BOUND, false);
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            // Whoever is not taken along gets out as it shuts its doors.
            if (getPassengers().isEmpty() || !(ferry() instanceof Ferry ferry) || !bound() && !ferry.stays()) empty();
            return;
        }
        if (home == null) home = position();
        if (ferry() instanceof Ferry ferry) setPos(home.add(ferry.position().subtract(ferry.pad())));
    }

    /** On a client: where the server has it. */
    private Vec3 home;

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {}

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        move.accept(passenger, getX(), getY(), getZ());
        passenger.setYBodyRot(getYRot());
        if (!(passenger instanceof Player)) {
            // A mob turns only its head, and that only while it is free to.
            float head = bound() ? 0 : Mth.clamp(Mth.wrapDegrees(passenger.getYHeadRot() - getYRot()), -NECK, NECK);
            passenger.setYRot(getYRot());
            passenger.setYHeadRot(getYRot() + head);
            return;
        }
        float turned = Mth.wrapDegrees(passenger.getYRot() - getYRot()), neck = bound() ? NECK : NECK_FREE, back = Mth.clamp(turned, -neck, neck) - turned;
        passenger.yRotO += back;
        passenger.setYRot(passenger.getYRot() + back);
        passenger.setYHeadRot(passenger.getYRot());
    }

    /** Whether it is in {@code ferry}. */
    boolean in(Ferry ferry) {
        return entityData.get(FERRY) == ferry.getId();
    }

    /** The ferry it is in, if that is there. */
    @Nullable
    Ferry ferry() {
        return level().getEntity(entityData.get(FERRY)) instanceof Ferry ferry ? ferry : null;
    }

    /** Whether whoever is on it is taken along: they do not get off, and nothing hurts them. */
    public boolean bound() {
        return entityData.get(BOUND);
    }

    /** It goes, and whoever is on it stands on the floor before it. */
    private void empty() {
        ejectPassengers();
        discard();
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return ferry() instanceof Ferry ferry ? PLACES.get(entityData.get(PLACE)).before(ferry) : super.getDismountLocationForPassenger(passenger);
    }

    /** Whoever leaves it has seen enough. */
    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (bound() && passenger instanceof ServerPlayer player) CameraShots.stop(player);
    }

    @SubscribeEvent
    static void hurts(EntityInvulnerabilityCheckEvent event) {
        if (event.getEntity().getVehicle() instanceof FerrySeat seat && seat.bound() && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) event.setInvulnerable(true);
    }

    @Override
    public boolean shouldRiderSit() {
        return PLACES.get(entityData.get(PLACE)).bench();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
