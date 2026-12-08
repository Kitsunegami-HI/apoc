package dev.apoc.map.client;

import dev.apoc.map.TerrainTile;
import net.minecraft.world.level.material.MapColor;

/**
 * The colour of each sample on the 2D map: the block's map colour (as on a vanilla map), lit from the north-west by the
 * slope around it (hill shading), and water darker the deeper it is. Unknown samples are fully transparent, so whatever
 * the map draws under the tiles shows there. Pure: no GL, so it is tested on its own.
 */
public final class MapShading {
    /** Where the light comes from: north-west (−x, −z) and well above. */
    private static final float LX = -1, LY = 1.6f, LZ = -1;
    private static final float LIGHT_LENGTH = (float) Math.sqrt(LX * LX + LY * LY + LZ * LZ);
    /** Slopes are drawn steeper than they are, so gentle ground still reads at 4 blocks a sample. */
    private static final float RELIEF = 2.0f;
    /** A known sample with nothing in its columns (void). */
    static final int VOID = 0xFF101014;

    private MapShading() {}

    /** The ARGB colour of a sample. */
    public static int argb(TerrainTile tile, int sx, int sz) {
        if (!tile.known(sx, sz)) return 0;
        int colour = tile.colour(sx, sz);
        if (colour == MapColor.NONE.id) return VOID;
        int rgb = MapColor.byId(colour).col;
        int depth = tile.depth(sx, sz);
        float factor = depth > 0 ? water(depth) : light(tile, sx, sz);
        return 0xFF000000 | scale(rgb >> 16 & 0xFF, factor) << 16 | scale(rgb >> 8 & 0xFF, factor) << 8 | scale(rgb & 0xFF, factor);
    }

    /** Deeper water is darker, down to 55% at 16 blocks and below. */
    static float water(int depth) {
        return 1 - 0.45f * Math.min(depth, 16) / 16f;
    }

    /** Lambert light on the slope, relative to flat ground (1 on the flat), kept within 0.5–1.3. */
    static float light(TerrainTile tile, int sx, int sz) {
        int h = tile.height(sx, sz);
        float step = tile.step();
        float dx = (neighbour(tile, sx + 1, sz, h) - neighbour(tile, sx - 1, sz, h)) / (2 * step) * RELIEF;
        float dz = (neighbour(tile, sx, sz + 1, h) - neighbour(tile, sx, sz - 1, h)) / (2 * step) * RELIEF;
        // The surface normal is (-dx, 1, -dz), unnormalised.
        float length = (float) Math.sqrt(dx * dx + 1 + dz * dz);
        float lambert = (-dx * LX + LY - dz * LZ) / (length * LIGHT_LENGTH);
        float flat = LY / LIGHT_LENGTH;
        return Math.max(0.5f, Math.min(1.3f, lambert / flat));
    }

    /** A neighbour's height; off the tile or unknown, the sample's own (flat there). */
    private static int neighbour(TerrainTile tile, int sx, int sz, int own) {
        if (sx < 0 || sz < 0 || sx >= tile.side() || sz >= tile.side() || !tile.known(sx, sz)) return own;
        return tile.height(sx, sz);
    }

    private static int scale(int channel, float factor) {
        return Math.max(0, Math.min(255, Math.round(channel * factor)));
    }

    /** ARGB to the ABGR order {@code NativeImage} keeps its pixels in. */
    static int abgr(int argb) {
        return argb & 0xFF00FF00 | (argb & 0xFF) << 16 | argb >> 16 & 0xFF;
    }
}
