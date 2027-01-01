package dev.apoc.instance.world;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.blueprint.Blueprint;
import dev.apoc.instance.blueprint.Drawing;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Generates nothing but the ground, if there is to be one, and the buildings that stand on the plots ({@link #stand}): what of one is in a chunk is written
 * as the chunk is made, off the server's thread, and lit with it. (The trial of 2026-12-26: 100 chunks in 0.2 to 0.6 s
 * without holding the server up; set down block by block afterwards, everyone stands still for 0.3 to 0.5 s.)
 */
public final class PlotGenerator extends ChunkGenerator {
    public static final MapCodec<PlotGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome),
            BlockState.CODEC.listOf().optionalFieldOf("ground", List.of()).forGetter(g -> g.ground)).apply(i, i.stable(PlotGenerator::new)));
    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> GENERATORS = DeferredRegister.create(Registries.CHUNK_GENERATOR, ApocInstance.MODID);

    static {
        GENERATORS.register("plots", () -> CODEC);
    }

    /**
     * A building on its plot.
     *
     * @param corner the chunk it begins at
     */
    public record Standing(ServerLevel level, Plot plot, ChunkPos corner, CompletableFuture<Blueprint> blueprint) {}

    private final Holder<Biome> biome;
    /** What lies everywhere, whether a building stands there or not, from below; its last layer where a building has its lowest. Empty for nothing. */
    private final List<BlockState> ground;
    /** By the squares of the grid ({@link Plot#square}); read by the threads that make chunks. */
    private final Map<Long, Standing> standing = new ConcurrentHashMap<>();

    public PlotGenerator(Holder<Biome> biome, List<BlockState> ground) {
        super(new FixedBiomeSource(biome));
        this.biome = biome;
        this.ground = ground;
    }

    public static void register(IEventBus modBus) {
        GENERATORS.register(modBus);
    }

    /** From now on {@code building} is what the chunks of its plot are made with. */
    public void stand(Standing building) {
        building.plot().squares().forEach(square -> standing.put(square, building));
    }

    /** The chunks of {@code plot} are empty from now on. */
    public void clear(Plot plot) {
        plot.squares().forEach(standing::remove);
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < ground.size(); i++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            chunk.setBlockState(at.set(chunk.getPos().getMinBlockX() + x, Drawing.FOOT + 1 - ground.size() + i, chunk.getPos().getMinBlockZ() + z), ground.get(i), false);
        }
        Standing here = standing.get(Plot.square(chunk.getPos()));
        if (here == null) return CompletableFuture.completedFuture(chunk);
        return here.blueprint().handleAsync((blueprint, failed) -> {
            if (blueprint != null) blueprint.fill(here.level(), chunk, here.corner());
            return chunk;
        }, Util.backgroundExecutor());
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState random, long seed) {
        return ChunkGeneratorStructureState.createForFlat(random, seed, biomeSource, Stream.empty());
    }

    @Override
    public void applyCarvers(WorldGenRegion level, long seed, RandomState random, BiomeManager biomes, StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step) {}

    @Override
    public void buildSurface(WorldGenRegion level, StructureManager structures, RandomState random, ChunkAccess chunk) {}

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {}

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {}

    @Override
    public int getGenDepth() {
        return 256;
    }

    @Override
    public int getSeaLevel() {
        return -63;
    }

    @Override
    public int getMinY() {
        return 0;
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return level.getMinBuildHeight();
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        return new NoiseColumn(level.getMinBuildHeight(), new BlockState[0]);
    }

    @Override
    public void addDebugScreenInfo(List<String> lines, RandomState random, BlockPos pos) {}
}
