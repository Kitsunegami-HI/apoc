package dev.apoc.city.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.TownProfile;
import dev.apoc.city.lost.Towns;
import dev.apoc.lib.service.TownQuery;
import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.Executor;
import mcjty.lostcities.config.LostCityProfile;
import mcjty.lostcities.config.ProfileSetup;
import mcjty.lostcities.setup.Config;
import mcjty.lostcities.worldgen.DefaultDimensionInfo;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LoggerChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import org.slf4j.Logger;

/**
 * Levels of ordinary land beside the GameTests' flat one, of the same seed (0), with our towns in them, and the town
 * nearest the middle of one. Made when a test first asks for it: what is generated there is what a player would find.
 */
final class TestTown {
    private static final Logger LOG = LogUtils.getLogger();

    /** How many chunks of land one with some land has. */
    private static final int LEAST = 250;

    private TestTown() {}

    /** With the towns of the profile we ship. */
    static ServerLevel level(MinecraftServer server) {
        return level(server, "gametest/town_ap", TownProfile.NAME);
    }

    /**
     * The same once more, with nothing of it generated yet. The Lost Cities goes by the dimension's name as well as the
     * seed: this one's has the same hash, and it is given the first one's plans of streets and highways.
     */
    static ServerLevel again(MinecraftServer server) {
        ServerLevel level = level(server, "gametest/town_c2", TownProfile.NAME);
        try {
            for (String planner : List.of("streetPlanner", "highwayPlanner", "highwayPlanningService")) {
                Field plan = DefaultDimensionInfo.class.getDeclaredField(planner);
                plan.setAccessible(true);
                plan.set(Towns.of(level), plan.get(Towns.of(level(server))));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return level;
    }

    /**
     * With those of a profile of its own: ours, but for its world style, {@code apoc_city:gametest/<style>}, and with no ring of
     * works and fields round a town. That of the fronts is for planning only: its houses go by the biome, which The Lost Cities
     * 8.4.12 fails at as it makes a chunk (it asks about the lots two chunks on, where there are no biomes yet).
     */
    static ServerLevel styled(MinecraftServer server, String style) {
        LostCityProfile profile = new LostCityProfile("gametest_" + style, ProfileSetup.STANDARD_PROFILES.get(TownProfile.NAME).toJson(false).toString());
        profile.setWorldStyle(ApocCity.id("gametest/" + style).toString());
        profile.CITY_STYLE_THRESHOLD = -1;
        ProfileSetup.STANDARD_PROFILES.putIfAbsent(profile.getName(), profile);
        return level(server, "gametest/" + style, profile.getName());
    }

    private static ServerLevel level(MinecraftServer server, String name, String profile) {
        ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, ApocCity.id(name));
        ServerLevel level = server.getLevel(dimension);
        if (level == null) level = make(server, dimension);
        // The Lost Cities forgets it with all else it has of its levels, which it does once it is asked again after a test had it told to.
        Towns.of(server.overworld());
        Config.registerLostCityDimension(level, dimension, profile);
        return level;
    }


    private static ServerLevel make(MinecraftServer server, ResourceKey<Level> dimension) {
        RegistryAccess access = server.registryAccess();
        NoiseBasedChunkGenerator land = new NoiseBasedChunkGenerator(MultiNoiseBiomeSource.createFromPreset(access.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)), access.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD));
        WorldData data = server.getWorldData();
        ServerLevel level = new ServerLevel(server, of(server, "executor", Executor.class), of(server, "storageSource", LevelStorageSource.LevelStorageAccess.class),
                new DerivedLevelData(data, data.overworldData()), dimension, new LevelStem(access.registryOrThrow(Registries.DIMENSION_TYPE).getHolderOrThrow(BuiltinDimensionTypes.OVERWORLD), land),
                LoggerChunkProgressListener.createFromGameruleRadius(0), false, 0, List.of(), false, null);
        server.forgeGetWorldMap().put(dimension, level);
        server.markWorldsDirty();
        Towns.loaded(level);
        return level;
    }

    /** The town most tests look at. */
    static TownQuery.Town nearest(ServerLevel level) {
        return large(level, 0);
    }

    /** The {@code n}th from the middle of those with some land: others have little but sea, or a mountain. */
    static TownQuery.Town large(ServerLevel level, int n) {
        TownQuery.Town town = TownQuery.get().towns(level, ChunkPos.ZERO, 200).stream().filter(t -> land(level, t).size() >= LEAST).skip(n).findFirst().orElseThrow();
        LOG.info("The town looked at: {} ({}), radius {}", town.name().getString(), town.id(), town.radius());
        return town;
    }

    /** The chunks of a town. */
    static List<ChunkPos> land(ServerLevel level, TownQuery.Town town) {
        return ChunkPos.rangeClosed(town.centre(), town.radius() / 16 + 1).filter(c -> TownQuery.get().town(level, c).filter(t -> t.id().equals(town.id())).isPresent()).toList();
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
