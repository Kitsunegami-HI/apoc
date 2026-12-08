package dev.apoc.lib.region;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RegionPosTest {
    @Test
    void blocksRoundDownIntoRegions() {
        assertEquals(new RegionPos(0, 0), RegionPos.ofBlock(0, 0, 32));
        assertEquals(new RegionPos(0, 0), RegionPos.ofBlock(511, 511, 32));
        assertEquals(new RegionPos(1, 0), RegionPos.ofBlock(512, 0, 32));
        // West and north of the origin round towards negative infinity, as chunks do.
        assertEquals(new RegionPos(-1, -1), RegionPos.ofBlock(-1, -1, 32));
        assertEquals(new RegionPos(-1, -2), RegionPos.ofBlock(-512, -513, 32));
    }

    @Test
    void chunksAgreeWithBlocks() {
        for (int chunk = -70; chunk <= 70; chunk += 7) {
            assertEquals(RegionPos.ofBlock(chunk * 16, chunk * 16 + 15, 32), RegionPos.ofChunk(chunk, chunk, 32), "chunk " + chunk);
        }
        assertEquals(new RegionPos(-1, 0), RegionPos.ofChunk(-1, 31, 32));
        assertEquals(new RegionPos(2, 0), RegionPos.ofChunk(16, 0, 8));
    }

    @Test
    void packsLikeChunks() {
        RegionPos r = new RegionPos(-12345, 678);
        assertEquals(r, RegionPos.fromLong(r.asLong()));
    }

    @Test
    void distanceCountsRings() {
        RegionPos o = new RegionPos(0, 0);
        assertEquals(0, o.distance(o));
        assertEquals(1, o.distance(new RegionPos(1, -1)));
        assertEquals(3, o.distance(new RegionPos(-3, 2)));
    }
}
