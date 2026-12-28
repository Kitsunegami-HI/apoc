package dev.apoc.land.gametest;

import dev.apoc.land.ApocLand;
import dev.apoc.land.look.Look;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LoggerChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.level.storage.WorldData;

/**
 * Levels of ordinary land beside the GameTests' flat one, all of the same seed, made when a test first asks for one: what
 * is generated there is what a player would find. (As in apoc-city; mods do not use each other's classes.)
 */
final class TestLand {
    /** Two that are the same land, to be made in different orders; one with towns in it ({@link StandInTowns}); and two more with the tests' own places ({@link TestPlaces}). */
    static final ResourceKey<Level> ONE = key("one"), OTHER = key("other"), TOWNS = key("towns"), PLACES = key("places"), PLACES_OTHER = key("places_other");

    private TestLand() {}

    private static ResourceKey<Level> key(String name) {
        return ResourceKey.create(Registries.DIMENSION, ApocLand.id("gametest/" + name));
    }

    static ServerLevel level(MinecraftServer server, ResourceKey<Level> dimension) {
        ServerLevel there = server.getLevel(dimension);
        if (there != null) return there;
        RegistryAccess access = server.registryAccess();
        // A GameTest server's world has no structures; these levels are to.
        set(PrimaryLevelData.class, server.getWorldData(), "worldOptions", server.getWorldData().worldGenOptions().withStructures(true));
        NoiseBasedChunkGenerator land = new NoiseBasedChunkGenerator(MultiNoiseBiomeSource.createFromPreset(access.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)), access.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD));
        WorldData data = server.getWorldData();
        ServerLevel level = new ServerLevel(server, of(server, "executor", Executor.class), of(server, "storageSource", LevelStorageSource.LevelStorageAccess.class),
                new DerivedLevelData(data, data.overworldData()), dimension, new LevelStem(access.registryOrThrow(Registries.DIMENSION_TYPE).getHolderOrThrow(BuiltinDimensionTypes.OVERWORLD), land),
                LoggerChunkProgressListener.createFromGameruleRadius(0), false, 0, List.of(), false, null);
        server.forgeGetWorldMap().put(dimension, level);
        server.markWorldsDirty();
        return level;
    }

    /** Kept, as many ask for the same: it is the same in all of these levels. */
    private static final Map<ChunkPos, Holder<Biome>> BIOMES = new HashMap<>();

    /** What the biome near the surface there is, from the noise alone. */
    static Holder<Biome> biome(ServerLevel level, int x, int z) {
        return BIOMES.computeIfAbsent(new ChunkPos(QuartPos.fromBlock(x), QuartPos.fromBlock(z)), q -> level.getUncachedNoiseBiome(q.x, QuartPos.fromBlock(level.getMaxBuildHeight() - 17), q.z));
    }

    /** What our land is of on the edges of its steps where it is steep, and nowhere else. */
    static Set<Block> steep(ServerLevel level) {
        Set<Block> steep = new HashSet<>(), other = new HashSet<>();
        for (Look look : Look.lands(level.registryAccess().registryOrThrow(Look.KEY)).toList()) {
            other.add(look.ground().top().getBlock());
            other.add(look.ground().under().getBlock());
            for (Look.Patch p : look.ground().patches()) (p.where() == Look.Lie.STEEP ? steep : other).add(p.block().getBlock());
        }
        steep.removeAll(other);
        return steep;
    }

    static Look look(ServerLevel level, String name) {
        return level.registryAccess().registryOrThrow(Look.KEY).getOptional(ApocLand.id(name)).orElseThrow();
    }

    /** The chunk nearest the middle of the level with nothing but such biomes for {@code reach} blocks round it. */
    static Optional<ChunkPos> nearest(ServerLevel level, Predicate<Holder<Biome>> such, int reach) {
        int step = 64;
        for (int ring = 0; ring * step <= 12000; ring++) for (int i = -ring; i <= ring; i++) for (int k = -ring; k <= ring; k += Math.abs(i) == ring ? 1 : Math.max(1, 2 * ring)) {
            BlockPos at = new BlockPos(i * step + 8, 0, k * step + 8);
            if (all(level, such, at, reach)) return Optional.of(new ChunkPos(at));
        }
        return Optional.empty();
    }

    private static boolean all(ServerLevel level, Predicate<Holder<Biome>> such, BlockPos at, int reach) {
        if (!such.test(biome(level, at.getX(), at.getZ()))) return false;
        for (int dx = -reach; dx <= reach; dx += 16) for (int dz = -reach; dz <= reach; dz += 16) if (!such.test(biome(level, at.getX() + dx, at.getZ() + dz))) return false;
        return true;
    }

    /** Whether the land there is of that look, one that lies within another or has others in it as well. */
    static boolean is(ServerLevel level, Look look, int x, int z) {
        Registry<Look> all = level.registryAccess().registryOrThrow(Look.KEY);
        Holder<Biome> biome = biome(level, x, z);
        return all.stream().filter(l -> l.biomes().contains(biome)).findFirst().filter(l -> l.in(all, level.getSeed(), x, z) == look).isPresent();
    }

    /** Looks that are woods: there stems stand close to whatever is put there. */
    private static final List<String> WOODS = List.of("mist_wood", "cedar_hills", "cedar_grove", "snow_wood");

    /** Whether there is wood on all four sides of that box. */
    static boolean wooded(ServerLevel level, BoundingBox box) {
        for (int x : new int[] {box.minX() - 12, box.maxX() + 12}) for (int z : new int[] {box.minZ() - 12, box.maxZ() + 12}) if (WOODS.stream().noneMatch(name -> is(level, look(level, name), x, z))) return false;
        return true;
    }

    /** The middle of a stretch of that look, as large as {@code reach} if it is one of the large ones, with whatever lies in it. */
    static ChunkPos middle(ServerLevel level, String name, int reach) {
        Look look = look(level, name);
        return (look.biomes().size() == 0 ? whole(level, name, 24, reach) : nearest(level, look.biomes()::contains, reach)).orElseThrow();
    }

    /** The chunk nearest the middle of the level with nothing but that look for {@code reach} blocks round it: also for one that lies within another, or for one without those that lie in it. */
    static Optional<ChunkPos> whole(ServerLevel level, String name, int reach) {
        return whole(level, name, reach, reach);
    }

    /** @param round so far round it at least there is land of some look, and no river or sea; of a sea, some sea */
    private static Optional<ChunkPos> whole(ServerLevel level, String name, int reach, int round) {
        Registry<Look> looks = level.registryAccess().registryOrThrow(Look.KEY);
        Look look = look(level, name);
        int step = 32;
        for (int ring = 0; ring * step <= 12000; ring++) for (int i = -ring; i <= ring; i++) for (int k = -ring; k <= ring; k += Math.abs(i) == ring ? 1 : Math.max(1, 2 * ring)) {
            int x = i * step + 8, z = k * step + 8;
            boolean all = is(level, look, x, z);
            for (int dx = -reach; dx <= reach && all; dx += 8) for (int dz = -reach; dz <= reach && all; dz += 8) all = is(level, look, x + dx, z + dz);
            if (all && all(level, b -> looks.stream().anyMatch(l -> l.land().isPresent() == look.land().isPresent() && l.biomes().contains(b)), new BlockPos(x, 0, z), round)) return Optional.of(new ChunkPos(x >> 4, z >> 4));
        }
        return Optional.empty();
    }

    /** One after another, a tick apart, and then {@code end}: between two the game lets go of the chunks that were made for the first. */
    static <T> void inTurn(GameTestHelper h, Iterator<T> of, Consumer<T> each, Runnable end) {
        if (!of.hasNext()) {
            end.run();
            return;
        }
        each.accept(of.next());
        h.runAfterDelay(1, () -> inTurn(h, of, each, end));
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

    private static <T> T of(MinecraftServer server, String field, Class<T> type) {
        try {
            Field f = MinecraftServer.class.getDeclaredField(field);
            f.setAccessible(true);
            return type.cast(f.get(server));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
