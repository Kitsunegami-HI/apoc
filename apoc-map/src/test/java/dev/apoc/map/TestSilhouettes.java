package dev.apoc.map;

import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.MapColor;

/** Silhouettes for tests: the corner at 0, 60, 0. */
public final class TestSilhouettes {
    public interface Columns {
        /** Lowest and highest block of a column, null for an empty one. */
        int[] at(int cx, int cz);
    }

    private TestSilhouettes() {}

    public static Silhouette of(int cellsX, int cellsZ, Columns columns) {
        Silhouette.Builder b = new Silhouette.Builder(new BoundingBox(0, 60, 0, cellsX * Silhouette.CELL - 1, 120, cellsZ * Silhouette.CELL - 1));
        for (int z = 0; z < cellsZ; z++) {
            for (int x = 0; x < cellsX; x++) {
                int[] c = columns.at(x, z);
                if (c != null) b.column(x * Silhouette.CELL, z * Silhouette.CELL, c[0], c[1], MapColor.STONE);
            }
        }
        return b.build(1);
    }
}
