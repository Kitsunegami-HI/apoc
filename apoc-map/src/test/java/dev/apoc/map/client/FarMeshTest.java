package dev.apoc.map.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import dev.apoc.map.TestTiles;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.material.MapColor;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

class FarMeshTest {
    /** A shard with a hole of unknown samples around 10–12 on both axes. */
    private static final TerrainTile HOLED = TestTiles.tile(
            (x, z) -> x >= 10 && x <= 12 && z >= 10 && z <= 12 ? TerrainTile.UNKNOWN : 64 + x / 2 + z % 7, MapColor.GRASS.id, 0);
    private static final ShardPos ORIGIN = new ShardPos(0, 0);
    /** Only shard 0,0 is there: its neighbours to the east and south are not (yet). */
    private static final FarTerrain.TileSource ALONE = (pos, lod) -> pos.equals(ORIGIN) ? HOLED : null;
    private static final TerrainTile[] LEVELS = {HOLED, HOLED.coarser(), HOLED.coarser().coarser(), HOLED.coarser().coarser().coarser()};
    /** Every shard is there (the same tile everywhere), at every level. */
    private static final FarTerrain.TileSource EVERYWHERE = (pos, lod) -> LEVELS[lod];

    @Test
    void holesAndMissingNeighboursLeaveNoQuadsAndNoNaN() {
        FarMesh m = FarMesh.build(ALONE, ORIGIN, 0);
        assertNotNull(m);
        assertEquals(129, m.points);
        // The neighbours' column and row are unknown: 127 × 127 quads, less the 4 × 4 that touch the 3 × 3 hole; skirts
        // along the west and north edges only.
        assertEquals(127 * 127 - 16 + 2 * 127, m.quads);
        assertFalse(m.whole(11, 11));
        assertFalse(m.whole(9, 9), "a quad with a corner in the hole");
        assertTrue(m.whole(8, 8));
        assertFalse(m.whole(127, 0), "the quad across into the missing shard");
        float[] n = new float[3];
        for (int z = 0; z < m.points; z++) {
            for (int x = 0; x < m.points; x++) {
                if (!m.known(x, z)) continue;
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
    void neighboursCloseTheSeamAndTheEdgesFade() {
        FarMesh m = FarMesh.build(EVERYWHERE, ORIGIN, 0);
        assertEquals(128 * 128 - 16 + 4 * 128, m.quads, "the seam to the east and south is closed; skirts all round");
        assertTrue(m.whole(127, 127));
        assertEquals(HOLED.height(0, 0), m.height(128, 0), "the extra column is the east neighbour's first");
        assertEquals(0, m.alpha(9, 11), "next to the hole");
        assertEquals(255, m.alpha(8, 8));
        FarMesh alone = FarMesh.build(ALONE, ORIGIN, 0);
        assertEquals(0, alone.alpha(127, 5), "next to the missing neighbour");
        assertEquals(255, alone.alpha(0, 5), "the west edge: the next shard fades its own side");
    }

    @Test
    void everyQuadIsEmittedWithFourCorners() {
        FarMesh m = FarMesh.build(EVERYWHERE, ORIGIN, 1);
        List<float[]> vertices = new ArrayList<>();
        m.emit((x, y, z, rgb, alpha, nx, ny, nz) -> vertices.add(new float[]{x, y, z, alpha}));
        assertEquals(m.quads * 4, vertices.size());
        for (float[] v : vertices) {
            for (float c : v) assertFalse(Float.isNaN(c));
            assertTrue(v[0] >= 0 && v[0] <= ShardPos.SIZE_BLOCKS + m.step && v[2] >= 0 && v[2] <= ShardPos.SIZE_BLOCKS + m.step);
        }
        assertEquals(m.quads * 80L, m.bytes());
    }

    /** The far view lies in the sky: what is left of the sky in fog is left of it. */
    @Test
    void theFarViewFadesWithTheSky() {
        assertEquals(1, FarTerrain.throughFog(192, 192), "clear");
        assertEquals(1, FarTerrain.throughFog(1e6f, 192), "a mod took the fog away");
        assertEquals(40 / 192f, FarTerrain.throughFog(40, 192), 1e-6, "a surge");
        assertEquals(0, FarTerrain.throughFog(0, 192));
    }

    @Test
    void aMeshIsRebuiltWhenATileArrives() {
        FarMesh m = FarMesh.build(ALONE, ORIGIN, 0);
        assertTrue(m.current(ALONE));
        assertFalse(m.current(EVERYWHERE), "the neighbours arrived");
        assertNull(FarMesh.build((pos, lod) -> null, ORIGIN, 0), "no mesh without the shard's own tile");
    }

    @Test
    void samplesSitInTheMiddleOfTheirSquare() {
        FarMesh m = FarMesh.build(ALONE, ORIGIN, 0);
        assertEquals(2, m.localX(0), 1e-6);
        assertEquals(4 * 5 + 2, m.localZ(5), 1e-6);
        assertEquals(MapColor.GRASS.col, m.colour(0, 0));
        assertEquals(4, FarMesh.build(EVERYWHERE, ORIGIN, 1).localX(0), 1e-6, "level 1: 8-block samples");
        assertTrue((FarMesh.rgb(MapColor.WATER.id, 16) & 0xFF) < (MapColor.WATER.col & 0xFF), "deep water is darker");
    }

    @Test
    void theProjectionKeepsThePictureAndMovesThePlanes() {
        float fov = (float) Math.toRadians(70), aspect = 16 / 9f;
        Matrix4f vanilla = new Matrix4f().setPerspective(fov, aspect, 0.05f, 768);
        Matrix4f far = FarProjection.withDepthRange(vanilla, 4, 3072, new Matrix4f());
        assertTrue(far.equals(new Matrix4f().setPerspective(fov, aspect, 4, 3072), 1e-4f), far.toString());
        // With view bobbing folded in (a small turn and shift after the perspective, as vanilla does it).
        Matrix4f bob = new Matrix4f().translate(0.02f, -0.03f, 0).rotateZ(0.01f).rotateX(0.02f);
        Matrix4f bobbed = FarProjection.withDepthRange(new Matrix4f(vanilla).mul(bob), 4, 3072, new Matrix4f());
        assertTrue(bobbed.equals(new Matrix4f().setPerspective(fov, aspect, 4, 3072).mul(bob), 1e-4f), bobbed.toString());
        // A point 3000 blocks ahead lands inside the depth range; vanilla's would be past its far plane.
        Vector4f p = far.transform(new Vector4f(10, -200, -3000, 1));
        assertTrue(Math.abs(p.z / p.w) < 1);
        Vector4f q = vanilla.transform(new Vector4f(10, -200, -3000, 1));
        assertTrue(q.z / q.w > 1);
    }

    @Test
    void levelsOfDetailFollowDistance() {
        assertEquals(0, FarMeshes.lodFor(100));
        assertEquals(1, FarMeshes.lodFor(400));
        assertEquals(2, FarMeshes.lodFor(1000));
        assertEquals(3, FarMeshes.lodFor(5000));
        // From above the middle of shard 0,0: straight down to its top; to shard 2,0 across one shard.
        assertEquals(50, FarMeshes.distance(ORIGIN, 256, 370, 256, -64, 320), 1e-9);
        assertEquals(Math.hypot(768, 50), FarMeshes.distance(new ShardPos(2, 0), 256, 370, 256, -64, 320), 1e-9);
    }
}
