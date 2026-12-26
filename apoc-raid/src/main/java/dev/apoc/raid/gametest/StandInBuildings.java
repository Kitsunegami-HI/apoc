package dev.apoc.raid.gametest;

import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.renewal.Buildings;
import dev.apoc.raid.renewal.Renewals;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * Buildings for raid's GameTests, as another mod would add its own: whatever a test says stands somewhere, each with its
 * home far off, in a region no other test looks at; and, renewed, the world's villages.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocRaid.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInBuildings implements BuildingQuery {
    private record Standing(BoundingBox box, Building building, OptionalInt tier) {}

    private static final List<Standing> STANDING = new ArrayList<>();
    private static int regions;

    private StandInBuildings() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        BuildingQuery.add(new StandInBuildings());
        BuildingQuery.add(new Buildings(StructureTags.VILLAGE));
    }

    /** One stands in {@code box}: the place its time is told. */
    static BlockPos stand(ServerLevel level, BoundingBox box, boolean renewed) {
        return stand(level, box, ApocRaid.id("gametest/building"), renewed);
    }

    /** The same of another {@code type}. */
    static BlockPos stand(ServerLevel level, BoundingBox box, ResourceLocation type, boolean renewed) {
        BlockPos home = new BlockPos(20_000 + 512 * regions++, 0, 20_000);
        STANDING.add(new Standing(box, new Building(type, home, home.asLong(), renewed), OptionalInt.empty()));
        look(level, box);
        return home;
    }

    /** One stands in {@code box}, never renewed, that says what is in it goes by {@code tier}. */
    static void standOfTier(BoundingBox box, int tier) {
        STANDING.add(new Standing(box, new Building(ApocRaid.id("gametest/building"), box.getCenter(), box.getCenter().asLong(), false), OptionalInt.of(tier)));
    }

    /** None stands in {@code box} any more, and the chunks there are as any other. */
    static void clear(ServerLevel level, BoundingBox box) {
        STANDING.removeIf(s -> s.box.intersects(box));
        look(level, box);
        for (LevelChunk chunk : chunks(level, box)) BuildingQuery.lasting(() -> BlockPos.betweenClosedStream(box).forEach(pos -> Renewals.changing(chunk, pos, level.getBlockState(pos))));
    }

    private static void look(ServerLevel level, BoundingBox box) {
        for (LevelChunk chunk : chunks(level, box)) Renewals.look(level, chunk);
    }

    static List<LevelChunk> chunks(ServerLevel level, BoundingBox box) {
        return ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).map(c -> level.getChunk(c.x, c.z)).toList();
    }

    @Override
    public Optional<Building> at(ServerLevel level, BlockPos pos) {
        return STANDING.stream().filter(s -> s.box.isInside(pos)).map(Standing::building).findFirst();
    }

    @Override
    public OptionalInt tierAt(ServerLevel level, BlockPos pos) {
        return STANDING.stream().filter(s -> s.box.isInside(pos)).map(Standing::tier).findFirst().orElse(OptionalInt.empty());
    }

    @Override
    public boolean renewedIn(ServerLevel level, ChunkAccess chunk) {
        ChunkPos at = chunk.getPos();
        return STANDING.stream().anyMatch(s -> s.building.renewed() && s.box.intersects(at.getMinBlockX(), at.getMinBlockZ(), at.getMaxBlockX(), at.getMaxBlockZ()));
    }
}
