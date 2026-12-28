package dev.apoc.facility.gametest;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.mixin.SinglePoolElementAccessor;
import dev.apoc.facility.mixin.StructureTemplateAccessor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.IntBinaryOperator;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LoggerChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.level.storage.WorldData;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.apache.commons.io.FileUtils;

/**
 * Seas for the GameTests, whose own world has none: one of any shape, to ask where a structure goes ({@link Shaped}), and to
 * pour into the flat world, to build it there; and the ordinary world's ({@link #level}), made by the game itself.
 */
final class TestSea {
    /** What the game has: the top block of the water is at 62. */
    static final int LEVEL = 63;

    private TestSea() {}

    /** A sea as deep as {@code depth} says of each column, 0 for land, of one biome. */
    static final class Shaped extends FlatLevelSource {
        private final RegistryAccess registries;
        private final IntBinaryOperator depth;
        private final BiomeSource biomes;
        private final RandomState noise;

        Shaped(RegistryAccess registries, ResourceKey<Biome> sea, IntBinaryOperator depth) {
            super(FlatLevelGeneratorSettings.getDefault(registries.lookupOrThrow(Registries.BIOME), registries.lookupOrThrow(Registries.STRUCTURE_SET), registries.lookupOrThrow(Registries.PLACED_FEATURE)));
            this.registries = registries;
            this.depth = depth;
            Holder<Biome> wet = registries.lookupOrThrow(Registries.BIOME).getOrThrow(sea), dry = registries.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
            noise = RandomState.create(registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value(), registries.lookupOrThrow(Registries.NOISE), 7);
            biomes = new BiomeSource() {
                @Override
                protected MapCodec<? extends BiomeSource> codec() {
                    throw new UnsupportedOperationException();
                }

                @Override
                protected Stream<Holder<Biome>> collectPossibleBiomes() {
                    return Stream.of(wet, dry);
                }

                @Override
                public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
                    return depth.applyAsInt(QuartPos.toBlock(x), QuartPos.toBlock(z)) > 0 ? wet : dry;
                }
            };
        }

        @Override
        public BiomeSource getBiomeSource() {
            return biomes;
        }

        @Override
        public int getSeaLevel() {
            return LEVEL;
        }

