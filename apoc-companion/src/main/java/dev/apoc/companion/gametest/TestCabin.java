package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CraftCabin;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-ark's ferry (lib {@link CraftCabin}) for her GameTests, which run without it: a cabin is a box in the world with
 * places in it, each a marker armour stand to ride; {@link Cabin#leaving} has all who have one taken along. Only without
 * apoc-ark; not in the jar.
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestCabin implements CraftCabin {
    /** A cabin, and its places: where they are, and what each one who has it rides. */
    static final class Cabin {
        final Level level;
        final AABB room;
        final List<Vec3> places;
        final List<Entity> seats = new ArrayList<>();
        boolean leaving;

        Cabin(Level level, AABB room, Vec3... places) {
            this.level = level;
            this.room = room;
            this.places = List.of(places);
            CABINS.add(this);
        }

        void gone() {
            CABINS.remove(this);
            seats.forEach(Entity::discard);
        }

        private @Nullable Vec3 free() {
            return places.stream().filter(p -> seats.stream().noneMatch(s -> s.isVehicle() && s.position().equals(p))).findFirst().orElse(null);
        }
    }

    private static final List<Cabin> CABINS = new ArrayList<>();

    private TestCabin() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_ark")) ApocServices.provide(CraftCabin.KEY, new TestCabin(), ApocCompanion.MODID);
    }

    private static @Nullable Cabin of(Entity who) {
        return CABINS.stream().filter(c -> c.level == who.level() && c.room.contains(who.position())).findFirst().orElse(null);
    }

    private static @Nullable Cabin holding(Entity who) {
        return CABINS.stream().filter(c -> c.seats.contains(who.getVehicle())).findFirst().orElse(null);
    }

    @Override
    public boolean aboard(Entity who) {
        return of(who) != null;
    }

    @Override
    public Optional<Vec3> placeWith(Entity leader) {
        return Optional.ofNullable(of(leader)).filter(c -> !c.leaving).map(Cabin::free);
    }

    @Override
    public boolean takePlace(Entity leader, Entity follower) {
        Vec3 at = placeWith(leader).orElse(null);
        if (at == null || at.distanceTo(follower.position()) > 1) return false;
        ArmorStand seat = EntityType.ARMOR_STAND.create(leader.level());
        seat.moveTo(at);
        seat.setInvisible(true);
        seat.setNoGravity(true);
        leader.level().addFreshEntity(seat);
        of(leader).seats.add(seat);
        return follower.startRiding(seat, true);
    }

    @Override
    public boolean placed(Entity who) {
        return holding(who) != null;
    }

    @Override
    public boolean placedWith(Entity leader, Entity who) {
        return placed(who) && holding(who) == of(leader);
    }

    @Override
    public boolean takenAlong(Entity who) {
        return placed(who) && holding(who).leaving;
    }
}
