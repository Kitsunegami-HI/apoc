package dev.apoc.land.place;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * A world's generator to try a structure's place with, not to make chunks: the same land, its heights by {@link Heights}. For
 * one thread. To whoever keeps something by generator it is the one of the world, as for the towns.
 */
final class Quick extends NoiseBasedChunkGenerator {
    private final NoiseBasedChunkGenerator of;
    private final Heights heights;

    private Quick(NoiseBasedChunkGenerator of, Heights heights) {
        super(of.getBiomeSource(), of.generatorSettings());
        this.of = of;
        this.heights = heights;
    }

    /** The generator of {@code source} so, if it is one of noise; else itself. */
    static ChunkGenerator of(Source source) {
        return source.generator() instanceof NoiseBasedChunkGenerator noise ? new Quick(noise, new Heights(source, noise)) : source.generator();
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor in, RandomState noise) {
        return type == Heightmap.Types.OCEAN_FLOOR_WG ? heights.floor(x, z) : heights.surface(x, z);
    }

    @Override
    public boolean equals(Object other) {
        return other == this || other == of;
    }

    @Override
    public int hashCode() {
        return of.hashCode();
    }
}
