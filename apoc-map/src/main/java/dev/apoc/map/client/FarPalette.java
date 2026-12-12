package dev.apoc.map.client;

import net.minecraft.world.level.material.MapColor;

/**
 * The far view's colours: a map colour as the blocks that show it look from far above, with vanilla's light on each
 * face. Map colours are a map's palette (grass a bright yellow green, leaves a saturated green, water a pure blue); the
 * commonest are swapped for the colour of their blocks in daylight, the rest are the map's own as a map shows flat
 * ground. Pure: tested on its own.
 */
final class FarPalette {
    /** Vanilla's light on a block's faces: up, north and south, east and west ({@code Direction}'s shade in a level). */
    static final float TOP = 1.0f, NORTH_SOUTH = 0.8f, EAST_WEST = 0.6f;
    /** How deep the ground's own colour reaches down a wall before it turns to stone (grass, then dirt, then stone). */
    static final int SOIL = 3;

    private FarPalette() {}

    /** The colour of a map colour's blocks seen from far above, RGB; water shaded by depth. */
    static int rgb(int colour, int depth) {
        if (depth > 0 && (colour == MapColor.WATER.id || colour == MapColor.ICE.id)) {
            int[] shades = colour == MapColor.ICE.id ? ICE : WATER;
            return shades[waterBand(depth)];
        }
        return switch (colour) {
            case 1 -> 0x6E9A43;   // GRASS: a grass block's top in a temperate biome
            case 2 -> 0xD9CC9C;   // SAND
            case 5 -> 0x95B4EC;   // ICE: packed ice
            case 7 -> 0x3B6E22;   // PLANT: leaves
            case 8 -> 0xEEF3F3;   // SNOW
            case 10 -> 0x8B6446;  // DIRT
            case 11 -> 0x7C7C7C;  // STONE
            case 12 -> WATER[2];  // WATER without a depth
            case 13 -> 0x9F8352;  // WOOD: planks
            case 15 -> 0xB5652D;  // COLOR_ORANGE: red sand
            case 34 -> 0x664A26;  // PODZOL
            case 0 -> 0x101014;   // NONE: nothing (void)
            default -> scale(MapColor.byId(colour).col, 220 / 255f);
        };
    }

    /** Water from shallow (the bed shows through) to deep: flat, in a few bands, so the bands merge into large faces. */
    private static final int[] WATER = {0x5583C4, 0x426FBA, 0x3863B0, 0x2F57A3, 0x284A8F};
    private static final int[] ICE = {0x9DBAEE, 0x95B4EC, 0x8EAEE8, 0x88A8E4, 0x82A2E0};

    /** The water band of a depth: 1, 2–3, 4–7, 8–15, 16 and deeper. */
    static int waterBand(int depth) {
        return depth <= 1 ? 0 : depth <= 3 ? 1 : depth <= 7 ? 2 : depth <= 15 ? 3 : 4;
    }

    /**
     * What a wall of ground shows below its top {@link #SOIL} blocks: stone under soil, snow and sand; the same colour
     * for what is that all through (leaves, water, wood, stone).
     */
    static int deep(int colour) {
        return switch (colour) {
            case 1, 8, 10, 34, 24 -> MapColor.STONE.id; // grass, snow, dirt, podzol, mycelium
            case 2 -> MapColor.SAND.id;                 // sandstone
            case 15 -> MapColor.TERRACOTTA_ORANGE.id;   // red sand over terracotta
            default -> colour;
        };
    }

    /** What a wall shows in its top {@link #SOIL} blocks: the dirt under grass, the rest as their top. */
    static int side(int colour) {
        return colour == MapColor.GRASS.id || colour == MapColor.PODZOL.id || colour == MapColor.COLOR_PURPLE.id ? MapColor.DIRT.id : colour;
    }

    static int scale(int rgb, float f) {
        int r = Math.min(255, Math.round((rgb >> 16 & 0xFF) * f)), g = Math.min(255, Math.round((rgb >> 8 & 0xFF) * f)),
                b = Math.min(255, Math.round((rgb & 0xFF) * f));
        return r << 16 | g << 8 | b;
    }
}
