package dev.apoc.land;

import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code apoc_land-common.toml}. */
public final class LandConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue LAND = BUILDER
            .comment("Whether the overworld's biomes look as after the end of the world. Off, the land is the game's own. As a world is loaded; what is made of it already stays.")
            .define("land", true);
    static final ModConfigSpec SPEC = BUILDER.build();

    private LandConfig() {}
}
