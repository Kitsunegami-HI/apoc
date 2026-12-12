package dev.apoc.map.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import dev.apoc.map.TestTiles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.material.MapColor;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

/** The far view's ground as blocks: the quadtree of nodes, the field each is made from, and the blocks made of it. */
class FarMeshTest {
    /** A source with the given surveyed and estimated tiles (by shard and level), nothing else. */
    private static FarTerrain.TileSource source(Map<String, TerrainTile> surveyed, Map<String, TerrainTile> estimated) {
        return new FarTerrain.TileSource() {
            @Override
            public TerrainTile tile(ShardPos pos, int lod) {
                return surveyed.get(pos.x() + "," + pos.z() + "@" + lod);
            }

            @Override
            public TerrainTile estimate(ShardPos pos, int lod) {
                return estimated.get(pos.x() + "," + pos.z() + "@" + lod);
            }
        };
    }

    private static String at(int x, int z, int lod) {
        return x + "," + z + "@" + lod;
    }

    @Test
    void nodeKeysRoundTrip() {
        for (int[] n : new int[][]{{0, 0, 0}, {6, -3, 7}, {3, 234_000, -234_000}, {0, -1, -1}}) {
            long key = FarNodes.key(n[0], n[1], n[2]);
            assertEquals(n[0], FarNodes.lod(key));
            assertEquals(n[1], FarNodes.nx(key));
            assertEquals(n[2], FarNodes.nz(key));
        }
        assertEquals(128, FarNodes.size(0));
        assertEquals(8192, FarNodes.size(6));
    }

    /** The nodes chosen round an eye cover every bit of ground once, fine near the eye and coarser by rings. */
    @Test
    void nodesTileTheGroundOnceFineNearCoarseFar() {
        double ex = 300, ey = FarNodes.SEA + 360, ez = -700, radius = 6000;
        List<long[]> leaves = new ArrayList<>();
        FarNodes.select(ex, ey, ez, radius, Integer.MIN_VALUE / 2, Integer.MIN_VALUE / 2, Integer.MAX_VALUE / 2, Integer.MAX_VALUE / 2,
                (lod, nx, nz, leaf) -> {
                    if (leaf) leaves.add(new long[]{lod, nx, nz});
                    return true;
                });
        for (int z = -5000; z <= 5000; z += 37) {
            for (int x = -5000; x <= 5000; x += 37) {
                double px = ex + x + 0.5, pz = ez + z + 0.5;
                if (Math.hypot(x, z) > radius - 200) continue;
                int covering = 0, lod = -1;
                for (long[] l : leaves) {
                    int size = FarNodes.size((int) l[0]);
                    if (px >= l[1] * size && px < (l[1] + 1) * size && pz >= l[2] * size && pz < (l[2] + 1) * size) {
                        covering++;
                        lod = (int) l[0];
                    }
                }
                assertEquals(1, covering, "ground at " + px + "," + pz + " covered " + covering + " times");
                double d = Math.hypot(x, z);
                if (d < 128) assertEquals(0, lod, "2-block cells right below the eye");
                // A node is at most its own width away and at least half that: its cells are about the same few pixels.
                if (d > 300) assertTrue(FarNodes.size(lod) <= d + 1 && FarNodes.size(lod) * 5 >= d, d + " blocks off at level " + lod);
            }
        }
        assertTrue(leaves.size() < 200, leaves.size() + " nodes");
    }

    @Test
    void anEyeHighAboveCoarsensTheGroundBelow() {
        assertTrue(FarNodes.leaf(0, 0, 0, 64, FarNodes.SEA + 360, 64), "at the deck's height: 2-block cells below");
        assertFalse(FarNodes.leaf(1, 0, 0, 64, FarNodes.SEA + 360, 64));
        assertTrue(FarNodes.leaf(2, 0, 0, 64, FarNodes.SEA + FarNodes.LIFT_FREE + 600, 64), "600 higher: 8-block cells below");
    }

    /** Surveyed where surveyed, estimated beyond; the estimate bends to meet the survey over a few cells. */
    @Test
    void estimatedGroundBendsToMeetSurveyedGround() {
        int lod = 1;
        Map<String, TerrainTile> surveyed = new HashMap<>(), estimated = new HashMap<>();
        surveyed.put(at(0, 0, lod), TestTiles.tile(new ShardPos(0, 0), lod, (x, z) -> 80, MapColor.GRASS.id, 0, true));
        for (int z = -1; z <= 1; z++) {
            for (int x = -1; x <= 1; x++) estimated.put(at(x, z, lod), TestTiles.tile(new ShardPos(x, z), lod, (a, b) -> 70, MapColor.GRASS.id, 0, false));
        }
        FarTerrain.TileSource tiles = source(surveyed, estimated);
        // Node 2 at level 1 starts where shard 0 ends (cell 128): its margin reaches back into the survey.
        FarField east = FarField.of(FarField.Tiles.collect(tiles, lod, 2, 0));
        int m = FarField.MARGIN;
        assertEquals(FarField.SURVEYED, east.source[FarField.index(m - 1, m)]);
        assertEquals(FarField.ESTIMATED, east.source[FarField.index(m, m)]);
        for (int d = 1; d <= FarField.BLEND + 2; d++) {
            int expected = 70 + Math.round(10 * Math.max(0, 1 - d / (float) (FarField.BLEND + 1)));
            assertEquals(expected, east.height[FarField.index(m - 1 + d, m + 20)], "estimated cell " + d + " from the survey");
        }
        // The node west of it sees the same estimated cells in its margin, bent the same way: no seam between them.
        FarField west = FarField.of(FarField.Tiles.collect(tiles, lod, 1, 0));
        for (int d = 0; d < m; d++) {
            assertEquals(east.height[FarField.index(m + d, m + 20)], west.height[FarField.index(m + FarNodes.CELLS + d, m + 20)], "cell " + d);
        }
    }

