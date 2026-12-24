package dev.apoc.city.lost;

import javax.annotation.Nullable;
import mcjty.lostcities.setup.Registration;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.GenerationContext;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * What The Lost Cities made of a chunk, for what goes over it afterwards.
 *
 * @param town     whether it is town land, and built as such
 * @param building whether a building stands on it
 * @param road     whether a street runs over it
 * @param ground   the height of its streets and ground floors: the first block one stands in is over it
 * @param ruined   whether the building has come down in part
 */
public record Lot(boolean town, boolean building, boolean road, int ground, boolean ruined) {
    private static final Lot NONE = new Lot(false, false, false, 0, false);

    /** The lot at {@code chunk}, asked as {@code level} is generated; no town where The Lost Cities builds nothing. */
    public static Lot of(WorldGenLevel level, @Nullable IDimensionInfo of, ChunkPos chunk) {
        if (of == null || !town(of, chunk)) return NONE;
        BuildingInfo info = plan(level, of, chunk);
        if (!info.isCity) return NONE;
        return new Lot(true, info.hasBuilding, info.doesRoadExtendTo(), info.getCityGroundLevel(), info.hasBuilding && (info.getRuinLevel() >= 0 || !info.getExplosions().isEmpty()));
    }

    /**
     * What The Lost Cities means to put on the chunk. A building's data may go by the biome, which is looked up in {@code
     * level}, as it does itself while it builds; else it would be in whatever level any thread was last at.
     */
    public static BuildingInfo plan(WorldGenLevel level, IDimensionInfo of, ChunkPos chunk) {
        try (GenerationContext.Scope ignored = GenerationContext.open(level, of.getSeed(), of.getType(), chunk.x, chunk.z)) {
            return BuildingInfo.getBuildingInfo(new ChunkCoord(of.getType(), chunk.x, chunk.z), of);
        }
    }

    /** Whether the chunk is town land; a village on it, or anything else The Lost Cities leaves a lot bare for, does not count. */
    public static boolean town(IDimensionInfo of, ChunkPos chunk) {
        return Towns.land(of, chunk.x, chunk.z);
    }

    /** What The Lost Cities has of the level a chunk is generated in; null where it builds nothing. */
    @Nullable
    public static IDimensionInfo info(WorldGenLevel level) {
        return Registration.LOSTCITY_FEATURE.get().getDimensionInfo(level);
    }

    /** Whether all that is generated in {@code chunk} before anybody walks there is there already. */
    public static boolean done(WorldGenRegion region, ChunkPos chunk) {
        return region.getChunk(chunk.x, chunk.z, ChunkStatus.EMPTY).getPersistedStatus().isOrAfter(ChunkStatus.FEATURES);
    }
}
