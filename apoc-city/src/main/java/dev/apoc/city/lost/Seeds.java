package dev.apoc.city.lost;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.Random;
import mcjty.lostcities.config.LostCityProfile;

/**
 * The dice The Lost Cities throws for a town, with the world's seed in them. It throws them by the chunk alone, so every
 * world has its towns in the same places; the numbers told apart here ({@code salt}) are the same for its two copies of
 * each throw, the one that builds and the one that plans the highways.
 */
public final class Seeds {
    private static final long CENTRE = 0x7C1D, RADIUS = 0x7C2D, STYLE = 0x7C3D, BUILDINGS = 0x7C4D, LOT = 0x7C5D, FRONTAGE = 0x7C6D, HIGHWAY = 0x7C8D;

    /** The nearest two towns' centres may be by our profile, in chunks: thrown by themselves, every third town would lie half in another. */
    public static final int APART = 16;

    private Seeds() {}

    static Random random(long salt, long seed, int x, int z) {
        long h = HashCommon.murmurHash3(seed + salt * 0x9E3779B97F4A7C15L);
        h = HashCommon.murmurHash3(h ^ x * 0xD1B54A32D192ED03L);
        return new Random(HashCommon.murmurHash3(h ^ z * 0xABC98388FB8FAC03L));
    }

    /** How far apart the centres of a profile's towns are: as they fall in all but ours, which have as many as they say. */
    public static int apart(LostCityProfile profile) {
        return profile.getName().equals(TownProfile.NAME) ? APART : 0;
    }

    /** Whether a town grows round this chunk; {@code chance} is for each chunk that has no better one nearer than {@code apart}. */
    public static boolean centre(long seed, int x, int z, double chance, int apart) {
        double roll = roll(seed, x, z);
        if (roll >= chance) return false;
        for (int dx = -apart; dx <= apart; dx++) for (int dz = -apart; dz <= apart; dz++) if (dx * dx + dz * dz < apart * apart && roll(seed, x + dx, z + dz) < roll) return false;
        return true;
    }

    private static double roll(long seed, int x, int z) {
        return random(CENTRE, seed, x, z).nextDouble();
    }

    /** How far, in blocks, a town round this chunk reaches. */
    public static float radius(long seed, int x, int z, int least, int most) {
        return least + random(RADIUS, seed, x, z).nextInt(Math.max(1, most - least));
    }

    /** For which style a town round this chunk is of. */
    public static Random style(long seed, int x, int z) {
        return random(STYLE, seed, x, z);
    }

    /** For which building stands on a lot. */
    public static Random lot(long seed, int x, int z) {
        return random(LOT, seed, x, z);
    }

    /** For where the big buildings lie in the square with these coordinates. */
    public static Random buildings(long seed, int x, int z) {
        return random(BUILDINGS, seed, x, z);
    }

    /** For where a highway along one axis is broken in one stretch of it. */
    public static Random highway(long seed, int stretch, boolean alongX) {
        return random(HIGHWAY, seed, stretch, alongX ? 1 : 0);
    }

    /** For what stands before a house on one side of a street. */
    public static Random frontage(long seed, int x, int z, int side) {
        return random(FRONTAGE + side, seed, x, z);
    }
}
