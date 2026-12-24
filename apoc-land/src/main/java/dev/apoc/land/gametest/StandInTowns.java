package dev.apoc.land.gametest;

import dev.apoc.land.ApocLand;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.TownQuery;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/** The towns, as the GameTests need them when there is no apoc-city: some chunks of one of the test levels. */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocLand.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInTowns implements TownQuery {
    /** Asked while chunks are made, on their threads. */
    static volatile Predicate<ChunkPos> land = chunk -> false;
    /** The same and highways, as asked of a generator before there is a chunk: of one alone. */
    private static volatile Predicate<ChunkPos> planned = chunk -> false, roads = chunk -> false;
    private static final Map<ChunkGenerator, Boolean> IN = new ConcurrentHashMap<>();

    /** By generator, looked up as apoc-city looks up its levels. */
    static void in(ChunkGenerator generator, Predicate<ChunkPos> town, Predicate<ChunkPos> road) {
        planned = town;
        roads = road;
        IN.clear();
        IN.put(generator, true);
    }

    private StandInTowns() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        // With raid beside it (CompatTests) that brings one of its own.
        if (!ModList.get().isLoaded("apoc_city") && !ModList.get().isLoaded("apoc_raid")) ApocServices.provide(TownQuery.KEY, new StandInTowns(), ApocLand.MODID);
    }

    @Override
    public boolean isTown(ServerLevel level, ChunkPos chunk) {
        return level.dimension().equals(TestLand.TOWNS) && land.test(chunk);
    }

    @Override
    public boolean isTown(ChunkGenerator generator, ChunkPos chunk) {
        return IN.containsKey(generator) && planned.test(chunk);
    }

    @Override
    public boolean isRoad(ChunkGenerator generator, ChunkPos chunk) {
        return IN.containsKey(generator) && roads.test(chunk);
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
