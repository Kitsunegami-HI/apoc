package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The towns the world is generated with: which chunks are town land, whose town a place is in, and which building stands
 * there; and which chunks the highways between them run through. Vanilla's structure lookups know nothing of any of it, so
 * whatever keeps off buildings, or goes by them, asks here as well. Provided by apoc-city, whose towns are The Lost
 * Cities'; without it there are none.
 *
 * <p>What is town land follows from the seed alone, so the answer is the same before the chunk is generated and after,
 * and nothing asked here loads a chunk. A chunk asked about for the first time costs up to a few terrain heights (well
 * under a millisecond) if a town reaches it and next to nothing if none does; the answers are kept for some minutes. The
 * questions of the land may be asked on any thread, world generation's too; {@link #building} is for the server thread,
 * and {@link #towns} looks at every chunk of the square it is given. Lib 1.48.0, the highways 1.51.0.
 */
public interface TownQuery {
    /**
     * One town.
     *
     * @param centre the chunk it grew round; that chunk itself need not be town land
     * @param radius in blocks, how far it reaches where nothing keeps it from it
     * @param name   what it is called
     */
    record Town(ChunkPos centre, int radius, Component name) {
        /** The same for this town in this world whenever it is asked; no other town of its level has it. */
        public String id() {
            return centre.x + "_" + centre.z;
        }

        /** The middle of its centre chunk, at the height given. */
        public BlockPos middle(int y) {
            return centre.getMiddleBlockPosition(y);
        }
    }

    /**
     * A building, or the lot of one that covers several chunks.
     *
     * @param id     its id in the towns' data
     * @param corner its north-western chunk
     * @param width  how many chunks it is from west to east
     * @param depth  how many it is from north to south
     */
    record Building(ResourceLocation id, ChunkPos corner, int width, int depth) {}

    /** Whether {@code chunk} is town land: a street, a building or a lot between them. */
    boolean isTown(ServerLevel level, ChunkPos chunk);

    /** The same from world generation, where a structure being sited has a generator and no level. */
    boolean isTown(ChunkGenerator generator, ChunkPos chunk);

    /**
     * Whether a highway from town to town runs through {@code chunk}: on piers over the land, level with it or in a tunnel
     * under it, in town or out. The streets of a town are none. As of town land, the answer is always the same and may be
     * asked for on any thread. The first question about some hundred blocks of new land takes half a second to over a second,
     * in which the highways there are planned, as they are anyway once its first chunk is made; so the server thread is to
     * ask of land that is made. Where the highways meet is saved with the world, so after a restart the first question about
     * such land takes only tens of milliseconds, but for the very first of all, a quarter of a second.
     */
    default boolean isRoad(ChunkGenerator generator, ChunkPos chunk) {
        return false;
    }

    /** The town {@code chunk} is land of; where two of them meet, the one that reaches it more strongly. */
    Optional<Town> town(ServerLevel level, ChunkPos chunk);

    /**
     * The building on {@code chunk}; none on a street, on an empty lot or out of town. Of a chunk that is not made yet, the
     * one planned for it, which gives way to a village found there.
     */
    Optional<Building> building(ServerLevel level, ChunkPos chunk);

    /** The towns with their centre within {@code chunks} chunks of {@code around} each way, but for those left without land near it (in the sea, on a mountain); the nearest first. */
    List<Town> towns(ServerLevel level, ChunkPos around, int chunks);

    default boolean isTown(ServerLevel level, BlockPos pos) {
        return isTown(level, new ChunkPos(pos));
    }

    /** Whether any chunk under {@code box} is town land. */
    default boolean touches(ServerLevel level, BoundingBox box) {
        return under(box, c -> isTown(level, c));
    }

    /** The same from world generation. */
    default boolean touches(ChunkGenerator generator, BoundingBox box) {
        return under(box, c -> isTown(generator, c));
    }

    /** Whether a highway runs through any chunk under {@code box}. */
    default boolean touchesRoad(ChunkGenerator generator, BoundingBox box) {
        return under(box, c -> isRoad(generator, c));
    }

    private static boolean under(BoundingBox box, Predicate<ChunkPos> is) {
        for (int x = SectionPos.blockToSectionCoord(box.minX()); x <= SectionPos.blockToSectionCoord(box.maxX()); x++)
            for (int z = SectionPos.blockToSectionCoord(box.minZ()); z <= SectionPos.blockToSectionCoord(box.maxZ()); z++)
                if (is.test(new ChunkPos(x, z))) return true;
        return false;
    }

    TownQuery ABSENT = new TownQuery() {
        @Override
        public boolean isTown(ServerLevel level, ChunkPos chunk) {
            return false;
        }

        @Override
        public boolean isTown(ChunkGenerator generator, ChunkPos chunk) {
            return false;
        }

        @Override
        public Optional<Town> town(ServerLevel level, ChunkPos chunk) {
            return Optional.empty();
        }

        @Override
        public Optional<Building> building(ServerLevel level, ChunkPos chunk) {
            return Optional.empty();
        }

        @Override
        public List<Town> towns(ServerLevel level, ChunkPos around, int chunks) {
            return List.of();
        }
    };
    ServiceKey<TownQuery> KEY = new ServiceKey<>(ApocLib.id("town_query"), TownQuery.class, ABSENT);

    /** Whoever provides it. */
    static TownQuery get() {
        return ApocServices.get(KEY);
    }
}
