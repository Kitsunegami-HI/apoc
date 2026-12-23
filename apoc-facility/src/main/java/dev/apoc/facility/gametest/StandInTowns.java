package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.TownQuery;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/** The towns, as facility's GameTests need them when there is no apoc-city: land in the world of one generator, as a test says. */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocFacility.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInTowns implements TownQuery {
    private static ChunkGenerator in;
    private static Predicate<ChunkPos> land = c -> false;

    private StandInTowns() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        // In apoc-land's runs, which have this mod in them, the towns are that one's.
        if (!ModList.get().isLoaded("apoc_city") && !ModList.get().isLoaded("apoc_land")) ApocServices.provide(TownQuery.KEY, new StandInTowns(), ApocFacility.MODID);
    }

    /** Runs {@code test} with town land where {@code town} says in the world {@code generator} makes, and nowhere else. */
    static void with(ChunkGenerator generator, Predicate<ChunkPos> town, Runnable test) {
        in = generator;
        land = town;
        try {
            test.run();
        } finally {
            in = null;
            land = c -> false;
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
    public Optional<Town> town(ServerLevel level, ChunkPos chunk) {
        return Optional.empty();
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
