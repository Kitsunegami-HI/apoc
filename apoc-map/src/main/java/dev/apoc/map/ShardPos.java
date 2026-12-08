package dev.apoc.map;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.ChunkPos;

/**
 * One shard of the terrain summary: a square of {@link #SIZE_CHUNKS} by {@link #SIZE_CHUNKS} chunks, stored, sent and
 * cached as a unit. Shard 0,0 starts at block 0,0. Its side is the default region size (32 chunks, 512 blocks) but fixed:
 * a shard is a unit of storage, not a region, so a server that changes its region size keeps its terrain summary.
 */
public record ShardPos(int x, int z) {
    public static final int SIZE_CHUNKS = 32;
    public static final int SIZE_BLOCKS = SIZE_CHUNKS * 16;
    public static final StreamCodec<ByteBuf, ShardPos> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ShardPos::x,
            ByteBufCodecs.VAR_INT, ShardPos::z,
            ShardPos::new);

    public static ShardPos ofBlock(int blockX, int blockZ) {
        return new ShardPos(Math.floorDiv(blockX, SIZE_BLOCKS), Math.floorDiv(blockZ, SIZE_BLOCKS));
    }

    public static ShardPos ofChunk(int chunkX, int chunkZ) {
        return new ShardPos(Math.floorDiv(chunkX, SIZE_CHUNKS), Math.floorDiv(chunkZ, SIZE_CHUNKS));
    }

    public static ShardPos of(ChunkPos chunk) {
        return ofChunk(chunk.x, chunk.z);
    }

    public int minChunkX() {
        return x * SIZE_CHUNKS;
    }

    public int minChunkZ() {
        return z * SIZE_CHUNKS;
    }

    public int minBlockX() {
        return x * SIZE_BLOCKS;
    }

    public int minBlockZ() {
        return z * SIZE_BLOCKS;
    }

    /** Packed the way {@link ChunkPos#asLong} packs chunks. */
    public long asLong() {
        return ChunkPos.asLong(x, z);
    }

    public static ShardPos fromLong(long packed) {
        return new ShardPos(ChunkPos.getX(packed), ChunkPos.getZ(packed));
    }
}