    @Test
    void waterStaysAtTheSeaWhenItMeetsTheSurvey() {
        int lod = 2;
        Map<String, TerrainTile> surveyed = new HashMap<>(), estimated = new HashMap<>();
        surveyed.put(at(0, 0, lod), TestTiles.tile(new ShardPos(0, 0), lod, (x, z) -> 90, MapColor.GRASS.id, 0, true));
        for (int x = -1; x <= 1; x++) estimated.put(at(x, 0, lod), TestTiles.tile(new ShardPos(x, 0), lod, (a, b) -> 63, MapColor.WATER.id, 5, false));
        FarField f = FarField.of(FarField.Tiles.collect(source(surveyed, estimated), lod, 1, 0));
        int m = FarField.MARGIN;
        assertEquals(63, f.height[FarField.index(m, m)], "estimated water next to the survey");
        assertEquals(MapColor.WATER.id, f.colour[FarField.index(m, m)]);
    }

    /** A level 0 node takes the estimate of level 1, a cell to each 2 × 2. */
    @Test
    void theFinestLevelStretchesTheEstimate() {
        Map<String, TerrainTile> estimated = new HashMap<>();
        estimated.put(at(0, 0, 1), TestTiles.tile(new ShardPos(0, 0), 1, (x, z) -> 60 + x, MapColor.SAND.id, 0, false));
        FarField f = FarField.of(FarField.Tiles.collect(source(Map.of(), estimated), 0, 1, 0));
        int m = FarField.MARGIN;
        // Node 1 at level 0 starts at cell 64 (block 128): level 1's sample 32.
        assertEquals(92, f.height[FarField.index(m, m)]);
        assertEquals(92, f.height[FarField.index(m + 1, m)]);
        assertEquals(93, f.height[FarField.index(m + 2, m)]);
        assertEquals(FarField.ESTIMATED, f.source[FarField.index(m, m)]);
    }

    private record Quad(float[] xs, float[] ys, float[] zs, int rgb) {
        boolean flat() {
            return ys[0] == ys[1] && ys[1] == ys[2] && ys[2] == ys[3];
        }
    }

    private static List<Quad> quads(FarField f) {
        List<Quad> out = new ArrayList<>();
        float[][] v = new float[4][];
        int[] k = {0}, colour = {0};
        FarMesh.Result r = FarMesh.emit(f, (x, y, z, rgb) -> {
            if (k[0] == 0) colour[0] = rgb;
            v[k[0]++] = new float[]{x, y, z};
            if (k[0] == 4) {
                out.add(new Quad(new float[]{v[0][0], v[1][0], v[2][0], v[3][0]}, new float[]{v[0][1], v[1][1], v[2][1], v[3][1]},
                        new float[]{v[0][2], v[1][2], v[2][2], v[3][2]}, colour[0]));
                k[0] = 0;
            }
        });
        assertEquals(r.quads(), out.size());
        assertEquals(0, k[0], "whole quads");
        return out;
    }

    private static FarField field(int lod, TestTiles.Heights heights, int colour) {
        Map<String, TerrainTile> estimated = new HashMap<>();
        int el = Math.max(lod, 1);
        for (int z = -1; z <= 1; z++) {
            for (int x = -1; x <= 1; x++) estimated.put(at(x, z, el), TestTiles.tile(new ShardPos(x, z), el, heights, colour, 0, false));
        }
        return FarField.of(FarField.Tiles.collect(source(Map.of(), estimated), lod, 0, 0));
    }

    /** Flat ground is one top and the skirts round the node's edges; tops are flat, walls upright. */
    @Test
    void flatGroundIsOneTopAndItsSkirts() {
        FarField f = field(2, (x, z) -> 70, MapColor.GRASS.id);
        List<Quad> q = quads(f);
        long tops = q.stream().filter(Quad::flat).count();
        assertEquals(1, tops, "one merged top");
        // Four edges, each one run of skirt in two bands (soil, then stone).
        assertEquals(1 + 4 * 2, q.size());
        int size = FarNodes.size(2), skirt = FarMesh.skirt(2);
        for (Quad quad : q) {
            for (int i = 0; i < 4; i++) {
                assertTrue(quad.xs[i] >= 0 && quad.xs[i] <= size && quad.zs[i] >= 0 && quad.zs[i] <= size, "inside the node");
                assertTrue(quad.ys[i] <= 70 && quad.ys[i] >= 70 - skirt, "between the top and the skirt's foot");
            }
            if (!quad.flat()) assertTrue(quad.xs[0] == quad.xs[1] || quad.zs[0] == quad.zs[1], "upright");
        }
    }

