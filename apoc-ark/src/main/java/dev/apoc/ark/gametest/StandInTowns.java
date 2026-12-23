package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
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

/** The towns, as ark's GameTests need them when there is no apoc-city: as a test says, each a square round its centre, and a highway in one chunk. */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInTowns implements TownQuery {
    private static volatile List<Town> towns = List.of();
    @Nullable
    private static volatile ChunkPos road;

    private StandInTowns() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_city")) ApocServices.provide(TownQuery.KEY, new StandInTowns(), ApocArk.MODID);
    }

    /** Runs {@code test} with these towns and no others. */
    static void with(List<Town> there, Runnable test) {
        towns = there;
        try {
            test.run();
        } finally {
            towns = List.of();
        }
    }

    /** The same with no towns, and a highway through {@code chunk} alone. */
    static void withRoad(ChunkPos chunk, Runnable test) {
        road = chunk;
        try {
            test.run();
        } finally {
            road = null;
        }
    }

    private static Predicate<Town> has(ChunkPos chunk) {
        return t -> t.centre().getChessboardDistance(chunk) * 16 <= t.radius();
    }

    @Override
    public boolean isTown(ServerLevel level, ChunkPos chunk) {
        return towns.stream().anyMatch(has(chunk));
    }

    @Override
    public boolean isTown(ChunkGenerator generator, ChunkPos chunk) {
        return towns.stream().anyMatch(has(chunk));
    }

    @Override
    public boolean isRoad(ChunkGenerator generator, ChunkPos chunk) {
        return chunk.equals(road);
    }

    @Override
    public Optional<Town> town(ServerLevel level, ChunkPos chunk) {
        return towns.stream().filter(has(chunk)).findFirst();
    }

    @Override
    public Optional<Building> building(ServerLevel level, ChunkPos chunk) {
        return Optional.empty();
    }

    @Override
    public List<Town> towns(ServerLevel level, ChunkPos around, int chunks) {
        return towns.stream().filter(t -> t.centre().getChessboardDistance(around) <= chunks).toList();
    }
}
