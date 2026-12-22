package dev.apoc.raid.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.raid.ApocRaid;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/** The towns, as raid's GameTests need them when there is no apoc-city: some chunks, on some of which one kind of building stands. */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocRaid.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInTowns implements TownQuery {
    private static volatile Predicate<ChunkPos> land = chunk -> false, built = chunk -> false;
    private static volatile ResourceLocation kind = ApocRaid.id("gametest");

    private StandInTowns() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_city")) ApocServices.provide(TownQuery.KEY, new StandInTowns(), ApocRaid.MODID);
    }

    /** Runs {@code test} with these chunks town land, and a {@code building} on those of them that are {@code built}. */
    static void with(Predicate<ChunkPos> town, Predicate<ChunkPos> built, ResourceLocation building, Runnable test) {
        land = town;
        StandInTowns.built = built;
        kind = building;
        try {
            test.run();
        } finally {
            land = StandInTowns.built = chunk -> false;
        }
    }

    /** The same with nothing on them but streets. */
    static void with(Predicate<ChunkPos> town, Runnable test) {
        with(town, chunk -> false, ApocRaid.id("gametest"), test);
    }

    @Override
    public boolean isTown(ServerLevel level, ChunkPos chunk) {
        return land.test(chunk);
    }

    @Override
    public boolean isTown(ChunkGenerator generator, ChunkPos chunk) {
        return land.test(chunk);
    }

    @Override
    public Optional<Town> town(ServerLevel level, ChunkPos chunk) {
        return land.test(chunk) ? Optional.of(new Town(chunk, 100, Component.literal("gametest"))) : Optional.empty();
    }

    @Override
    public Optional<Building> building(ServerLevel level, ChunkPos chunk) {
        return land.test(chunk) && built.test(chunk) ? Optional.of(new Building(kind, chunk, 1, 1)) : Optional.empty();
    }

    @Override
    public List<Town> towns(ServerLevel level, ChunkPos around, int chunks) {
        return List.of();
    }
}
