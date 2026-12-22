package dev.apoc.city.lost;

import dev.apoc.city.town.TownNames;
import dev.apoc.lib.service.TownQuery;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import mcjty.lostcities.api.ILostCityMultiBuilding;
import mcjty.lostcities.api.MultiPos;
import mcjty.lostcities.setup.Registration;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;

/**
 * The towns as the other mods ask after them: what The Lost Cities itself goes by when it builds them, asked through its
 * own things of the level. A structure being sited has only its level's generator, so the levels are kept by theirs: each
 * has one of its own.
 */
public final class Towns implements TownQuery {
    private static final Map<ChunkGenerator, ServerLevel> LEVELS = new ConcurrentHashMap<>();
    /** Where a town is looked for land besides its centre, as parts of its radius: it is a round thing, but for the sea and the hills. */
    private static final double[] LOOK = {0.3, 0.6};

    public static void loaded(ServerLevel level) {
        LEVELS.put(level.getChunkSource().getGenerator(), level);
    }

    public static void unloaded(ServerLevel level) {
        LEVELS.remove(level.getChunkSource().getGenerator(), level);
    }

    /** What The Lost Cities has of the level; null where it builds nothing. */
    @Nullable
    public static IDimensionInfo of(ServerLevel level) {
        return Registration.LOSTCITY_FEATURE.get().getDimensionInfo(level);
    }

    @Override
    public boolean isTown(ServerLevel level, ChunkPos chunk) {
        IDimensionInfo of = of(level);
        return of != null && land(of, chunk.x, chunk.z);
    }

    @Override
    public boolean isTown(ChunkGenerator generator, ChunkPos chunk) {
        ServerLevel level = LEVELS.get(generator);
        return level != null && isTown(level, chunk);
    }

    public static boolean land(IDimensionInfo of, int x, int z) {
        ChunkCoord at = new ChunkCoord(of.getType(), x, z);
        return BuildingInfo.isCityRaw(at, of, BuildingInfo.getProfile(at, of));
    }

    @Override
    public Optional<Town> town(ServerLevel level, ChunkPos chunk) {
        IDimensionInfo of = of(level);
        if (of == null || !land(of, chunk.x, chunk.z)) return Optional.empty();
        return Optional.ofNullable(Land.strongest(of, chunk.x, chunk.z)).map(c -> town(of, c));
    }

    private static Town town(IDimensionInfo of, Land.Centre c) {
        return new Town(new ChunkPos(c.x(), c.z()), Math.round(c.radius()), TownNames.of(of.getSeed(), c.x(), c.z(), Math.round(c.radius())));
    }

    @Override
    public Optional<Building> building(ServerLevel level, ChunkPos chunk) {
        IDimensionInfo of = of(level);
        if (of == null || !land(of, chunk.x, chunk.z)) return Optional.empty();
        BuildingInfo info = BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), chunk.x, chunk.z), of);
        if (!info.isCity || !info.hasBuilding) return Optional.empty();
        ILostCityMultiBuilding several = info.multiBuilding;
        MultiPos part = info.multiBuildingPos;
        if (several == null || part.isSingle()) return Optional.of(new Building(info.buildingType.getId(), chunk, 1, 1));
        return Optional.of(new Building(several.getId(), new ChunkPos(chunk.x - part.x(), chunk.z - part.z()), several.getDimX(), several.getDimZ()));
    }

    @Override
    public List<Town> towns(ServerLevel level, ChunkPos around, int chunks) {
        IDimensionInfo of = of(level);
        if (of == null) return List.of();
        List<Land.Centre> found = new ArrayList<>(Land.centres(of, around.x - chunks, around.z - chunks, around.x + chunks, around.z + chunks));
        found.sort(Comparator.comparingLong(c -> square(c.x() - around.x) + square(c.z() - around.z)));
        found.removeIf(c -> !stands(of, c));
        return found.stream().map(c -> town(of, c)).toList();
    }

    private static long square(long n) {
        return n * n;
    }

    /** Whether the town has land, looked for at its centre and in two rings round it. */
    private static boolean stands(IDimensionInfo of, Land.Centre c) {
        if (land(of, c.x(), c.z())) return true;
        for (double part : LOOK) {
            int out = (int) (c.radius() * part / 16);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int x = c.x() + dx * out, z = c.z() + dz * out;
                    if (land(of, x, z) && c.equals(Land.strongest(of, x, z))) return true;
                }
            }
        }
        return false;
    }
}
