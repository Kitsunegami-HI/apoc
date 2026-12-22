package dev.apoc.city.lost;

import dev.apoc.lib.region.RegionPos;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Where no town may be: round the middle of every region, where the ark goes when it is sent to one and has its camp set
 * up, and round the world's spawn, where it is at first. A region's middle is geometry; the spawn is taken where the
 * world itself looks for one first, which the seed alone tells, so that the answer is the same before there is a world to
 * ask and ever after. The highways between towns keep off as well: they run along the rows and columns of their hubs, so
 * no hub is on one that crosses a middle.
 */
public final class KeepOff {
    /** Half of what the camp takes, in blocks: 45 across, and the slope round it. */
    private static final int CAMP = 23 + 12;
    /** How far The Lost Cities eases the ground down round a town, in blocks. */
    private static final int EASED = 32;
    /** The same round the spawn, in chunks: the world looks up to five chunks off for a place to stand. */
    private static final int SPAWN = 8;

    /** Where the world of each seed looks for its spawn first. */
    private static final Map<Long, ChunkPos> SPAWNS = new ConcurrentHashMap<>();

    private KeepOff() {}

    /** As the overworld loads, before anything of it is generated. */
    public static void loaded(ServerLevel level) {
        if (level.dimension() == Level.OVERWORLD) spawn(level.getSeed(), level.getChunkSource().randomState());
    }

    public static void spawn(long seed, RandomState noise) {
        SPAWNS.put(seed, new ChunkPos(noise.sampler().findSpawnPosition()));
    }

    /** Whether the chunk is kept off, in the world of {@code seed}. */
    public static boolean here(long seed, int x, int z) {
        int size = RegionPos.sizeChunks();
        if (middle(x, size) && middle(z, size)) return true;
        ChunkPos spawn = SPAWNS.get(seed);
        return spawn != null && Math.abs(x - spawn.x) <= SPAWN && Math.abs(z - spawn.z) <= SPAWN;
    }

    /** Whether a row of chunks (or a column) passes too near the middle of a region {@code size} chunks wide. */
    public static boolean middle(int row, int size) {
        int west = Math.floorMod(row, size) * 16, middle = size * 8;
        return Math.max(west - middle, middle - (west + 16)) < CAMP + EASED;
    }

    /**
     * The nearest row to {@code row} along which a highway crosses no middle and not the spawn, within its planning cell,
     * in which it is the {@code local}th of {@code cell}; itself if there is none.
     */
    public static int road(long seed, int row, int local, int cell, boolean x) {
        for (int off = 0; off < cell; off++) {
            if (local - off >= 0 && clear(seed, row - off, x)) return row - off;
            if (local + off < cell && clear(seed, row + off, x)) return row + off;
        }
        return row;
    }

    private static boolean clear(long seed, int row, boolean x) {
        ChunkPos spawn = SPAWNS.get(seed);
        return !middle(row, RegionPos.sizeChunks()) && (spawn == null || Math.abs(row - (x ? spawn.x : spawn.z)) > SPAWN);
    }
}
