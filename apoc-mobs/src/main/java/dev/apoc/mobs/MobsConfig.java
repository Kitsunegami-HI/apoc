package dev.apoc.mobs;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-mobs' server config ({@code serverconfig/apoc_mobs-server.toml}): balance numbers that are not data. The
 * defaults are the mod on its own.
 */
public final class MobsConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.comment("The infected's attacks.").push("attacks");
    }

    static final ModConfigSpec.DoubleValue BITE_CHANCE = BUILDER
            .comment("How often an infected with an arm left bites instead of clawing (one with no arms always bites). A",
                    "bite is what apoc-medical reads for infection, so this sets how often infection comes up.",
                    "The design doc only says the armless bite; 0.25 is a first guess, awaiting the owner's call.")
            .defineInRange("biteChance", 0.25, 0.0, 1.0);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private MobsConfig() {}

    public static float biteChance() {
        return (float) (SPEC.isLoaded() ? BITE_CHANCE.getAsDouble() : BITE_CHANCE.getDefault());
    }
}
