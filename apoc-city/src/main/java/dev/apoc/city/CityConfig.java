package dev.apoc.city;

import net.neoforged.neoforge.common.ModConfigSpec;

/** apoc-city's server config ({@code serverconfig/apoc_city-server.toml}; a pack ships its copy in {@code defaultconfigs/}). */
public final class CityConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.BooleanValue TOWNS = BUILDER
            .comment("Server: whether the overworld gets this mod's towns (The Lost Cities' profile apoc_town) when nobody has",
                    "chosen a profile for it: not in the world's own settings, nor as selectedProfile in The Lost Cities' config,",
                    "and the player who made it did not set The Lost Cities to Disabled (\"Cities\", in the making of a world).",
                    "The world keeps the profile it was first loaded with; turning this off later changes nothing in it.")
            .define("towns", true);

    static final ModConfigSpec SPEC = BUILDER.build();

    private CityConfig() {}

    public static boolean towns() {
        return SPEC.isLoaded() ? TOWNS.getAsBoolean() : TOWNS.getDefault();
    }
}
