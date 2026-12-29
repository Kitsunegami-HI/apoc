package dev.apoc.ark.boat;

import dev.apoc.ark.boat.DeckPlan.Room;
import dev.apoc.lib.service.WalkableBoats;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The boats as the other mods know them ({@link WalkableBoats}): what holds them, and the way aboard and about the deck. All of
 * it goes from the world into the boat's space, where it is {@link BoatShape}'s, {@link Chain}'s or {@link DeckPlan}'s, and back.
 */
public final class BoatBoarding implements WalkableBoats {
    /** The plans of her deck are drawn up as the game starts, not as the first one comes aboard: that takes as long as half a tick. */
    public BoatBoarding() {
        DeckPlan.of(0, 0, door -> false);
    }

    /** How far before them somebody can force a door, in blocks. */
    private static final double ARM = 0.5;
    /** Where else on deck there may be room, if there is none where one gets up. */
    private static final List<Vec3> DECK = Stream.of(new double[][] {{0, -5}, {-1.2, -4.6}, {0.4, -3.8}, {-0.8, -3}, {0.8, -2.7}, {1.4, 3.3}, {-0.2, 3.3}, {-1.4, 3.3}, {1.3, 4.3}, {-1.3, 4.3}, {0, 4.9}})
            .map(at -> new Vec3(at[0], BoatShape.DECK, at[1])).toList();

    @Override
    public Optional<Entity> near(ServerLevel level, Vec3 pos, double within) {
        CabinBoat nearest = null;
        double least = within * within;
        for (CabinBoat boat : CabinBoat.in(level)) {
            if (boat.sinking()) continue;
            double off = BoatShape.off(boat.now.in(pos));
            if (off > least) continue;
            nearest = boat;
            least = off;
        }
        return Optional.ofNullable(nearest);
    }

    @Override
    public Optional<Entity> under(Entity e) {
        return Optional.ofNullable(aboard(e));
    }

    /** The boat {@code e} is on; whoever holds her is not, until they stand on deck. */
    private static @Nullable CabinBoat aboard(Entity e) {
        if (e.level().isClientSide()) return null;
        Aboard b = Aboard.of(e);
        return b != null && b.holds() && b.support == null && !e.isPassenger() ? null : Aboard.boat(e);
    }

    @Override
    public Vec3 side(Entity boat, Vec3 from) {
        return boat instanceof CabinBoat it ? it.now.out(BoatShape.side(it.now.in(from))) : from;
    }

    @Override
    public void hold(Entity boat, Entity who, float slowed) {
        if (boat instanceof CabinBoat it && !it.isRemoved() && !who.isRemoved() && it.level() == who.level()) it.hold(who, slowed);
    }

    @Override
    public void moor(Entity boat, Vec3 to, double length) {
        if (boat instanceof CabinBoat it) it.moor(to, length);
    }

    @Override
    public Optional<Vec3> deck(Entity boat, Entity who) {
        if (!(boat instanceof CabinBoat it) || it.sinking()) return Optional.empty();
        DeckPlan plan = plan(it, who);
        if (plan == null) return Optional.empty();
        Vec3 at = it.now.in(who.position());
        Comparator<Vec3> nearer = Comparator.comparingDouble(to -> to.distanceToSqr(at));
        return Stream.concat(Stream.of(Room.AFT, Room.FORE).map(room -> plan.nearest(at, room)).sorted(nearer), DECK.stream().filter(plan::stands).sorted(nearer)).map(it.now::out)
                .filter(to -> it.level().noBlockCollision(who, who.getDimensions(who.getPose()).makeBoundingBox(to).deflate(1.0E-3))).findFirst();
    }

    private static @Nullable DeckPlan plan(CabinBoat boat, Entity who) {
        return DeckPlan.of(who.getBbWidth(), who.getBbHeight(), boat::on);
    }

    @Override
    public Optional<Entity> seat(Entity boat, Entity who) {
        if (!(boat instanceof CabinBoat it) || it.sinking()) return Optional.empty();
        BoatSeat nearest = null;
        for (BoatSeat seat : it.seats()) {
            if (!seat.place().onBench() || seat.isRemoved() || seat.isVehicle() || Fittings.lies(it, seat.place())) continue;
            if (nearest == null || who.distanceToSqr(seat) < who.distanceToSqr(nearest)) nearest = seat;
        }
        return Optional.ofNullable(nearest);
    }

    @Override
    public boolean lying(Entity who) {
        CabinBoat boat = aboard(who);
        return boat != null && !who.isPassenger() && Fittings.onBench(boat.now.in(who.position()));
    }

    @Override
    public Optional<Way> way(Entity who, Vec3 to) {
        CabinBoat boat = aboard(who);
        DeckPlan plan = boat == null ? null : plan(boat, who);
        Vec3 there = boat == null ? null : boat.now.in(to);
        if (plan == null || !Carrying.within(there)) return Optional.empty();
        DeckPlan.Leg leg = plan.leg(boat.now.in(who.position()), there);
        return leg == null ? Optional.empty() : Optional.of(new Way(boat.now.out(leg.next()), leg.shut() != null));
    }

    @Override
    public boolean force(Entity boat, Entity who) {
        if (!(boat instanceof CabinBoat it)) return false;
        AABB reach = Carrying.box(who, it.now.in(who.position())).inflate(ARM);
        return Fittings.force(it, reach, who);
    }
}
