package dev.apoc.trade.gametest;

import dev.apoc.trade.place.Place;
import dev.apoc.trade.place.Places;
import dev.apoc.trade.place.Site;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Every spot of every place that has any, in the buildings as the world makes them, turned each way and ruined or not: its
 * point is free and has a floor. What nobody sees from the data alone; {@link CompatTests}.
 */
@PrefixGameTestTemplate(false)
public final class SpotGameTests {
    private static final long SEED = 20261225;
    /** Looked at of each structure, over all four ways it can be turned. */
    private static final int EACH = 12;

    private SpotGameTests() {}

    /** Buildings as the land of an ordinary world would have them: the test's own is flat, and too shallow for a bunker. */
    public record Land(ServerLevel level, ChunkGenerator generator, RandomState random) {
        public static Land of(ServerLevel level) {
            RegistryAccess registries = level.registryAccess();
            ChunkGenerator generator = registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator();
            return new Land(level, generator, RandomState.create(((NoiseBasedChunkGenerator) generator).generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), SEED));
        }

        StructureStart generate(Structure structure, ChunkPos chunk) {
            return structure.generate(level.registryAccess(), generator, generator.getBiomeSource(), random, level.getStructureManager(), SEED, chunk, 0,
                    LevelHeightAccessor.create(-64, 384), biome -> true);
        }

        /** The first {@code structure} this land has room for, with its lowest north-western corner put at {@code at}. */
        public StructureStart one(ResourceLocation structure, BlockPos at) {
            Structure its = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(structure);
            for (int i = 0; i < 400; i++) {
                StructureStart start = generate(its, new ChunkPos(i * 23, 100));
                if (!start.isValid()) continue;
                move(start, at);
                return start;
            }
            throw new IllegalStateException("no " + structure + " came of it");
        }
    }

    /** {@code start} moved so that its lowest north-western corner is at {@code at}. */
    static void move(StructureStart start, BlockPos at) {
        BoundingBox box = BoundingBox.encapsulatingBoxes(start.getPieces().stream().map(StructurePiece::getBoundingBox).toList()).orElseThrow();
        start.getPieces().forEach(p -> p.move(at.getX() - box.minX(), at.getY() - box.minY(), at.getZ() - box.minZ()));
    }

    /** Builds the pieces of {@code start} that {@code spot} touches. */
    public static void build(ServerLevel level, StructureStart start, BoundingBox spot) {
        for (StructurePiece piece : start.getPieces()) {
            BoundingBox box = piece.getBoundingBox();
            if (!box.intersects(spot)) continue;
            for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) level.getChunk(x, z);
            // Under rock, as most of it is: what the template does not clear stays.
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), RandomSource.create(0), box, new ChunkPos(box.getCenter()), box.getCenter());
        }
    }

    static void clear(ServerLevel level, StructureStart start) {
        for (StructurePiece piece : start.getPieces()) {
            BoundingBox box = piece.getBoundingBox();
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                if (level.isLoaded(p)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = "gametest/empty", batch = "spots", timeoutTicks = 2400)
    public static void everySpotCanBeStoodAt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Land land = Land.of(level);
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<String> wrong = new ArrayList<>();
        int looked = 0;
        for (Map.Entry<ResourceLocation, Place> e : new TreeMap<>(Place.LOADER.entries()).entrySet()) {
            Place place = e.getValue();
            if (place.spots().isEmpty() || e.getKey().getPath().startsWith("gametest/")) continue;
            for (Holder.Reference<Structure> structure : structures.holders().filter(place::is).toList()) {
                Set<Rotation> turned = EnumSet.noneOf(Rotation.class);
                int seen = 0;
                for (int i = 0; i < 2000 && (seen < EACH || turned.size() < 4); i++) {
                    StructureStart start = land.generate(structure.value(), new ChunkPos(i % 40 * 23 - 460, i / 40 * 23 - 460));
                    if (!start.isValid()) continue;
                    seen++;
                    turned.add(start.getPieces().getFirst().getRotation());
                    move(start, new BlockPos(3200, 60, 3200));
                    Site site = Places.site(level.dimension(), structure.key().location(), start);
                    for (Map.Entry<String, Place.Spot> spot : place.spots().entrySet()) {
                        String what = e.getKey() + " " + spot.getKey() + " in " + structure.key().location() + " turned " + site.turn();
                        if (!site.box().isInside(site.at(place, spot.getValue().from())) || !site.box().isInside(site.at(place, spot.getValue().to()))) wrong.add(what + " reaches out of it");
                        BlockPos at = site.at(place, spot.getValue().middle());
                        build(level, start, new BoundingBox(at).inflatedBy(1));
                        BlockState here = level.getBlockState(at), over = level.getBlockState(at.above());
                        if (!here.getCollisionShape(level, at).isEmpty() || !over.getCollisionShape(level, at.above()).isEmpty() || !here.getFluidState().isEmpty()) wrong.add(what + " is taken by " + here + " and " + over);
                        else if (level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()) wrong.add(what + " has no floor");
                        looked++;
                    }
                    clear(level, start);
                }
                h.assertTrue(seen >= EACH && turned.size() == 4, structure.key().location() + ": only " + seen + " made, turned " + turned);
            }
        }
        h.assertTrue(looked > 0 && wrong.isEmpty(), looked + " looked at; " + String.join("; ", wrong.stream().distinct().toList()));
        h.succeed();
    }
}
