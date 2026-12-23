package dev.apoc.city.lost;

import mcjty.lostcities.varia.ChunkCoord;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.GenerationStep;

/**
 * Where a lone building between the towns may stand. The Lost Cities keeps them off its own towns and highways and knows of
 * nothing else; the structures of the world are set in the chunk before it is built, so each chunk is asked. That is enough
 * for buildings of one chunk only.
 */
public final class Wayside {
    private Wayside() {}

    public static boolean free(WorldGenLevel level, ChunkCoord at) {
        if (KeepOff.here(level.getSeed(), at.chunkX(), at.chunkZ())) return false;
        return bare(level.getChunk(at.chunkX(), at.chunkZ()));
    }

    /** Whether nothing of the world's own is to be built on the ground of a chunk. */
    public static boolean bare(ChunkAccess chunk) {
        return chunk.getAllReferences().entrySet().stream().noneMatch(e -> !e.getValue().isEmpty() && e.getKey().step() == GenerationStep.Decoration.SURFACE_STRUCTURES);
    }
}
