package dev.apoc.map.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import dev.apoc.map.TestTiles;
import net.minecraft.world.level.material.MapColor;
import org.junit.jupiter.api.Test;

class FarMeshTest {
    /** Shard 0,0 with a hole of unknown samples around 10–12 on both axes; shard 1,0 not there yet. */
    private static final TerrainTile HOLED = TestTiles.tile(
            (x, z) -> x >= 10 && x <= 12 && z >= 10 && z <= 12 ? TerrainTile.UNKNOWN : 64 + x / 2 + z % 7, MapColor.GRASS.id, 0);

    private static FarMesh build() {
        // Both shards, at the finest level: shard 1,0 is asked for but missing.
        return FarMesh.build((pos, lod) -> pos.equals(new ShardPos(0, 0)) ? HOLED : null, 0, 0, 1023, 511, 0);
    }

    @Test
    void holesAndMissingShardsLeaveNoQuadsAndNoNaN() {
        FarMesh m = build();
        assertEquals(256, m.columns);
        assertEquals(128, m.rows);
        // Shard 0,0 alone: 127 × 127 quads, less the 4 × 4 that touch the 3 × 3 hole.
        assertEquals(127 * 127 - 16, m.quads);
        assertFalse(m.whole(11, 11));
        assertFalse(m.whole(9, 9), "a quad with a corner in the hole");
        assertTrue(m.whole(8, 8));
        assertFalse(m.whole(127, 0), "the quad across into the missing shard");
        float[] n = new float[3];
        for (int z = 0; z < m.rows; z++) {
            for (int x = 0; x < m.columns; x++) {
                if (Float.isNaN(m.height(x, z))) continue;
                m.normal(x, z, n);
                for (float c : n) assertFalse(Float.isNaN(c), "NaN normal at " + x + "," + z);
                assertEquals(1, n[0] * n[0] + n[1] * n[1] + n[2] * n[2], 1e-5, "not a unit normal at " + x + "," + z);
            }
        }
        // Beside the hole and at the missing shard's edge the slope counts the missing side as flat.
        m.normal(9, 11, n);
        assertTrue(n[1] > 0.5f);
        m.normal(127, 5, n);
        assertTrue(n[1] > 0.5f);
    }

    @Test
    void aMeshIsRebuiltWhenATileArrives() {
        FarMesh m = build();
        assertTrue(m.current((pos, lod) -> pos.equals(new ShardPos(0, 0)) ? HOLED : null, 0, 0, 1023, 511, 0));
        assertFalse(m.current((pos, lod) -> HOLED, 0, 0, 1023, 511, 0), "shard 1,0 arrived");
        assertFalse(m.current((pos, lod) -> pos.equals(new ShardPos(0, 0)) ? HOLED : null, 0, 0, 1023, 511, 1), "another level");
    }

    @Test
    void samplesSitInTheMiddleOfTheirSquare() {
        FarMesh m = build();
        assertEquals(2, m.blockX(0), 1e-9);
        assertEquals(4 * 5 + 2, m.blockZ(5), 1e-9);
        assertEquals(MapColor.GRASS.col, m.colour(0, 0));
        assertTrue((FarMesh.rgb(MapColor.WATER.id, 16) & 0xFF) < (MapColor.WATER.col & 0xFF), "deep water is darker");
    }
}
