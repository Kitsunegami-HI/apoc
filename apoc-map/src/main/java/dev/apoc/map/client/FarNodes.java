package dev.apoc.map.client;

import dev.apoc.map.TerrainTile;

/**
 * How the far view divides the ground: square nodes of {@link #CELLS} by {@link #CELLS} cells, a cell being one sample of
 * the summary at the node's level of detail (2 blocks at level 0, twice as wide each level up to 128 blocks at level 6).
 * So a node at level {@code k} is {@code 128 << k} blocks wide, and nodes of one level tile the plane, each splitting into
 * four of the level below: a quadtree, as Distant Horizons lays out its own levels of detail.
 *
 * <p>Which nodes are drawn ({@link #select}): from the coarsest, a node is split while it is nearer the eye (across the
 * ground, plus however much higher than {@link #LIFT_FREE} blocks over the sea the eye is) than its own width. So the
 * cells right below the eye are 2 blocks, and each ring outwards is twice as coarse as the one inside it: 2 blocks
 * within about 256 of the eye, 4 within 512, 8 within 1024, and so on to 128 past 8192. On screen every cell is about
 * the same few pixels across. Pure arithmetic: tested on its own.
 */
final class FarNodes {
    /** Cells along a node's side. */
    static final int CELLS = 64;
    /** The coarsest level, the quadtree's roots. */
    static final int TOP = TerrainTile.LEVELS - 1;
    /**
     * How high over the sea the eye may be before the rings widen: at the ark's default hover height the deck is about
     * this high, and the ground right below is drawn at 2 blocks a cell. Higher up, cells grow as they would that much
     * further away.
     */
    static final double LIFT_FREE = 384;
    /** Sea level in the summary's coordinates, for {@link #LIFT_FREE}. */
    static final int SEA = 63;

    private FarNodes() {}

    /** Blocks across a cell at a level of detail. */
    static int cell(int lod) {
        return TerrainTile.step(lod);
    }

    /** Blocks across a node at a level of detail. */
    static int size(int lod) {
        return CELLS * cell(lod);
    }

    /** A node as one long: its level, and its column and row among the nodes of that level. */
    static long key(int lod, int nx, int nz) {
        return (long) lod << 58 | ((long) nx & 0x1FFFFFFFL) << 29 | (long) nz & 0x1FFFFFFFL;
    }

    static int lod(long key) {
        return (int) (key >>> 58);
    }

    static int nx(long key) {
        return (int) (key << 6 >> 35);
    }

    static int nz(long key) {
        return (int) (key << 35 >> 35);
    }

    /** Blocks across the ground from a point to a node (0 inside it). */
    static double across(int lod, int nx, int nz, double x, double z) {
        double size = size(lod), x0 = nx * size, z0 = nz * size;
        double dx = Math.max(Math.max(x0 - x, 0), x - (x0 + size));
        double dz = Math.max(Math.max(z0 - z, 0), z - (z0 + size));
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** How far a node counts as from an eye at height {@code y} for choosing its level: see the class comment. */
    static double detailDistance(int lod, int nx, int nz, double x, double y, double z) {
        double across = across(lod, nx, nz, x, z), lift = Math.max(0, y - SEA - LIFT_FREE);
        return Math.sqrt(across * across + lift * lift);
    }

    /** Whether a node is drawn as it is (true) or split into four finer ones. */
    static boolean leaf(int lod, int nx, int nz, double x, double y, double z) {
        return lod == 0 || detailDistance(lod, nx, nz, x, y, z) >= size(lod);
    }

    /** What {@link #select} reports. */
    interface Visitor {
        /**
         * A node the eye needs, coarsest first. Return true to go into its four children (only asked of nodes that are
         * not leaves).
         */
        boolean node(int lod, int nx, int nz, boolean leaf);

        /** After a node's children (only for nodes that were entered). */
        default void after(int lod, int nx, int nz) {}
    }

    /**
     * Walks the quadtree for an eye at {@code x, y, z} (the summary's coordinates): every node within {@code radius}
     * blocks across the ground and inside the area {@code minX..maxX, minZ..maxZ} (blocks, corners included).
     */
    static void select(double x, double y, double z, double radius, int minX, int minZ, int maxX, int maxZ, Visitor visitor) {
        int size = size(TOP);
        int fromX = (int) Math.floor(Math.max(minX, x - radius) / size), toX = (int) Math.floor(Math.min(maxX, x + radius) / size);
        int fromZ = (int) Math.floor(Math.max(minZ, z - radius) / size), toZ = (int) Math.floor(Math.min(maxZ, z + radius) / size);
        for (int nz = fromZ; nz <= toZ; nz++) {
            for (int nx = fromX; nx <= toX; nx++) visit(TOP, nx, nz, x, y, z, radius, minX, minZ, maxX, maxZ, visitor);
        }
    }

    private static void visit(int lod, int nx, int nz, double x, double y, double z, double radius, int minX, int minZ, int maxX, int maxZ,
                              Visitor visitor) {
        long size = size(lod), x0 = nx * size, z0 = nz * size;
        if (x0 + size <= minX || x0 > maxX || z0 + size <= minZ || z0 > maxZ) return;
        if (across(lod, nx, nz, x, z) > radius) return;
        boolean leaf = leaf(lod, nx, nz, x, y, z);
        if (!visitor.node(lod, nx, nz, leaf) || leaf) return;
        for (int k = 0; k < 4; k++) visit(lod - 1, 2 * nx + (k & 1), 2 * nz + (k >> 1), x, y, z, radius, minX, minZ, maxX, maxZ, visitor);
        visitor.after(lod, nx, nz);
    }

    /** The shards a node's cells and margin of {@code margin} cells fall in: first and last, x then z. */
    static int[] shards(int lod, int nx, int nz, int margin) {
        int side = TerrainTile.side(lod), x0 = nx * CELLS - margin, z0 = nz * CELLS - margin, x1 = (nx + 1) * CELLS + margin - 1, z1 = (nz + 1) * CELLS + margin - 1;
        return new int[]{Math.floorDiv(x0, side), Math.floorDiv(x1, side), Math.floorDiv(z0, side), Math.floorDiv(z1, side)};
    }
}
