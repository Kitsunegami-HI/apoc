package dev.apoc.lib.region;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.ApocConfig;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.ChunkPos;

/**
 * One region: the square of {@link #sizeChunks()} by {@link #sizeChunks()} chunks the surface is cut into (512 blocks
 * by default). Difficulty, loot and events are counted per region. Region 0,0 starts at block 0,0, as chunk 0,0 does.
 */
public record RegionPos(int x, int z) {
    public static final Codec<RegionPos> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("x").forGetter(RegionPos::x),
            Codec.INT.fieldOf("z").forGetter(RegionPos::z)
    ).apply(i, RegionPos::new));
    public static final StreamCodec<ByteBuf, RegionPos> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RegionPos::x,
            ByteBufCodecs.VAR_INT, RegionPos::z,
            RegionPos::new);

    /** The region side in chunks, from the server config ({@code regionSizeChunks}). */
    public static int sizeChunks() {
        return ApocConfig.regionSizeChunks();
    }

    /** The region side in blocks. */
    public static int sizeBlocks() {
        return sizeChunks() * 16;
    }

    public static RegionPos of(BlockPos pos) {
        return ofBlock(pos.getX(), pos.getZ(), sizeChunks());
    }

    public static RegionPos of(ChunkPos chunk) {
        return ofChunk(chunk.x, chunk.z, sizeChunks());
    }

    /** The region of a block column for a given region size; what {@link #of(BlockPos)} uses. */
    public static RegionPos ofBlock(int blockX, int blockZ, int sizeChunks) {
        int side = sizeChunks * 16;
        return new RegionPos(Math.floorDiv(blockX, side), Math.floorDiv(blockZ, side));
    }

    public static RegionPos ofChunk(int chunkX, int chunkZ, int sizeChunks) {
        return new RegionPos(Math.floorDiv(chunkX, sizeChunks), Math.floorDiv(chunkZ, sizeChunks));
    }

    /** The west (smallest x) block column of the region. */
    public int minBlockX() {
        return x * sizeBlocks();
    }

    /** The north (smallest z) block column of the region. */
    public int minBlockZ() {
        return z * sizeBlocks();
    }

    public BlockPos center(int y) {
        int half = sizeBlocks() / 2;
        return new BlockPos(minBlockX() + half, y, minBlockZ() + half);
    }

    public boolean contains(BlockPos pos) {
        return of(pos).equals(this);
    }

    /** Chebyshev distance in regions: 0 for the same region, 1 for the ring around it. */
    public int distance(RegionPos other) {
        return Math.max(Math.abs(x - other.x), Math.abs(z - other.z));
    }

    public RegionPos offset(int dx, int dz) {
        return new RegionPos(x + dx, z + dz);
    }

    /** Packed into a long the way {@link ChunkPos#asLong} packs chunks, for maps keyed by region. */
    public long asLong() {
        return ChunkPos.asLong(x, z);
    }

    public static RegionPos fromLong(long packed) {
        return new RegionPos(ChunkPos.getX(packed), ChunkPos.getZ(packed));
    }
}
