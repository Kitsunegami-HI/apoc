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
                    "bite is what apoc-medical reads for infection, so this sets how often infection comes up (design",
                    "decision 31: 25%).")
            .defineInRange("biteChance", 0.25, 0.0, 1.0);

    static final ModConfigSpec.DoubleValue ARMLESS_REACH = BUILDER
            .comment("How far one with no arms left reaches, as a share of the usual melee reach (design decision 31: much",
                    "shorter, a bite at the face rather than a swipe). 1 is the usual reach, 0 only what it touches.")
            .defineInRange("armlessReach", 0.3, 0.0, 1.0);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private MobsConfig() {}

    public static float biteChance() {
        return (float) (SPEC.isLoaded() ? BITE_CHANCE.getAsDouble() : BITE_CHANCE.getDefault());
    }

    public static double armlessReach() {
        return SPEC.isLoaded() ? ARMLESS_REACH.getAsDouble() : ARMLESS_REACH.getDefault();
    }
}
