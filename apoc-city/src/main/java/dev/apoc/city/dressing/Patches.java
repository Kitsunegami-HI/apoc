package dev.apoc.city.dressing;

import it.unimi.dsi.fastutil.HashCommon;

/**
 * Where patches are and how thick, from the place alone: whichever chunk is made first, the same grows at a wall that two
 * of them share. The ground, or a wall, is cut into stretches; each may have one patch, somewhere in it.
 */
final class Patches {
    private Patches() {}

    static long dice(long seed, int x, int y, int z) {
        return HashCommon.murmurHash3(HashCommon.murmurHash3(HashCommon.murmurHash3(seed ^ x * 0x9E3779B97F4A7C15L) ^ z * 0xC2B2AE3D27D4EB4FL) ^ y * 0x165667B19E3779F9L);
    }

    /** From 0 to 1, of the {@code n}th few bits of {@code dice}. */
    static float roll(long dice, int n) {
        return (dice >>> 12 * n & 0xFFF) / 4096f;
    }

    /**
     * How thick a patch is at {@code at} along a line (a wall): 1 in its middle, 0 at its edge and where there is none.
     *
     * @param line  tells the line from others
     * @param patch the length of a stretch
     */
    static float along(long seed, long line, int at, int patch, float chance) {
        float thickest = 0;
        for (int k = Math.floorDiv(at, patch) - 1; k <= Math.floorDiv(at, patch) + 1; k++) {
            long dice = dice(seed ^ HashCommon.murmurHash3(line), k, 1, 0);
            if (roll(dice, 0) >= chance) continue;
            float middle = (k + roll(dice, 1)) * patch, half = half(dice, patch);
            thickest = Math.max(thickest, 1 - Math.abs(at + 0.5f - middle) / half);
        }
        return thickest;
    }

    /** The same on the ground, where a patch is round. */
    static float across(long seed, int x, int z, int patch, float chance) {
        float thickest = 0;
        for (int i = Math.floorDiv(x, patch) - 1; i <= Math.floorDiv(x, patch) + 1; i++) {
            for (int k = Math.floorDiv(z, patch) - 1; k <= Math.floorDiv(z, patch) + 1; k++) {
                long dice = dice(seed, i, 2, k);
                if (roll(dice, 0) >= chance) continue;
                float dx = x + 0.5f - (i + roll(dice, 1)) * patch, dz = z + 0.5f - (k + roll(dice, 3)) * patch;
                thickest = Math.max(thickest, 1 - (float) Math.sqrt(dx * dx + dz * dz) / half(dice, patch));
            }
        }
        return thickest;
    }

    /** Smooth hills and hollows from 0 to 1, {@code wide} blocks from one to the next. */
    static float waves(long seed, int x, int z, int wide) {
        int i = Math.floorDiv(x, wide), k = Math.floorDiv(z, wide);
        float u = ease((x - i * wide) / (float) wide), v = ease((z - k * wide) / (float) wide);
        float a = roll(dice(seed, i, 5, k), 0), b = roll(dice(seed, i + 1, 5, k), 0), c = roll(dice(seed, i, 5, k + 1), 0), d = roll(dice(seed, i + 1, 5, k + 1), 0);
        return (a + (b - a) * u) * (1 - v) + (c + (d - c) * u) * v;
    }

    private static float ease(float t) {
        return t * t * (3 - 2 * t);
    }

    /** Half the width of a patch: from a quarter to half of its stretch, and never less than a block. */
    private static float half(long dice, int patch) {
        return Math.max(1, patch * (0.25f + 0.25f * roll(dice, 2)));
    }
}
