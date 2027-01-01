package dev.apoc.ark.ferry;

import dev.apoc.ark.tram.TramCabin;
import dev.apoc.lib.service.CraftCabin;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** All the ark's craft one walks into and sits down in as they stand: the ferries and the trams. */
public final class CraftCabins implements CraftCabin {
    private final List<CraftCabin> all = List.of(new FerryCabin(), new TramCabin());

    @Override
    public boolean aboard(Entity who) {
        return all.stream().anyMatch(cabin -> cabin.aboard(who));
    }

    @Override
    public Optional<Vec3> placeWith(Entity leader) {
        return all.stream().flatMap(cabin -> cabin.placeWith(leader).stream()).findFirst();
    }

    @Override
    public boolean takePlace(Entity leader, Entity follower) {
        return all.stream().anyMatch(cabin -> cabin.takePlace(leader, follower));
    }

    @Override
    public boolean placed(Entity who) {
        return all.stream().anyMatch(cabin -> cabin.placed(who));
    }

    @Override
    public boolean placedWith(Entity leader, Entity who) {
        return all.stream().anyMatch(cabin -> cabin.placedWith(leader, who));
    }

    @Override
    public boolean takenAlong(Entity who) {
        return all.stream().anyMatch(cabin -> cabin.takenAlong(who));
    }
}
