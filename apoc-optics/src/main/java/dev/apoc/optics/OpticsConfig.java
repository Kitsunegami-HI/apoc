package dev.apoc.optics;

import net.neoforged.neoforge.common.ModConfigSpec;

/** apoc-optics' server config ({@code serverconfig/apoc_optics-server.toml}), which clients are sent. */
public final class OpticsConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.push("night");
    }

    private static final ModConfigSpec.BooleanValue DARKNESS = BUILDER
            .comment("Whether the dark is dark: without a lamp or goggles one sees next to nothing at night and underground.")
            .define("darkness", true);

    static {
        BUILDER.pop();
    }

    static final ModConfigSpec SPEC = BUILDER.build();

    private OpticsConfig() {}

    /** False too while there is no world, and so no config. */
    public static boolean darkness() {
        return SPEC.isLoaded() && DARKNESS.get();
    }
}
