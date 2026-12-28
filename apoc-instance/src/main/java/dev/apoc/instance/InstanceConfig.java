package dev.apoc.instance;

import net.neoforged.neoforge.common.ModConfigSpec;

/** apoc-instance's server config ({@code serverconfig/apoc_instance-server.toml}). */
public final class InstanceConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.IntValue MOST_OPEN = BUILDER
            .comment("How many instances there may be at a time, whoever's they are; one more has to wait until one of them is over.",
                    "What costs time is the people and the mobs in them, not the ground: one with nobody in it stands still.")
            .defineInRange("mostOpen", 8, 1, 256);

    static final ModConfigSpec SPEC = BUILDER.build();

    private InstanceConfig() {}

    public static int mostOpen() {
        return MOST_OPEN.get();
    }
}
