package dev.apoc.ark.boat;

import dev.apoc.ark.ApocArk;
import java.util.Comparator;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The boats one walks about on ({@link CabinBoat}). */
public final class Boats {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocArk.MODID);
    /** Where each is goes by its own packets, every tick it moves: vanilla's are never sent. */
    public static final Supplier<EntityType<CabinBoat>> BOAT = TYPES.register("cabin_boat", () -> EntityType.Builder.<CabinBoat>of(CabinBoat::new, MobCategory.MISC)
            .sized(5, 3).fireImmune().clientTrackingRange(12).updateInterval(Integer.MAX_VALUE).setShouldReceiveVelocityUpdates(false).build("cabin_boat"));
    public static final Supplier<EntityType<BoatSeat>> SEAT = TYPES.register("boat_seat", () -> EntityType.Builder.<BoatSeat>of(BoatSeat::new, MobCategory.MISC)
            .sized(0.8f, 0.8f).noSave().noSummon().fireImmune().clientTrackingRange(12).updateInterval(Integer.MAX_VALUE).setShouldReceiveVelocityUpdates(false).build("boat_seat"));

    private Boats() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /** Puts a boat on the water about {@code at}, its bow towards {@code yaw}; empty if there is no water, or something is in the way. */
    public static Optional<CabinBoat> launch(ServerLevel level, Vec3 at, float yaw) {
        BoatPose pose = new BoatPose(at.x, at.y, at.z, yaw);
        OptionalDouble surface = Waters.surface(level, pose);
        if (surface.isEmpty()) return Optional.empty();
        pose = new BoatPose(at.x, surface.getAsDouble(), at.z, yaw);
        CabinBoat boat = new CabinBoat(BOAT.get(), level);
        BoatPose there = pose;
        Waters about = Waters.about(level, boat, pose);
        if (BoatDrift.slabs(there).stream().anyMatch(part -> about.solid().stream().anyMatch(part::touches))) return Optional.empty();
        boat.put(pose);
        level.addFreshEntity(boat);
        return Optional.of(boat);
    }

    /** The boat nearest to {@code at}, no further than {@code within}. */
    public static Optional<CabinBoat> nearest(ServerLevel level, Vec3 at, double within) {
        return CabinBoat.in(level).stream().filter(boat -> boat.position().closerThan(at, within)).min(Comparator.comparingDouble(boat -> boat.distanceToSqr(at)));
    }
}
