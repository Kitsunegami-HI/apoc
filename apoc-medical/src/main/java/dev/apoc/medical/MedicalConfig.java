package dev.apoc.medical;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-medical's server config ({@code serverconfig/apoc_medical-server.toml}). Its pack rules are off by default: the
 * mod on its own plays as plain survival, and the modpack turns them on (design doc, core guardrails).
 */
public final class MedicalConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.comment("Pack rules: off by default, for a modpack to turn on.").push("pack");
    }

    static final ModConfigSpec.BooleanValue DISABLE_TOTEMS = BUILDER
            .comment("Totems of undying do nothing: a player whose head gives out dies.")
            .define("disableTotems", false);

    static final ModConfigSpec.BooleanValue IGNORE_MAX_HEALTH_BONUSES = BUILDER
            .comment("Modifiers that add to max health (effects, gear, other mods) do not make the body parts any bigger.",
                    "The hearts they add stay empty. Ones that lower max health still count.")
            .define("ignoreMaxHealthBonuses", false);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private MedicalConfig() {}

    public static boolean totemsDisabled() {
        return SPEC.isLoaded() && DISABLE_TOTEMS.getAsBoolean();
    }

    public static boolean ignoreMaxHealthBonuses() {
        return SPEC.isLoaded() && IGNORE_MAX_HEALTH_BONUSES.getAsBoolean();
    }

    /** For GameTests: sets both pack rules, runs {@code body}, and puts them back. */
    public static void withPackRules(boolean disableTotems, boolean ignoreMaxHealthBonuses, Runnable body) {
        boolean totems = DISABLE_TOTEMS.get(), bonuses = IGNORE_MAX_HEALTH_BONUSES.get();
        DISABLE_TOTEMS.set(disableTotems);
        IGNORE_MAX_HEALTH_BONUSES.set(ignoreMaxHealthBonuses);
        try {
            body.run();
        } finally {
            DISABLE_TOTEMS.set(totems);
            IGNORE_MAX_HEALTH_BONUSES.set(bonuses);
        }
    }
}