    /** A step is a wall from the higher top down to the lower, lit as vanilla lights that face; nothing in between. */
    @Test
    void aStepIsAWallLitByItsFacing() {
        FarField f = field(1, (x, z) -> x % 64 < 32 ? 75 : 70, MapColor.STONE.id);
        List<Quad> q = quads(f);
        int cell = FarNodes.cell(1), stone = FarPalette.rgb(MapColor.STONE.id, 0);
        // The 75s are cells 0-31 of the node: the step faces east at x = 32 cells.
        List<Quad> step = q.stream().filter(w -> !w.flat() && w.xs[0] == w.xs[2] && Math.abs(w.xs[0] - 32 * cell) < 0.1f).toList();
        assertEquals(1, step.size(), "one merged wall along the step");
        Quad w = step.get(0);
        assertEquals(FarPalette.scale(stone, FarPalette.EAST_WEST), w.rgb & 0xFFFFFF);
        assertEquals(FarMesh.ESTIMATED, w.rgb & FarMesh.ESTIMATED, "estimated ground, marked so");
        assertTrue(w.xs[0] < 32 * cell, "inside the higher column");
        float lo = Math.min(Math.min(w.ys[0], w.ys[1]), w.ys[2]), hi = Math.max(Math.max(w.ys[0], w.ys[1]), w.ys[2]);
        assertEquals(70 - FarMesh.OVERLAP, lo, "a block below the lower top, out of sight");
        assertEquals(75, hi);
        assertEquals(2, q.stream().filter(Quad::flat).count(), "a top each side");
    }

    /** Grass walls are dirt in their top blocks and stone below; water is water all down. */
    @Test
    void wallsShowSoilThenStone() {
        assertEquals(MapColor.DIRT.id, FarPalette.side(MapColor.GRASS.id));
        assertEquals(MapColor.STONE.id, FarPalette.deep(MapColor.GRASS.id));
        assertEquals(MapColor.STONE.id, FarPalette.deep(MapColor.SNOW.id));
        assertEquals(MapColor.WATER.id, FarPalette.deep(MapColor.WATER.id));
        assertTrue((FarPalette.rgb(MapColor.WATER.id, 20) & 0xFF) < (FarPalette.rgb(MapColor.WATER.id, 1) & 0xFF), "deep water is darker");
        assertEquals(FarPalette.rgb(MapColor.WATER.id, 9), FarPalette.rgb(MapColor.WATER.id, 14), "water in bands, so it merges");
    }

    /** Holes (no ground at all) are edged with walls hanging down, as the node's own edges are. */
    @Test
    void holesAreEdgedAndNothingIsNaN() {
        FarField f = field(3, (x, z) -> x >= 10 && x < 13 && z >= 10 && z < 13 ? TerrainTile.UNKNOWN : 64 + (x * 7 + z * 3) % 11, MapColor.GRASS.id);
        int m = FarField.MARGIN;
        assertEquals(FarField.NONE, f.source[FarField.index(m + 11, m + 11)]);
        List<Quad> q = quads(f);
        for (Quad quad : q) {
            for (int i = 0; i < 4; i++) {
                assertFalse(Float.isNaN(quad.xs[i]) || Float.isNaN(quad.ys[i]) || Float.isNaN(quad.zs[i]));
            }
        }
        int cell = FarNodes.cell(3);
        // A wall facing into the hole from the cell west of it.
        assertTrue(q.stream().anyMatch(w -> !w.flat() && w.xs[0] == w.xs[2] && Math.abs(w.xs[0] - 10 * cell) < 0.1f && w.zs[0] >= 10 * cell && w.zs[0] <= 13 * cell));
    }

    /** On a node's edge the skirt reaches below the lowest ground next to it there, coarser or not. */
    @Test
    void edgeSkirtsReachBelowTheNeighbours() {
        FarField f = field(1, (x, z) -> x == 64 ? 50 : 80, MapColor.GRASS.id);
        int m = FarField.MARGIN, cell = FarNodes.cell(1);
        // Cell 63 is the node's last; the cell beyond it, in the next node, is 30 lower.
        assertEquals(80, f.height[FarField.index(m + 63, m)]);
        assertEquals(50, f.height[FarField.index(m + 64, m)]);
        List<Quad> q = quads(f);
        Quad skirt = q.stream().filter(w -> !w.flat() && w.xs[0] == w.xs[2] && Math.abs(w.xs[0] - 64 * cell) < 0.1f)
                .reduce((a, b) -> a.ys[1] < b.ys[1] ? a : b).orElseThrow();
        float foot = Math.min(Math.min(skirt.ys[0], skirt.ys[1]), Math.min(skirt.ys[2], skirt.ys[3]));
        assertEquals(50 - FarMesh.skirt(1), foot, 1e-6);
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
}
