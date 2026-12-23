package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

class TownQueryTest {
    private static final ServerLevel LEVEL = null;
    private static final ChunkGenerator GENERATOR = null;

    @Test
    void withoutAProviderThereAreNoTowns() {
        ChunkPos chunk = new ChunkPos(3, -7);
        assertFalse(TownQuery.ABSENT.isTown(LEVEL, chunk));
        assertFalse(TownQuery.ABSENT.isTown(GENERATOR, chunk), "nor for a structure being sited");
        assertFalse(TownQuery.ABSENT.isTown(LEVEL, BlockPos.ZERO));
        assertTrue(TownQuery.ABSENT.town(LEVEL, chunk).isEmpty());
        assertTrue(TownQuery.ABSENT.building(LEVEL, chunk).isEmpty());
        assertTrue(TownQuery.ABSENT.towns(LEVEL, chunk, 1000).isEmpty());
        assertFalse(TownQuery.ABSENT.touches(LEVEL, new BoundingBox(-100, 0, -100, 100, 10, 100)));
        assertFalse(TownQuery.ABSENT.touches(GENERATOR, new BoundingBox(-100, 0, -100, 100, 10, 100)));
        assertFalse(TownQuery.ABSENT.isRoad(GENERATOR, chunk), "nor highways between them");
        assertFalse(TownQuery.ABSENT.touchesRoad(GENERATOR, new BoundingBox(-100, 0, -100, 100, 10, 100)));
    }

    @Test
    void aBoxTouchesATownWithAnyChunkUnderIt() {
        TownQuery one = land(Set.of(new ChunkPos(-1, 2)), Set.of());
        assertTrue(one.isTown(LEVEL, new BlockPos(-1, 200, 32)), "a place is in the town whose chunk it is over");
        assertFalse(one.isTown(LEVEL, new BlockPos(0, 64, 32)));
        for (boolean generating : new boolean[]{false, true}) {
            assertTrue(touches(one, generating, new BoundingBox(-1, 60, 47, 40, 70, 90)), "by the corner block of the chunk");
            assertTrue(touches(one, generating, new BoundingBox(-40, 60, 0, 40, 70, 90)), "with the chunk in its middle");
            assertFalse(touches(one, generating, new BoundingBox(0, 60, 47, 40, 70, 90)), "a block east of the chunk");
            assertFalse(touches(one, generating, new BoundingBox(-1, 60, 48, 40, 70, 90)), "a block south of it");
        }
    }

    @Test
    void aBoxTouchesAHighwayWithAnyChunkUnderIt() {
        TownQuery one = land(Set.of(new ChunkPos(-1, 2)), Set.of(new ChunkPos(4, 2)));
        assertTrue(one.touchesRoad(GENERATOR, new BoundingBox(79, 60, 32, 90, 70, 32)), "by the last block of the chunk");
        assertTrue(one.touchesRoad(GENERATOR, new BoundingBox(40, 60, 0, 100, 70, 90)), "with the chunk in its middle");
        assertFalse(one.touchesRoad(GENERATOR, new BoundingBox(80, 60, 32, 90, 70, 32)), "a block east of the chunk");
        assertFalse(one.touchesRoad(GENERATOR, new BoundingBox(79, 60, 20, 90, 70, 31)), "a block north of it");
        assertFalse(one.touchesRoad(GENERATOR, new BoundingBox(-16, 60, 32, -1, 70, 47)), "town land is no highway");
        assertFalse(one.touches(GENERATOR, new BoundingBox(64, 60, 32, 79, 70, 47)), "and a highway is no town land");
    }

    @Test
    void aTownIsKnownByItsCentre() {
        TownQuery.Town town = new TownQuery.Town(new ChunkPos(12, -40), 200, Component.literal("a"));
        assertEquals("12_-40", town.id());
        assertNotEquals(town.id(), new TownQuery.Town(new ChunkPos(-12, 40), 200, Component.literal("a")).id());
        assertEquals(new BlockPos(200, 70, -632), town.middle(70));
    }

    private static boolean touches(TownQuery towns, boolean generating, BoundingBox box) {
        return generating ? towns.touches(GENERATOR, box) : towns.touches(LEVEL, box);
    }

    /** A town of these chunks, and a highway through those. */
    private static TownQuery land(Set<ChunkPos> chunks, Set<ChunkPos> roads) {
        return new TownQuery() {
            @Override
            public boolean isTown(ServerLevel level, ChunkPos chunk) {
                return chunks.contains(chunk);
            }

            @Override
            public boolean isTown(ChunkGenerator generator, ChunkPos chunk) {
                return chunks.contains(chunk);
            }

            @Override
            public boolean isRoad(ChunkGenerator generator, ChunkPos chunk) {
                return roads.contains(chunk);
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
    }
}
