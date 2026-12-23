package dev.apoc.map.client;

import net.minecraft.world.level.material.MapColor;

/**
 * The far view's colours: a map colour as the blocks that show it look from far above, with vanilla's light on each
 * face. Map colours are a map's palette (grass a bright yellow green, leaves a saturated green, water a pure blue); the
 * commonest are swapped for the colour of their blocks in daylight, the rest are the map's own as a map shows flat
 * ground. The blocks are as the pack has them: the game's own toned down (apoc-facility's {@code apoc_fx/tone/world.json}:
 * the ground near by would else be greyer than the same ground far off), and the turf, soil and leaves of its land, whose
 * map colours are the ones named so here. Pure: tested on its own.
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
            case 1 -> 0x737E58;   // GRASS: a grass block's top in a temperate biome
            case 2 -> 0xC4BDA2;   // SAND
            case 5 -> 0x95A6C6;   // ICE: packed ice
            case 7 -> 0x4A5C41;   // PLANT: leaves
            case 8 -> 0xDFE1E1;   // SNOW
            case 10 -> 0x76604F;  // DIRT
            case 11 -> 0x737373;  // STONE
            case 12 -> WATER[2];  // WATER without a depth
            case 13 -> 0x8A7B60;  // WOOD: planks
            case 15 -> 0x916445;  // COLOR_ORANGE: red sand
            case 22 -> 0x938F89;  // COLOR_LIGHT_GRAY: ash
            case 26 -> 0x4C473A;  // COLOR_BROWN: soil, withered leaves
            case 34 -> 0x564632;  // PODZOL
            case 36 -> 0x918878;  // TERRACOTTA_WHITE: cracked mud
            case 41 -> 0x5C6246;  // TERRACOTTA_LIGHT_GREEN: turf and what grows on it
            case 43 -> 0x656561;  // TERRACOTTA_GRAY: tuff
            case 44 -> 0x6E695B;  // TERRACOTTA_LIGHT_GRAY: dead wood
            case 49 -> 0x4A533D;  // TERRACOTTA_GREEN: leaves of the pack's trees
            case 51 -> 0x544E47;  // TERRACOTTA_BLACK: burnt soil
            case 0 -> 0x101014;   // NONE: nothing (void)
            default -> scale(MapColor.byId(colour).col, 220 / 255f);
        };
    }

    /** Water from shallow (the bed shows through) to deep: flat, in a few bands, so the bands merge into large faces. */
    private static final int[] WATER = {0x5F8175, 0x4F6E68, 0x46625F, 0x3D5656, 0x344A4A};
    private static final int[] ICE = {0x9CACC9, 0x95A6C6, 0x8FA1C1, 0x899BBD, 0x8496B8};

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
            case 1, 8, 10, 34, 24, 26, 36, 41, 51 -> MapColor.STONE.id; // grass, snow, dirt, podzol, mycelium, soil, cracked mud, turf, burnt soil
            case 2 -> MapColor.SAND.id;                 // sandstone
            case 15 -> MapColor.TERRACOTTA_ORANGE.id;   // red sand over terracotta
            default -> colour;
        };
    }

    /** What a wall shows in its top {@link #SOIL} blocks: the dirt under grass, the soil under turf and cracked mud, the rest as their top. */
    static int side(int colour) {
        if (colour == MapColor.TERRACOTTA_LIGHT_GREEN.id || colour == MapColor.TERRACOTTA_WHITE.id) return MapColor.COLOR_BROWN.id;
        return colour == MapColor.GRASS.id || colour == MapColor.PODZOL.id || colour == MapColor.COLOR_PURPLE.id ? MapColor.DIRT.id : colour;
    }

    static int scale(int rgb, float f) {
        int r = Math.min(255, Math.round((rgb >> 16 & 0xFF) * f)), g = Math.min(255, Math.round((rgb >> 8 & 0xFF) * f)),
                b = Math.min(255, Math.round((rgb & 0xFF) * f));
        return r << 16 | g << 8 | b;
    }
}
