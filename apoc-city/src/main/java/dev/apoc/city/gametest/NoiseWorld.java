package dev.apoc.city.gametest;

import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.KeepOff;
import dev.apoc.city.lost.Land;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import mcjty.lostcities.config.LostCityProfile;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.ChunkHeightmap;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.LostCityTerrainFeature;
import mcjty.lostcities.worldgen.highway.ApproximateCityPotential;
import mcjty.lostcities.config.HighwayGenerationMode;
import mcjty.lostcities.worldgen.highway.HighwayPlannerSettings;
import mcjty.lostcities.worldgen.highway.HighwayPlanningService;
import mcjty.lostcities.worldgen.highway.IntercityHighwayPlanner;
import mcjty.lostcities.worldgen.lost.City;
import mcjty.lostcities.worldgen.lost.cityassets.AssetRegistries;
import mcjty.lostcities.worldgen.lost.cityassets.WorldStyle;
import mcjty.lostcities.worldgen.street.HierarchicalStreetPlanner;
import mcjty.lostcities.config.StreetGenerationMode;
import mcjty.lostcities.worldgen.street.StreetPlannerSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * The ordinary overworld of any seed, as far as The Lost Cities asks a level to decide where its towns are: heights and
 * biomes from the noise, no chunks. The GameTests' own world is flat and far below any town.
 */
final class NoiseWorld implements IDimensionInfo, Land.Keeper {
    private static final LevelHeightAccessor HEIGHTS = LevelHeightAccessor.create(-64, 384);

    private static final AtomicInteger MADE = new AtomicInteger();

    private final ServerLevel registries;
    private final long seed;
    private final ResourceKey<Level> type;
    private final LostCityProfile profile;
    private final WorldStyle style;
    private final NoiseBasedChunkGenerator generator;
    private final RandomState noise;
    private final HierarchicalStreetPlanner streets;
    private final IntercityHighwayPlanner highways;
    private final Map<Long, Integer> heights = new ConcurrentHashMap<>();
    private final Land land = new Land();

    NoiseWorld(ServerLevel level, long seed, LostCityProfile profile) {
        this.registries = level;
        this.seed = seed;
        // The Lost Cities keeps what it worked out by the dimension: each of these has its own.
        this.type = ResourceKey.create(Registries.DIMENSION, ApocCity.id("gametest/noise_" + MADE.incrementAndGet()));
        this.profile = profile;
        this.style = AssetRegistries.WORLDSTYLES.get(level, profile.getWorldStyle());
        RegistryAccess access = level.registryAccess();
        Holder<NoiseGeneratorSettings> settings = access.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
        this.generator = new NoiseBasedChunkGenerator(MultiNoiseBiomeSource.createFromPreset(access.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)), settings);
        this.noise = RandomState.create(settings.value(), access.lookupOrThrow(Registries.NOISE), seed);
        KeepOff.spawn(seed, noise);
        this.streets = new HierarchicalStreetPlanner(seed, type.location().toString(), StreetPlannerSettings.fromProfile(profile));
        this.highways = new IntercityHighwayPlanner(seed, type.location().toString(), HighwayPlannerSettings.fromProfile(profile),
                new ApproximateCityPotential(seed, profile, (x, z, potential) -> potential <= 1.0E-4F ? potential : City.getCityFactor(new ChunkCoord(type, x, z), this, profile), Float.NaN));
    }

    BlockPos spawn() {
        return noise.sampler().findSpawnPosition();
    }

    @Override
    public Land apoc_city$land() {
        return land;
    }

    @Override
    public ChunkHeightmap getHeightmap(int x, int z) {
        // One height for each square of three by three chunks, as The Lost Cities samples it.
        int sx = Math.floorDiv(x, 3) * 3 + 1, sz = Math.floorDiv(z, 3) * 3 + 1;
        ChunkHeightmap map = new ChunkHeightmap(profile.LANDSCAPE_TYPE, profile.GROUNDLEVEL);
        map.update(heights.computeIfAbsent((long) sx << 32 ^ sz & 0xFFFFFFFFL,
                k -> generator.getBaseHeight(sx * 16 + 8, sz * 16 + 8, Heightmap.Types.OCEAN_FLOOR_WG, HEIGHTS, noise)));
        return map;
    }

    /** Brings the ground down to that of a town, as The Lost Cities does round one in the table it goes by itself. */
    void flatten(int x, int z) {
        heights.put((long) (Math.floorDiv(x, 3) * 3 + 1) << 32 ^ (Math.floorDiv(z, 3) * 3 + 1) & 0xFFFFFFFFL, profile.GROUNDLEVEL);
    }

    @Override
    public ChunkHeightmap getHeightmap(ChunkCoord chunk) {
        return getHeightmap(chunk.chunkX(), chunk.chunkZ());
    }

    @Override
    public Holder<Biome> getBiome(BlockPos pos) {
        return generator.getBiomeSource().getNoiseBiome(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2, noise.sampler());
    }

    /** Only for the data it holds. */
    @Override
    public WorldGenLevel getWorld() {
        return registries;
    }

    @Override
    public void setWorld(WorldGenLevel world) {}

    @Override
    public long getSeed() {
        return seed;
    }

    @Override
    public ResourceKey<Level> getType() {
        return type;
    }

    @Override
    public ResourceKey<Level> dimension() {
        return type;
    }

    @Override
    public LostCityProfile getProfile() {
        return profile;
    }

    @Override
    public LostCityProfile getOutsideProfile() {
        return null;
    }

    @Override
    public WorldStyle getWorldStyle() {
        return style;
    }

    @Override
    public StreetGenerationMode getStreetGenerationMode() {
        return StreetGenerationMode.HIERARCHICAL_GRID_V1;
    }

    @Override
    public HighwayGenerationMode getHighwayGenerationMode() {
        return HighwayGenerationMode.INTERCITY_NETWORK_V1;
    }

    @Override
    public IntercityHighwayPlanner getHighwayPlanner() {
        return highways;
    }

    @Override
    public HighwayPlanningService getHighwayPlanningService() {
        throw new UnsupportedOperationException("asked of its planner itself");
    }

    @Override
    public HierarchicalStreetPlanner getStreetPlanner() {
        return streets;
    }

    @Override
    public Random getRandom() {
        return new Random(seed);
    }

    @Override
    public LostCityTerrainFeature getFeature() {
        throw new UnsupportedOperationException("nothing is built here");
    }
}
