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
import mcjty.lostcities.setup.Config;
import mcjty.lostcities.setup.Registration;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.LostCityFeature;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * The towns as the other mods ask after them: what The Lost Cities itself goes by when it builds them, asked through its
 * own things of the level. A structure being sited has only its level's generator, so the levels are kept by theirs: each
 * has one of its own.
 */
public final class Towns implements TownQuery {
    private static final Map<ChunkGenerator, ServerLevel> LEVELS = new ConcurrentHashMap<>();
    /** Where a town is looked for land besides its centre, as parts of its radius: it is a round thing, but for the sea and the hills. */
    private static final double[] LOOK = {0.3, 0.6};

    /**
     * As a level loads, before anything is asked of it. What The Lost Cities has of the overworld by then is of the world
     * played before, if a chunk of that was made after its player had left: with the seed of that one, it is thrown away.
     */
    public static void loaded(ServerLevel level) {
        if (level.dimension() == Level.OVERWORLD) LostCityFeature.globalDimensionInfoDirtyCounter++;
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

    /**
     * As The Lost Cities plans them, which is before any chunk is built. It plans on threads of its own, and those end when it
     * throws away what it has of a level: so it is kept from that until it has answered.
     */
    @Override
    public boolean isRoad(ChunkGenerator generator, ChunkPos chunk) {
        ServerLevel level = LEVELS.get(generator);
        return level != null && Registration.LOSTCITY_FEATURE.get().runWithDimensionInfo(level, of -> BuildingInfo.hasHighway(new ChunkCoord(of.getType(), chunk.x, chunk.z), of, of.getProfile()));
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
        BuildingInfo info = Lot.plan(level, of, chunk);
        return building(info, chunk).filter(b -> !village(level, b));
    }

    /** The building The Lost Cities means to put on the chunk. */
    public static Optional<Building> building(BuildingInfo info, ChunkPos chunk) {
        if (!info.isCity || !info.hasBuilding) return Optional.empty();
        ILostCityMultiBuilding several = info.multiBuilding;
        MultiPos part = info.multiBuildingPos;
        return Optional.of(several == null || part.isSingle() ? new Building(info.buildingType.getId(), chunk, 1, 1)
                : new Building(several.getId(), new ChunkPos(chunk.x - part.x(), chunk.z - part.z()), several.getDimX(), several.getDimZ()));
    }

    /**
     * Whether The Lost Cities left the lot bare for a village on it or, where it would level the ground, next to it. It sees
     * one only while it makes the chunk and has forgotten it some minutes later; the chunks have it for good.
     */
    private static boolean village(ServerLevel level, Building lot) {
        if (!Config.AVOID_VILLAGES.get()) return false;
        int by = Config.AVOID_FLATTENING.get() || Config.AVOID_VILLAGES_ADJACENT.get() ? 1 : 0;
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        ChunkPos corner = lot.corner();
        return ChunkPos.rangeClosed(new ChunkPos(corner.x - by, corner.z - by), new ChunkPos(corner.x + lot.width() - 1 + by, corner.z + lot.depth() - 1 + by)).anyMatch(c -> {
            ChunkAccess chunk = level.getChunk(c.x, c.z, ChunkStatus.STRUCTURE_REFERENCES, false);
            return chunk != null && chunk.getAllReferences().entrySet().stream().anyMatch(e -> !e.getValue().isEmpty() && structures.wrapAsHolder(e.getKey()).is(StructureTags.VILLAGE));
        });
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
