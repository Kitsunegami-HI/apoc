package dev.apoc.ark.ferry;

import dev.apoc.lib.service.CraftCabin;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** The ferries' cabins, to those who come aboard after a player ({@link CraftCabin}). */
public final class FerryCabin implements CraftCabin {
    @Override
    public boolean aboard(Entity who) {
        return Ferries.with(who).filter(Ferry::stands).isPresent();
    }

    @Override
    public Optional<Vec3> placeWith(Entity leader) {
        return Ferries.with(leader).flatMap(FerrySeat::placeToFollow);
    }

    @Override
    public boolean takePlace(Entity leader, Entity follower) {
        return Ferries.with(leader).filter(ferry -> ferry.level() == follower.level() && FerrySeat.follow(ferry, follower, false)).isPresent();
    }

    @Override
    public boolean placed(Entity who) {
        return who.getVehicle() instanceof FerrySeat;
    }

    @Override
    public boolean placedWith(Entity leader, Entity who) {
        return who.getVehicle() instanceof FerrySeat seat && Ferries.with(leader).filter(ferry -> ferry.stands() && seat.in(ferry)).isPresent();
    }

    @Override
    public boolean takenAlong(Entity who) {
        return who.getVehicle() instanceof FerrySeat seat && seat.bound();
    }

    /** {@code follower}, who has just arrived with {@code leader} aboard a ferry that stands, takes whichever place is free in it. */
    public static void arrive(Entity leader, Entity follower) {
        Ferries.with(leader).filter(ferry -> ferry.level() == follower.level()).ifPresent(ferry -> FerrySeat.follow(ferry, follower, true));
    }
}
