package dev.apoc.ark.boat;

import dev.apoc.ark.ApocArk;
import java.util.Comparator;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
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
    public static final Supplier<EntityType<BoatCrate>> CRATE = TYPES.register("boat_crate", () -> EntityType.Builder.<BoatCrate>of(BoatCrate::new, MobCategory.MISC)
            .sized(1.2f, 0.55f).fireImmune().updateInterval(2).build("boat_crate"));

    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocArk.MODID);
    /** The engine: caught, turning over, at work, run down. The two in the middle go on for as long as it does. */
    public static final Supplier<SoundEvent> ENGINE_START = sound("start"), ENGINE_IDLES = sound("idle"), ENGINE_WORKS = sound("work"), ENGINE_STOP = sound("stop");

    private Boats() {}

    private static Supplier<SoundEvent> sound(String name) {
        return SOUNDS.register("boat." + name, () -> SoundEvent.createVariableRangeEvent(ApocArk.id("boat." + name)));
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        BoatShots.ATTACHMENTS.register(modBus);
        SOUNDS.register(modBus);
    }

    /** How far down the water may be from where a boat is asked for, in blocks. */
    private static final int DROP = 32;

    /** Puts a boat on the water at {@code at}, or open under it, its bow towards {@code yaw}; empty if there is no water, or something is in the way. */
    public static Optional<CabinBoat> launch(ServerLevel level, Vec3 at, float yaw) {
        return launch(level, at, yaw, Hull.WHOLE, CabinBoat.tank(), false);
    }

    /** Hull in points, fuel in ticks of idling. */
    public static Optional<CabinBoat> launch(ServerLevel level, Vec3 at, float yaw, float hull, int fuel, boolean derelict) {
        BlockPos.MutableBlockPos down = BlockPos.containing(at).mutable();
        for (int i = 0; i < DROP && !Waters.wet(level, down) && level.getBlockState(down).getCollisionShape(level, down).isEmpty(); i++) down.move(Direction.DOWN);
        BoatPose pose = new BoatPose(at.x, down.getY() + 0.5, at.z, yaw);
        OptionalDouble surface = Waters.surface(level, pose);
        if (surface.isEmpty()) return Optional.empty();
        pose = new BoatPose(at.x, surface.getAsDouble(), at.z, yaw);
        CabinBoat boat = new CabinBoat(BOAT.get(), level);
        BoatPose there = pose;
        Waters about = Waters.about(level, boat, pose);
        if (BoatDrift.slabs(there).stream().anyMatch(part -> about.solid().stream().anyMatch(part::touches))) return Optional.empty();
        boat.put(pose);
        boat.condition(hull, fuel, derelict);
        return level.addFreshEntity(boat) ? Optional.of(boat) : Optional.empty();
    }

    /** Puts one, or a derelict, on the first water with room for it from 7 to 40 blocks before {@code from}, its bow away from there. */
    public static Optional<CabinBoat> ahead(ServerLevel level, Vec3 from, float yaw, boolean derelict) {
        Vec3 way = Vec3.directionFromRotation(0, yaw);
        for (int off = 7; off <= 40; off++) {
            Vec3 at = from.add(way.scale(off));
            Optional<CabinBoat> boat = derelict ? launch(level, at, yaw, Hull.FOUND, 0, true) : launch(level, at, yaw);
            if (boat.isPresent()) return boat;
        }
        return Optional.empty();
    }

    /** The boat nearest to {@code at}, no further than {@code within}. */
    public static Optional<CabinBoat> nearest(ServerLevel level, Vec3 at, double within) {
        return CabinBoat.in(level).stream().filter(boat -> boat.position().closerThan(at, within)).min(Comparator.comparingDouble(boat -> boat.distanceToSqr(at)));
    }
}
