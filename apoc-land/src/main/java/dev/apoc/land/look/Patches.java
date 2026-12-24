package dev.apoc.land.look;

import it.unimi.dsi.fastutil.HashCommon;

/**
 * Chance that goes by the place alone: whichever chunk is made first, the same comes out where two of them meet. (As in
 * apoc-city; mods do not use each other's classes.)
 */
public final class Patches {
    private Patches() {}

    public static long dice(long seed, int x, int y, int z) {
        return HashCommon.murmurHash3(HashCommon.murmurHash3(HashCommon.murmurHash3(seed ^ x * 0x9E3779B97F4A7C15L) ^ z * 0xC2B2AE3D27D4EB4FL) ^ y * 0x165667B19E3779F9L);
    }

    /** From 0 to 1, of the {@code n}th few bits of {@code dice}. */
    public static float roll(long dice, int n) {
        return (dice >>> 12 * n & 0xFFF) / 4096f;
    }

    /** How thick a round patch is there: 1 in its middle, 0 at its edge and where there is none. Each square of {@code patch} blocks has one by {@code chance}. */
    public static float across(long seed, int x, int z, int patch, float chance) {
        float thickest = 0;
        for (int i = Math.floorDiv(x, patch) - 1; i <= Math.floorDiv(x, patch) + 1; i++) {
            for (int k = Math.floorDiv(z, patch) - 1; k <= Math.floorDiv(z, patch) + 1; k++) {
                long dice = dice(seed, i, 2, k);
                if (roll(dice, 0) >= chance) continue;
                float dx = x + 0.5f - (i + roll(dice, 1)) * patch, dz = z + 0.5f - (k + roll(dice, 3)) * patch;
                thickest = Math.max(thickest, 1 - (float) Math.sqrt(dx * dx + dz * dz) / Math.max(1, patch * (0.25f + 0.25f * roll(dice, 2))));
            }
        }
        return thickest;
    }

    /** Smooth hills and hollows from 0 to 1, {@code wide} blocks from one to the next. */
    public static float waves(long seed, int x, int z, int wide) {
        int i = Math.floorDiv(x, wide), k = Math.floorDiv(z, wide);
        float u = ease((x - i * wide) / (float) wide), v = ease((z - k * wide) / (float) wide);
        float a = roll(dice(seed, i, 5, k), 0), b = roll(dice(seed, i + 1, 5, k), 0), c = roll(dice(seed, i, 5, k + 1), 0), d = roll(dice(seed, i + 1, 5, k + 1), 0);
        return (a + (b - a) * u) * (1 - v) + (c + (d - c) * u) * v;
    }

    /** How many blocks it is to the nearest of ways that wind through the land, about {@code apart} blocks from one another: the lines half way up {@link #waves}. */
    public static float path(long seed, int x, int z, int apart) {
        float here = waves(seed, x, z, apart), dx = waves(seed, x + 1, z, apart) - here, dz = waves(seed, x, z + 1, apart) - here;
        return Math.abs(here - 0.5f) / Math.max(0.35f / apart, (float) Math.sqrt(dx * dx + dz * dz));
    }

    private static float ease(float t) {
        return t * t * (3 - 2 * t);
    }
}
