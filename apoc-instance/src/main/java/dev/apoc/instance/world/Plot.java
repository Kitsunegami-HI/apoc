package dev.apoc.instance.world;

import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;

/**
 * Ground for one instance in its dimension: {@code wide} by {@code deep} squares of a grid, {@value #PITCH} chunks (1024
 * blocks) a side, from square ({@code x}, {@code z}) on. The building stands in the middle of it.
 *
 * <p>Between two buildings there are at least {@value #GAP} chunks: more than the farthest anyone sees (32) and the
 * half-made chunks vanilla needs round those (12), so nobody in one ever has a chunk of the other's building loaded, and
 * each can be struck out whatever goes on in the next.
 */
public record Plot(int x, int z, int wide, int deep) {
    /** The side of a square of the grid, in chunks. */
    public static final int PITCH = 64;
    /** The least there is between two buildings, in chunks. */
    public static final int GAP = 48;
    /** How many squares are in a row of the grid. */
    public static final int ROW = 32;

    /** How many squares of the grid a building {@code chunks} across takes. */
    public static int squares(int chunks) {
        return Mth.positiveCeilDiv(chunks + GAP, PITCH);
    }

    /** The first ground free for a building of so many chunks, row by row. */
    public static Plot free(int chunksWide, int chunksDeep, Predicate<Plot> taken) {
        int wide = Math.min(squares(chunksWide), ROW), deep = squares(chunksDeep);
        return IntStream.iterate(0, z -> z + 1).boxed()
                .flatMap(z -> IntStream.rangeClosed(0, ROW - wide).mapToObj(x -> new Plot(x, z, wide, deep)))
                .filter(taken.negate()).findFirst().orElseThrow();
    }

    public boolean overlaps(Plot other) {
        return x < other.x + other.wide && other.x < x + wide && z < other.z + other.deep && other.z < z + deep;
    }

    /** The chunk a building of so many chunks begins at. */
    public ChunkPos corner(int chunksWide, int chunksDeep) {
        return new ChunkPos(x * PITCH + (wide * PITCH - chunksWide) / 2, z * PITCH + (deep * PITCH - chunksDeep) / 2);
    }

    public boolean holds(ChunkPos pos) {
        int dx = Math.floorDiv(pos.x, PITCH) - x, dz = Math.floorDiv(pos.z, PITCH) - z;
        return dx >= 0 && dx < wide && dz >= 0 && dz < deep;
    }

    /** Its squares, as {@link #square} numbers them. */
    public Stream<Long> squares() {
        return IntStream.range(0, wide * deep).mapToObj(i -> ChunkPos.asLong(x + i % wide, z + i / wide));
    }

    /** The square of the grid {@code pos} is in. */
    public static long square(ChunkPos pos) {
        return ChunkPos.asLong(Math.floorDiv(pos.x, PITCH), Math.floorDiv(pos.z, PITCH));
    }

    @Override
    public String toString() {
        return x + "," + z + (wide * deep > 1 ? " (" + wide + "x" + deep + ")" : "");
    }
}
