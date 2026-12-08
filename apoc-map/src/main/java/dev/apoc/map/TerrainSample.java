package dev.apoc.map;

import net.minecraft.world.level.material.MapColor;

/**
 * One sample of the terrain summary (a square of {@value TerrainTile#FINEST_STEP} by {@value TerrainTile#FINEST_STEP}
 * block columns at the finest level of detail).
 *
 * @param height the surface: one above the top block that shows on a map (for water, one above the water)
 * @param colour the {@link MapColor} id most of the columns show (0–63)
 * @param depth  how deep the fluid under the surface is, in blocks (0 on dry land)
 */
public record TerrainSample(int height, int colour, int depth) {
    public MapColor mapColor() {
        return MapColor.byId(colour);
    }

    /** Whether the surface is a fluid (water, lava). */
    public boolean wet() {
        return depth > 0;
    }
}
