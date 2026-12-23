package dev.apoc.land.place;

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
 * any thread may use it; each keeps the heights it has asked for to itself.
 */
public record Source(RegistryAccess access, ChunkGenerator generator, RandomState noise, StructureTemplateManager templates, long seed, LevelHeightAccessor heights, ThreadLocal<Heights> asked) {
    private Source(RegistryAccess access, ChunkGenerator generator, RandomState noise, StructureTemplateManager templates, long seed, LevelHeightAccessor heights) {
        this(access, generator, noise, templates, seed, LevelHeightAccessor.create(heights.getMinBuildHeight(), heights.getHeight()),
                ThreadLocal.withInitial(() -> generator instanceof NoiseBasedChunkGenerator of ? new Heights(noise, of) : null));
    }

    public static Source of(ServerLevel level) {
        return new Source(level.registryAccess(), level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level.getStructureManager(), level.getChunkSource().getGeneratorState().getLevelSeed(), level);
    }

    static Source of(Structure.GenerationContext c) {
        return new Source(c.registryAccess(), c.chunkGenerator(), c.randomState(), c.structureTemplateManager(), c.seed(), c.heightAccessor());
    }

    /** What this thread knows of the heights of a world of noise; null for another. */
    Heights known() {
        Heights known = asked.get();
        if (known != null) known.clear();
        return known;
    }

    /** What the biome is there, as from the sky: no cave is so high up. */
    Holder<Biome> biome(int x, int z) {
        return generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(heights.getMaxBuildHeight() - 1), QuartPos.fromBlock(z), noise.sampler());
    }
}
