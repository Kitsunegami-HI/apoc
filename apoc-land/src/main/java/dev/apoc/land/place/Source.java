package dev.apoc.land.place;

import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedDeque;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * What the plan of a level is worked out of: what the game gives a structure that looks for its place. None of it changes, and
 * any thread may use it.
 *
 * @param idle what is known of the heights and nobody asks just now, that used last in front
 */
public record Source(RegistryAccess access, ChunkGenerator generator, RandomState noise, StructureTemplateManager templates, long seed, LevelHeightAccessor heights, Deque<Heights> idle) {
    private Source(RegistryAccess access, ChunkGenerator generator, RandomState noise, StructureTemplateManager templates, long seed, LevelHeightAccessor heights) {
        this(access, generator, noise, templates, seed, LevelHeightAccessor.create(heights.getMinBuildHeight(), heights.getHeight()), new ConcurrentLinkedDeque<>());
    }

    public static Source of(ServerLevel level) {
        return new Source(level.registryAccess(), level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level.getStructureManager(), level.getChunkSource().getGeneratorState().getLevelSeed(), level);
    }

    static Source of(Structure.GenerationContext c) {
        return new Source(c.registryAccess(), c.chunkGenerator(), c.randomState(), c.structureTemplateManager(), c.seed(), c.heightAccessor());
    }

    /**
     * What tells the heights of a world of noise, for the one who takes it alone until he gives it {@link #back}; null for
     * another world. So there are only as many as ask at once: the game makes its chunks on any of its threads in turn, and one
     * for each of these would keep hundreds of megabytes.
     */
    Heights lend() {
        if (!(generator instanceof NoiseBasedChunkGenerator of)) return null;
        Heights its = idle.pollFirst();
        return its != null ? its : new Heights(noise, of);
    }

    void back(Heights its) {
        if (its == null) return;
        its.clear();
        idle.addFirst(its);
    }

    /** What the biome is there, as from the sky: no cave is so high up. */
    Holder<Biome> biome(int x, int z) {
        return generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(heights.getMaxBuildHeight() - 1), QuartPos.fromBlock(z), noise.sampler());
    }
}
