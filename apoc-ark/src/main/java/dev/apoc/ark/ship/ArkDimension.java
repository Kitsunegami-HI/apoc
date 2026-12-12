package dev.apoc.ark.ship;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * The ark's dimension. apoc-ark brings its own, {@link #ARK} ({@code data/apoc_ark/dimension/ark.json}): open sky over
 * the void, one warm biome so it rains but never snows or freezes (decision 24), nothing spawns. The hull is placed in
 * the configured one ({@code [ark] dimension}, this by default); the city is built in it and its blocks never move.
 * "Sailing" only changes which surface region the ark hovers over.
 */
public final class ArkDimension {
    /** apoc-ark's own sky dimension. */
    public static final ResourceKey<Level> ARK = ResourceKey.create(Registries.DIMENSION, ApocArk.id("ark"));
    /** apoc-ark's own dimension for the personal cabins: one room for each player, on a grid ({@code CabinPlot}). */
    public static final ResourceKey<Level> CABINS = ResourceKey.create(Registries.DIMENSION, ApocArk.id("cabins"));

    private ArkDimension() {}

    /** The dimension the hull is placed in. */
    public static ResourceKey<Level> key() {
        return ArkConfig.ship().dimension();
    }

    /** The level the hull is placed in, or null if that dimension is missing (its data pack turned off). */
    public static @Nullable ServerLevel level(MinecraftServer server) {
        return server.getLevel(key());
    }

    /** The dimension the personal cabins are in ({@code [cabins] dimension}). */
    public static ResourceKey<Level> cabinsKey() {
        return ArkConfig.cabins().dimension();
    }

    /** Whether {@code dimension} is the one the personal cabins are in. */
    public static boolean isCabins(ResourceKey<Level> dimension) {
        return dimension.equals(cabinsKey());
    }

    /** Whether {@code level} is one of the ark's dimensions ({@code arkDimensions}): no fire spreads there. */
    public static boolean isArk(Level level) {
        return ArkConfig.rules().isArk(level.dimension());
    }
}
