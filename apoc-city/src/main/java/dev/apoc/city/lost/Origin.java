package dev.apoc.city.lost;

import javax.annotation.Nullable;
import mcjty.lostcities.LostCities;
import mcjty.lostcities.worldgen.LostCityFeature;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.neoforged.neoforge.common.Tags;

/**
 * Building the chunk a feature is placed in, in a region that is of another. The game generates chunk by chunk, each the
 * middle of its own region, and there The Lost Cities may ask the region for its middle, as it does. Distant Horizons
 * generates many chunks in one region: they would all be told to build the one in the middle, and the others be left bare.
 */
public final class Origin {
    /** The chunk being built on this thread, where it is not its region's middle. */
    private static final ThreadLocal<ChunkPos> AT = new ThreadLocal<>();

    private Origin() {}

    /** Whether the feature is placed in a chunk that is not the middle of the region. */
    public static boolean elsewhere(FeaturePlaceContext<?> context) {
        return context.level() instanceof WorldGenRegion region && !region.getCenter().equals(new ChunkPos(context.origin()));
    }

    /** What the feature does in such a chunk: as it does in the middle one. */
    public static boolean place(LostCityFeature feature, FeaturePlaceContext<?> context) {
        WorldGenRegion region = (WorldGenRegion) context.level();
        ChunkPos at = new ChunkPos(context.origin());
        ChunkPos before = AT.get();
        AT.set(at);
        try {
            return feature.runWithDimensionInfo(region, of -> {
                if (region.getBiome(at.getMiddleBlockPosition(60)).is(Tags.Biomes.IS_VOID)) return false;
                try {
                    of.getFeature().generate(region, region.getChunk(at.x, at.z));
                } catch (RuntimeException e) {
                    LostCities.getLogger().error("Error generating chunk {},{}: {}", at.x, at.z, e.getMessage(), e);
                }
                return true;
            });
        } finally {
            set(before);
        }
    }

    private static void set(@Nullable ChunkPos at) {
        if (at == null) AT.remove();
        else AT.set(at);
    }

    /** The chunk whose neighbours are held: the one being built, not the region's middle ({@code x}). */
    public static int x(int x) {
        ChunkPos at = AT.get();
        return at == null ? x : at.x;
    }

    public static int z(int z) {
        ChunkPos at = AT.get();
        return at == null ? z : at.z;
    }
}