        @Override
        public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heights, RandomState state) {
            return type == Heightmap.Types.OCEAN_FLOOR_WG ? floor(x, z) : Math.max(LEVEL, floor(x, z));
        }

        /** The first block of water, or air, over the ground. */
        int floor(int x, int z) {
            return LEVEL - depth.applyAsInt(x, z);
        }

        /** Where that structure goes if a set picked that chunk, by the rules of world generation. */
        StructureStart start(Structure structure, ChunkPos at) {
            return structure.generate(registries, this, getBiomeSource(), noise, ServerLifecycleHooks.getCurrentServer().getStructureManager(), 7, at, 0, LevelHeightAccessor.create(-64, 384), structure.biomes()::contains);
        }

        /** Pours it into {@code level}, over stone, as wide as {@code box}. */
        void pour(ServerLevel level, BoundingBox box) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int x = box.minX(); x <= box.maxX(); x++) {
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    int floor = floor(x, z);
                    for (int y = floor - 3; y <= LEVEL + 20; y++) {
                        BlockState there = (y < floor ? Blocks.STONE : y < LEVEL ? Blocks.WATER : Blocks.AIR).defaultBlockState();
                        if (level.getBlockState(pos.set(x, y, z)) != there) level.setBlock(pos, there, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    }
                }
            }
        }

        /** Builds it as world generation does, a chunk after another, those furthest first or last. */
        void build(ServerLevel level, StructureStart start, boolean backwards) {
            List<ChunkPos> chunks = new ArrayList<>(seen(start));
            for (ChunkPos c : backwards ? chunks.reversed() : chunks) {
                start.placeInChunk(level, level.structureManager(), this, level.getRandom(),
                        new BoundingBox(c.getMinBlockX(), level.getMinBuildHeight(), c.getMinBlockZ(), c.getMaxBlockX(), level.getMaxBuildHeight(), c.getMaxBlockZ()), c);
            }
        }
    }

    /** Takes away what was poured and built there. */
    static void drain(ServerLevel level, BoundingBox box) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                for (int y = LEVEL - 45; y <= LEVEL + 20; y++) if (!level.getBlockState(pos.set(x, y, z)).isAir()) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    /** The chunks the game shows it to: those its box reaches, eight at most from the one it starts in. */
    static List<ChunkPos> seen(StructureStart start) {
        BoundingBox box = start.getBoundingBox();
        return ChunkPos.rangeClosed(start.getChunkPos(), 8).filter(c -> box.intersects(c.getMinBlockX(), c.getMinBlockZ(), c.getMaxBlockX(), c.getMaxBlockZ())).toList();
    }

    /** What the building itself takes up. */
    static BoundingBox box(StructureStart start) {
        return BoundingBox.encapsulatingBoxes(start.getPieces().stream().map(StructurePiece::getBoundingBox).toList()).orElseThrow();
    }

    /** A cell a template writes: where that is, and what. */
    record Cell(BlockPos at, BlockState state) {}

    /** What the building's templates say, each cell where it is in the world. */
    static List<Cell> drawn(ServerLevel level, StructureStart start) {
        List<Cell> cells = new ArrayList<>();
        for (StructurePiece piece : start.getPieces()) {
            PoolElementStructurePiece p = (PoolElementStructurePiece) piece;
            StructureTemplate template = ((SinglePoolElementAccessor) p.getElement()).apoc_facility$template().map(level.getStructureManager()::getOrCreate, t -> t);
            for (StructureTemplate.StructureBlockInfo block : ((StructureTemplateAccessor) template).apoc_facility$palettes().getFirst().blocks()) {
                if (block.state().is(Blocks.JIGSAW)) continue;
                cells.add(new Cell(StructureTemplate.transform(block.pos(), Mirror.NONE, p.getRotation(), BlockPos.ZERO).offset(p.getPosition()), block.state().rotate(p.getRotation())));
            }
        }
        return cells;
    }

    // ----- The ordinary world

    /**
     * A level of the ordinary world with those structures alone, made when a test first asks for it. The game makes its chunks
     * as it makes a player's: on its worldgen threads, step after step, and keeps them on disk.
     */
    @SafeVarargs
    static ServerLevel level(MinecraftServer server, String name, Holder<StructureSet>... sets) {
        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, ApocFacility.id("gametest/" + name));
        ServerLevel there = server.getLevel(dimension);
        if (there != null) return there;
        RegistryAccess access = server.registryAccess();
        NoiseBasedChunkGenerator land = land(access);
        WorldData data = server.getWorldData();
        LevelStorageSource.LevelStorageAccess storage = get(MinecraftServer.class, server, "storageSource", LevelStorageSource.LevelStorageAccess.class);
        // An earlier run's is still on the disk, with the holes that run made in it.
        try {
            FileUtils.deleteDirectory(storage.getDimensionPath(dimension).toFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ServerLevel level = new ServerLevel(server, get(MinecraftServer.class, server, "executor", Executor.class), storage,
                new DerivedLevelData(data, data.overworldData()), dimension, new LevelStem(access.registryOrThrow(Registries.DIMENSION_TYPE).getHolderOrThrow(BuiltinDimensionTypes.OVERWORLD), land),
                LoggerChunkProgressListener.createFromGameruleRadius(0), false, 0, List.of(), false, null);
        set(ChunkMap.class, level.getChunkSource().chunkMap, "chunkGeneratorState",
                ChunkGeneratorStructureState.createForFlat(level.getChunkSource().randomState(), level.getSeed(), land.getBiomeSource(), Stream.of(sets)));
        server.forgeGetWorldMap().put(dimension, level);
        server.markWorldsDirty();
        return level;
    }

    static NoiseBasedChunkGenerator land(RegistryAccess access) {
        return new NoiseBasedChunkGenerator(MultiNoiseBiomeSource.createFromPreset(access.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)), access.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD));
    }

    /** Has the game make those chunks, whole. A GameTest server's world is to have no structures; while these are made it is. */
    static void make(ServerLevel level, List<ChunkPos> chunks) {
        WorldData data = level.getServer().getWorldData();
        WorldOptions was = data.worldGenOptions();
        set(PrimaryLevelData.class, data, "worldOptions", was.withStructures(true));
        // The features ask what the level was told when it was made.
        set(StructureManager.class, level.structureManager(), "worldOptions", data.worldGenOptions());
        try {
            chunks.forEach(c -> level.setChunkForced(c.x, c.z, true));
            chunks.forEach(c -> level.getChunk(c.x, c.z));
        } finally {
            set(PrimaryLevelData.class, data, "worldOptions", was);
        }
    }

    private static void set(Class<?> of, Object on, String field, Object value) {
        try {
            Field f = of.getDeclaredField(field);
            f.setAccessible(true);
            f.set(on, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static <T> T get(Class<?> of, Object from, String field, Class<T> type) {
        try {
            Field f = of.getDeclaredField(field);
            f.setAccessible(true);
            return type.cast(f.get(from));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
