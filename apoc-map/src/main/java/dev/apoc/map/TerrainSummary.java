package dev.apoc.map;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * The server's way into the terrain summary: a coarse grid of surface heights and map colours, kept per dimension and
 * read only from chunks that exist (surveying never generates a chunk). Server thread only.
 *
 * <p>Which dimensions: the config's {@code dimensions} (the overworld by default) and any a mod adds with
 * {@link #track}. Chunks of those are surveyed as they load and whenever they are saved (config {@code passive}), so
 * pre-generating an area surveys it; {@link #survey} reads an area on demand, for chunks generated before apoc-map was
 * there or in a dimension not tracked passively. Clients get the summary by asking (the map widget does it for them).
 */
public final class TerrainSummary {
    /** The most chunks one {@link #survey} may cover: 256 × 256. */
    public static final int MAX_SURVEY_CHUNKS = 65_536;

    private TerrainSummary() {}

    /** Adds a dimension to the summarised ones, on top of the config, for as long as the game runs. Any thread. */
    public static void track(ResourceKey<Level> dimension) {
        TerrainServer.track(dimension);
    }

    /** Whether a dimension is summarised: surveyed passively, and its summary sent to clients that ask. */
    public static boolean tracked(ResourceKey<Level> dimension) {
        return TerrainServer.tracked(dimension);
    }

    /**
     * Surveys every chunk from {@code from} to {@code to} (both corners included) that exists, a share each tick: loaded
     * chunks on the main thread within the config's time budget, the others from their saved data on a background
     * thread. Chunks that do not exist, or have not finished generating, are counted and left alone. Also makes the
     * level's dimension {@linkplain #track tracked}, so clients may ask for what was surveyed.
     *
     * @return completes on the server thread once every chunk is done; cancelled if the server stops first
     * @throws IllegalArgumentException if the area holds more than {@link #MAX_SURVEY_CHUNKS} chunks
     */
    public static CompletableFuture<SurveyReport> survey(ServerLevel level, ChunkPos from, ChunkPos to) {
        long chunks = (long) (Math.abs(from.x - to.x) + 1) * (Math.abs(from.z - to.z) + 1);
        if (chunks > MAX_SURVEY_CHUNKS) throw new IllegalArgumentException(chunks + " chunks; at most " + MAX_SURVEY_CHUNKS + " at a time");
        track(level.dimension());
        return TerrainServer.survey(level).survey(from, to);
    }

    /** Whether a chunk has been surveyed (a landing may only pick surveyed ground). */
    public static boolean surveyed(ServerLevel level, ChunkPos chunk) {
        if (!TerrainServer.survey(level).store().has(ShardPos.of(chunk))) return false;
        TerrainShard shard = TerrainServer.shard(level, ShardPos.of(chunk));
        return shard != null && shard.surveyed(chunk.x, chunk.z);
    }

    /** The share of the chunks from {@code from} to {@code to} (corners included) that have been surveyed, 0–1. */
    public static float coverage(ServerLevel level, ChunkPos from, ChunkPos to) {
        int minX = Math.min(from.x, to.x), maxX = Math.max(from.x, to.x), minZ = Math.min(from.z, to.z), maxZ = Math.max(from.z, to.z);
        long all = (long) (maxX - minX + 1) * (maxZ - minZ + 1), surveyed = 0;
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                TerrainShard shard = TerrainServer.shard(level, ShardPos.ofChunk(x, z));
                if (shard != null && shard.surveyed(x, z)) surveyed++;
            }
        }
        return surveyed / (float) all;
    }

    /** The finest sample covering a block column, if its chunk has been surveyed. */
    public static Optional<TerrainSample> sampleAt(ServerLevel level, int blockX, int blockZ) {
        TerrainShard shard = TerrainServer.shard(level, ShardPos.ofBlock(blockX, blockZ));
        return shard == null ? Optional.empty() : Optional.ofNullable(shard.sampleAt(blockX, blockZ));
    }

    /** A whole shard at a level of detail (0 finest), or null if nothing in it has been surveyed. */
    @Nullable
    public static TerrainTile tile(ServerLevel level, ShardPos pos, int lod) {
        TerrainShard shard = TerrainServer.shard(level, pos);
        return shard == null ? null : shard.tile(lod);
    }

    /**
     * The estimated terrain of a shard at a level of detail ({@link TerrainEstimate#FINEST_LOD} or coarser): worked out
     * from the level's world generator on apoc-map's background thread, generating nothing. Completes on that thread;
     * fails if the level's terrain is not estimated (a generator that is neither noise nor flat).
     */
    public static CompletableFuture<TerrainTile> estimate(ServerLevel level, ShardPos pos, int lod) {
        TerrainTile.checkLod(lod);
        if (lod < TerrainEstimate.FINEST_LOD) throw new IllegalArgumentException("level of detail " + lod + " is not estimated");
        return TerrainServer.estimate(level).tile(pos, lod);
    }

    /**
     * As {@link #estimate}, worked out now on the calling thread (any thread: everything it reads is safe off the main
     * thread). For tests and tools; clients' estimates go through the background thread and its budget.
     */
    public static TerrainTile estimateNow(ServerLevel level, ShardPos pos, int lod) {
        TerrainTile.checkLod(lod);
        return TerrainServer.estimate(level).compute(pos, lod);
    }

    /** What estimating has cost in a level so far, for logs: tiles, columns, density samples and time. */
    public static String estimateCosts(ServerLevel level) {
        TerrainEstimate e = TerrainServer.estimate(level);
        return e.kind() + ": " + e.costs();
    }

    /** Chunks waiting to be surveyed in a level (queued or being read). */
    public static int pending(ServerLevel level) {
        return TerrainServer.survey(level).pending();
    }
}
