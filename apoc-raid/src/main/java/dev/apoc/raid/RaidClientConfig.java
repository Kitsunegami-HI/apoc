package dev.apoc.raid;

import net.neoforged.neoforge.common.ModConfigSpec;

/** apoc-raid's client config ({@code apoc_raid-client.toml}). Holds no client classes, so it loads on any side. */
public final class RaidClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static final ModConfigSpec.BooleanValue SEARCH_HINTS = BUILDER
            .comment("Under the crosshair, name what can be searched there (a container, a corpse) and whether it has been searched.",
                    "In creative mode a container's loot marks show too.")
            .define("searchHints", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private RaidClientConfig() {}

    public static boolean searchHints() {
        return !SPEC.isLoaded() || SEARCH_HINTS.getAsBoolean();
    }
}
