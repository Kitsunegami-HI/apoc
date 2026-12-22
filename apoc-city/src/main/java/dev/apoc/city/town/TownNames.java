package dev.apoc.city.town;

import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * What a town is called: one of the {@code apoc_city.town.name.<n>} of the language files, by the world's seed and where
 * its centre is, and after it whether it is a town or, a big one, a city. The same whenever it is asked.
 */
public final class TownNames {
    /** How many names there are, numbered from 0. */
    public static final int NAMES = 64;
    /** From this radius on, in blocks, it is a city. */
    static final int CITY = 190;

    private TownNames() {}

    public static MutableComponent of(long seed, int centreX, int centreZ, int radius) {
        return Component.translatable(radius >= CITY ? "apoc_city.town.city" : "apoc_city.town.town", Component.translatable("apoc_city.town.name." + number(seed, centreX, centreZ)));
    }

    static int number(long seed, int x, int z) {
        return (int) Math.floorMod(HashCommon.murmurHash3(HashCommon.murmurHash3(seed ^ 0x7C5DL) + x * 0x9E3779B97F4A7C15L + z * 0xC2B2AE3D27D4EB4FL), (long) NAMES);
    }
}
