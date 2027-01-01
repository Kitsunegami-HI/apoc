package dev.apoc.ark.tram;

import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.Carrying;
import dev.apoc.lib.service.CraftCabin;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** A tram that stands open, to those who come aboard after a player ({@link CraftCabin}): they walk up to a door, and take a seat. */
public final class TramCabin implements CraftCabin {
    /** How far from the door, or from the seat, its follower may be to take it, in blocks. */
    private static final double BESIDE = 2;

    /** The one {@code who} is in, as it stands open. */
    private static @Nullable Tram with(Entity who) {
        return Aboard.deck(who) instanceof Tram tram && tram.with(who) ? tram : null;
    }

    @Override
    public boolean aboard(Entity who) {
        return with(who) != null;
    }

    private static Vec3 door(Tram tram, Entity nearest) {
        return tram.pose().out(TramShape.outside(tram.track().doors(), tram.pose().in(nearest.position())));
    }

    @Override
    public Optional<Vec3> placeWith(Entity leader) {
        Tram tram = with(leader);
        return tram == null || tram.free(Vec3.ZERO).isEmpty() ? Optional.empty() : Optional.of(door(tram, leader));
    }

    @Override
    public boolean takePlace(Entity leader, Entity follower) {
        Tram tram = with(leader);
        if (tram == null || tram.level() != follower.level()) return false;
        Vec3 local = tram.pose().in(follower.position());
        if (!door(tram, follower).closerThan(follower.position(), BESIDE) && !TramShape.CABIN.contains(local)) return false;
        return tram.free(local).filter(seat -> sit(follower, seat)).isPresent();
    }

    private static boolean sit(Entity who, TramSeat seat) {
        who.setYRot(seat.getYRot());
        who.setYHeadRot(seat.getYRot());
        return who.startRiding(seat, true);
    }

    @Override
    public boolean placed(Entity who) {
        return who.getVehicle() instanceof TramSeat;
    }

    @Override
    public boolean placedWith(Entity leader, Entity who) {
        return who.getVehicle() instanceof TramSeat seat && seat.tram() != null && seat.tram() == with(leader);
    }

    @Override
    public boolean takenAlong(Entity who) {
        return who.getVehicle() instanceof TramSeat seat && seat.tram() instanceof Tram tram && !tram.open();
    }

    /** {@code who} has come in {@code tram} with a player: on a seat, if they can sit up; else they lie or stand in the aisle. */
    public static void arrive(Tram tram, Entity who, boolean sits) {
        Vec3 middle = new Vec3(0, TramShape.FLOOR, 0);
        if (sits && tram.free(middle).filter(seat -> sit(who, seat)).isPresent()) return;
        double along = (who.getRandom().nextDouble() - 0.5) * 7;
        if (who instanceof LivingEntity living) Carrying.set(living, tram, new Vec3(0, TramShape.FLOOR, along), 0);
    }
}
