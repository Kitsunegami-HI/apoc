package dev.apoc.map.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** apoc-map's client config ({@code config/apoc_map-client.toml}): how far the far view reaches on this machine. */
public final class MapClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static final ModConfigSpec.IntValue FAR_RADIUS = BUILDER
            .comment("How far the terrain seen far below the ark reaches, in blocks, at most (the mod showing it may ask for less).",
                    "Nearer saves a little GPU time and memory; the far end fades into the sky either way.")
            .defineInRange("farViewRadius", 12_288, 1024, 16_384);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private MapClientConfig() {}

    static double farRadius() {
        return SPEC.isLoaded() ? FAR_RADIUS.getAsInt() : FAR_RADIUS.getDefault();
    }
}
