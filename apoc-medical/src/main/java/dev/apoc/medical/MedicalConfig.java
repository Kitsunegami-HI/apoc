package dev.apoc.medical;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-medical's server config ({@code serverconfig/apoc_medical-server.toml}): numbers for the body, and pack rules,
 * which are off by default: the mod on its own plays as plain survival, and the modpack turns them on (design doc, core
 * guardrails).
 */
public final class MedicalConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.comment("The body.").push("body");
    }

    static final ModConfigSpec.DoubleValue LIMB_OVERFLOW = BUILDER
            .comment("Damage an empty arm or leg cannot take, now or from later hits, goes on to the abdomen and the chest",
                    "times this. A first guess, to be tuned in M1 play.")
            .defineInRange("limbOverflow", 0.7, 0.0, 1.0);

    static final ModConfigSpec.IntValue DOWNED_SECONDS = BUILDER
            .comment("How long a downed player lasts before bleeding out, in seconds (design doc: 90).")
            .defineInRange("downedSeconds", 90, 1, 3600);

    static {
        BUILDER.pop();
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

    /** The share of what an empty limb cannot take that goes on to the abdomen and the chest. */
    public static float limbOverflow() {
        return (float) (SPEC.isLoaded() ? LIMB_OVERFLOW.getAsDouble() : LIMB_OVERFLOW.getDefault());
    }

    /** How long a downed player lasts before bleeding out, in ticks. */
    public static int downedTicks() {
        return 20 * (SPEC.isLoaded() ? DOWNED_SECONDS.getAsInt() : DOWNED_SECONDS.getDefault());
    }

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
