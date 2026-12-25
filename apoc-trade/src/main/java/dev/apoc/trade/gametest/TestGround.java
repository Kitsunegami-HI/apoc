package dev.apoc.trade.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MovingStructures;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.trade.ApocTrade;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-city's towns and apoc-ark's structures that change place, as trade's GameTests need them: the buildings a test puts
 * in {@link #LOTS}, by their north-western chunk, and those in {@link #MOVING}. Provided when no other apoc mod is there,
 * for several have stand-ins of their own. Not in the jar.
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocTrade.MODID, bus = EventBusSubscriber.Bus.MOD)
final class TestGround implements TownQuery {
    static final Map<ChunkPos, Building> LOTS = new ConcurrentHashMap<>();
    static volatile List<MovingStructures.Standing> MOVING = List.of();

    private TestGround() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (ModList.get().getMods().stream().anyMatch(m -> m.getModId().startsWith("apoc_") && !m.getModId().equals(ApocTrade.MODID) && !m.getModId().equals("apoc_ui"))) return;
        ApocServices.provide(TownQuery.KEY, new TestGround(), ApocTrade.MODID);
        ApocServices.provide(MovingStructures.KEY, level -> MOVING, ApocTrade.MODID);
    }

    @Override
    public Optional<Building> building(ServerLevel level, ChunkPos chunk) {
        return LOTS.values().stream().filter(b -> chunk.x >= b.corner().x && chunk.x < b.corner().x + b.width()
                && chunk.z >= b.corner().z && chunk.z < b.corner().z + b.depth()).findFirst();
    }

    @Override
    public boolean isTown(ServerLevel level, ChunkPos chunk) {
        return building(level, chunk).isPresent();
    }

    @Override
    public boolean isTown(ChunkGenerator generator, ChunkPos chunk) {
        return false;
    }

    @Override
    public Optional<Town> town(ServerLevel level, ChunkPos chunk) {
        return Optional.empty();
    }

    @Override
    public List<Town> towns(ServerLevel level, ChunkPos around, int chunks) {
        return List.of();
    }

    static BlockPos middle(ChunkPos chunk, int y) {
        return chunk.getMiddleBlockPosition(y);
    }
}
