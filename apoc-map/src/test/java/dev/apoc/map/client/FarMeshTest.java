package dev.apoc.map.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import dev.apoc.map.TestTiles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    /**
     * Surveyed where surveyed, estimated beyond; the estimate bends to meet the survey over a band whose outer edge
     * wanders, and the node next door works out the same cells the same way.
     */
    @Test
    void estimatedGroundBendsToMeetSurveyedGround() {
        int lod = 1;
        FarTerrain.TileSource tiles = surveyedWestOfEstimated(lod, (x, z) -> 80, (x, z) -> MapColor.GRASS.id);
        // Node 2 at level 1 starts where shard 0 ends (cell 128): its margin reaches back into the survey.
        FarField east = FarField.of(FarField.Tiles.collect(tiles, lod, 2, 0));
        int m = east.margin, blend = FarField.blend(lod);
        assertTrue(blend >= 12, "a band of several dozen blocks at level 1: " + blend + " cells");
        assertEquals(FarField.SURVEYED, east.source[east.index(m - 1, m)]);
        assertEquals(FarField.ESTIMATED, east.source[east.index(m, m)]);
        Set<Integer> ends = new HashSet<>();
        for (int j = 0; j < FarNodes.CELLS; j++) {
            assertTrue(east.height[east.index(m, m + j)] >= 78, "next to the survey the estimate is nearly up to it");
            int end = 0;
            for (int d = 1; d <= blend + 2; d++) {
                int h = east.height[east.index(m - 1 + d, m + j)];
                assertTrue(h >= 70 && h <= 80, "cell " + d + " out: " + h);
                if (d > blend) assertEquals(70, h, "beyond the band the estimate is its own");
                if (h > 70) end = d;
            }
            ends.add(end);
        }
        assertTrue(ends.size() >= 4, "the band ends at " + ends + " cells out: it should wander, not run straight");
        // The node west of it sees the same estimated cells in its margin, bent the same way: no seam between them.
        FarField west = FarField.of(FarField.Tiles.collect(tiles, lod, 1, 0));
        sameInBoth(west, east, 1, 0);
        // And across the band, the node south of it.
        sameInBoth(east, FarField.of(FarField.Tiles.collect(tiles, lod, 2, 1)), 0, 1);
    }

    /** Near the survey the estimate takes on the survey's own look, mirrored across the edge: its trees and fields. */
    @Test
    void theSurveysLookRunsOutIntoTheEstimate() {
        int lod = 0;
        // Trees on every fourth cell, 6 blocks over the grass.
        FarTerrain.TileSource tiles = surveyedWestOfEstimated(lod, (x, z) -> x % 2 == 0 && z % 2 == 0 ? 86 : 80,
                (x, z) -> x % 2 == 0 && z % 2 == 0 ? MapColor.PLANT.id : MapColor.GRASS.id);
        // Node 4 at level 0 starts where shard 0 ends (cell 256).
        FarField east = FarField.of(FarField.Tiles.collect(tiles, lod, 4, 0));
        int m = east.margin, blend = FarField.blend(lod), near = 0, far = 0;
        for (int j = 0; j < FarNodes.CELLS; j++) {
            for (int d = 1; d <= blend + 2; d++) {
                int o = east.index(m - 1 + d, m + j), h = east.height[o];
                boolean tree = east.colour[o] == MapColor.PLANT.id;
                if (tree && d <= 4) near++;
                if (tree && d > blend / 2 && d <= blend / 2 + 4) far++;
                if (d > blend) assertFalse(tree, "beyond the band");
                // A tree stays a tree: it stands 6 over the bent ground, which is no higher than the survey's.
                if (tree) assertTrue(h >= 76 && h <= 86, "a tree " + d + " out at " + h);
                else assertTrue(h <= 80, "ground " + d + " out at " + h);
            }
        }
        // A quarter of the survey is trees: about that share right by it (two columns of four, every other row), thinning out.
        assertTrue(near > FarNodes.CELLS * 0.65, near + " trees within 4 cells");
        assertTrue(far < near * 0.6, far + " trees 4 cells past the band's middle, " + near + " within 4 cells");
        FarField west = FarField.of(FarField.Tiles.collect(tiles, lod, 3, 0));
        sameInBoth(west, east, 1, 0);
        sameInBoth(east, FarField.of(FarField.Tiles.collect(tiles, lod, 4, 1)), 0, 1);
    }

    /** A survey of shard 0 (heights and colours by sample), at the given level; the estimate flat grass at 70 round it. */
    private static FarTerrain.TileSource surveyedWestOfEstimated(int lod, TestTiles.Heights heights, TestTiles.Heights colours) {
        Map<String, TerrainTile> surveyed = new HashMap<>(), estimated = new HashMap<>();
        surveyed.put(at(0, 0, lod), TestTiles.tile(new ShardPos(0, 0), lod, heights, colours, true));
        int estimateLod = Math.max(lod, TerrainClient.ESTIMATED_FINEST);
        for (int z = -1; z <= 1; z++) {
            for (int x = -1; x <= 2; x++) {
                estimated.put(at(x, z, estimateLod), TestTiles.tile(new ShardPos(x, z), estimateLod, (a, b) -> 70, MapColor.GRASS.id, 0, false));
            }
        }
        return source(surveyed, estimated);
    }

    /**
     * Two side-by-side nodes (b east or south of a by the step) agree on the cells either one draws or walls against:
     * each one's own cells and the ring round them.
     */
    private static void sameInBoth(FarField a, FarField b, int dx, int dz) {
        int ox = dx * FarNodes.CELLS, oz = dz * FarNodes.CELLS, m = b.margin, n = FarNodes.CELLS;
        for (int j = m - 1; j <= m + n; j++) {
            for (int i = m - 1; i <= m + n; i++) {
                int ai = i + ox, aj = j + oz;
                if (ai < m - 1 || aj < m - 1 || ai > m + n || aj > m + n) continue;
                int p = a.index(ai, aj), q = b.index(i, j);
                assertEquals(a.height[p], b.height[q], "height of shared cell " + i + "," + j);
                assertEquals(a.colour[p], b.colour[q], "colour of shared cell " + i + "," + j);
            }
        }
    }

    @Test
    void waterStaysAtTheSeaWhenItMeetsTheSurvey() {
        int lod = 2;
        Map<String, TerrainTile> surveyed = new HashMap<>(), estimated = new HashMap<>();
        surveyed.put(at(0, 0, lod), TestTiles.tile(new ShardPos(0, 0), lod, (x, z) -> 90, MapColor.GRASS.id, 0, true));
        for (int x = -1; x <= 1; x++) estimated.put(at(x, 0, lod), TestTiles.tile(new ShardPos(x, 0), lod, (a, b) -> 63, MapColor.WATER.id, 5, false));
        FarField f = FarField.of(FarField.Tiles.collect(source(surveyed, estimated), lod, 1, 0));
        int m = f.margin;
        assertEquals(63, f.height[f.index(m, m)], "estimated water next to the survey");
        assertEquals(MapColor.WATER.id, f.colour[f.index(m, m)]);
    }

    /** A level 0 node takes the estimate of level 1, a cell to each 2 × 2. */
    @Test
    void theFinestLevelStretchesTheEstimate() {
        Map<String, TerrainTile> estimated = new HashMap<>();
        estimated.put(at(0, 0, 1), TestTiles.tile(new ShardPos(0, 0), 1, (x, z) -> 60 + x, MapColor.SAND.id, 0, false));
        FarField f = FarField.of(FarField.Tiles.collect(source(Map.of(), estimated), 0, 1, 0));
        int m = f.margin;
        // Node 1 at level 0 starts at cell 64 (block 128): level 1's sample 32.
        assertEquals(92, f.height[f.index(m, m)]);
        assertEquals(92, f.height[f.index(m + 1, m)]);
        assertEquals(93, f.height[f.index(m + 2, m)]);
        assertEquals(FarField.ESTIMATED, f.source[f.index(m, m)]);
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
        assertEquals(MapColor.COLOR_BROWN.id, FarPalette.side(MapColor.TERRACOTTA_LIGHT_GREEN.id), "soil under turf");
        assertEquals(MapColor.STONE.id, FarPalette.deep(MapColor.TERRACOTTA_LIGHT_GREEN.id));
        for (MapColor dull : new MapColor[] {MapColor.GRASS, MapColor.PLANT, MapColor.TERRACOTTA_LIGHT_GREEN, MapColor.TERRACOTTA_GREEN, MapColor.COLOR_BROWN}) {
            int rgb = FarPalette.rgb(dull.id, 0), r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
            assertTrue(Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 0x30, "a bright colour for " + dull.id + ": " + Integer.toHexString(rgb));
        }
        assertEquals(MapColor.STONE.id, FarPalette.deep(MapColor.SNOW.id));
        assertEquals(MapColor.WATER.id, FarPalette.deep(MapColor.WATER.id));
        assertTrue((FarPalette.rgb(MapColor.WATER.id, 20) & 0xFF) < (FarPalette.rgb(MapColor.WATER.id, 1) & 0xFF), "deep water is darker");
        assertEquals(FarPalette.rgb(MapColor.WATER.id, 9), FarPalette.rgb(MapColor.WATER.id, 14), "water in bands, so it merges");
    }

    /** Holes (no ground at all) are edged with walls hanging down, as the node's own edges are. */
    @Test
    void holesAreEdgedAndNothingIsNaN() {
        FarField f = field(3, (x, z) -> x >= 10 && x < 13 && z >= 10 && z < 13 ? TerrainTile.UNKNOWN : 64 + (x * 7 + z * 3) % 11, MapColor.GRASS.id);
        int m = f.margin;
        assertEquals(FarField.NONE, f.source[f.index(m + 11, m + 11)]);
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
        int m = f.margin, cell = FarNodes.cell(1);
        // Cell 63 is the node's last; the cell beyond it, in the next node, is 30 lower.
        assertEquals(80, f.height[f.index(m + 63, m)]);
        assertEquals(50, f.height[f.index(m + 64, m)]);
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
