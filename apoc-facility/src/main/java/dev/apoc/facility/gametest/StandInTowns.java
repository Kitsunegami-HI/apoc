package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.TownQuery;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/** The towns, as facility's GameTests need them when there is no apoc-city: land and highways in the world of one generator, as a test says. */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocFacility.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInTowns implements TownQuery {
    private static ChunkGenerator in;
    private static Predicate<ChunkPos> land = c -> false, roads = c -> false;
    /** Whose the land is, where a test says. */
    private static @Nullable Town town;

    private StandInTowns() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        // In apoc-land's runs, which have this mod in them, the towns are that one's.
        if (!ModList.get().isLoaded("apoc_city") && !ModList.get().isLoaded("apoc_land")) ApocServices.provide(TownQuery.KEY, new StandInTowns(), ApocFacility.MODID);
    }

    /** Runs {@code test} with some chunks taken in the world {@code generator} makes, those {@code taken} says and no others: {@link #with} or {@link #withRoad}. */
    interface Taking {
        void with(ChunkGenerator generator, Predicate<ChunkPos> taken, Runnable test);
    }

    /** By a town. */
    static void with(ChunkGenerator generator, Predicate<ChunkPos> town, Runnable test) {
        with(generator, town, c -> false, test);
    }

    /** By {@code of}, a town that is asked after. */
    static void withTown(ChunkGenerator generator, Town of, Predicate<ChunkPos> land, Runnable test) {
        town = of;
        try {
            with(generator, land, test);
        } finally {
            town = null;
        }
    }

    /** By a highway. */
    static void withRoad(ChunkGenerator generator, Predicate<ChunkPos> road, Runnable test) {
        with(generator, c -> false, road, test);
    }

    private static void with(ChunkGenerator generator, Predicate<ChunkPos> town, Predicate<ChunkPos> road, Runnable test) {
        in = generator;
        land = town;
        roads = road;
        try {
            test.run();
        } finally {
            in = null;
            land = roads = c -> false;
        }
    }

    @Override
    public boolean isTown(ServerLevel level, ChunkPos chunk) {
        return isTown(level.getChunkSource().getGenerator(), chunk);
    }

    @Override
    public boolean isTown(ChunkGenerator generator, ChunkPos chunk) {
        return generator == in && land.test(chunk);
    }

    @Override
    public boolean isRoad(ChunkGenerator generator, ChunkPos chunk) {
        return generator == in && roads.test(chunk);
    }

    @Override
    public Optional<Town> town(ServerLevel level, ChunkPos chunk) {
        return isTown(level, chunk) ? Optional.ofNullable(town) : Optional.empty();
    }

    @Override
    public Optional<Building> building(ServerLevel level, ChunkPos chunk) {
        return Optional.empty();
    }

    @Override
    public List<Town> towns(ServerLevel level, ChunkPos around, int chunks) {
        return List.of();
    }
}
