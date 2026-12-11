package dev.apoc.guns;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-guns' server config ({@code serverconfig/apoc_guns-server.toml}): what comes of a gun that is worn, and what it
 * costs to repair one oneself. How long guns last is data ({@link dev.apoc.guns.wear.Lasting}).
 */
public final class GunsConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.comment("Worn guns, in players' hands. How much a gun has left is told as a share of a new one: 1 is new, 0 worn out.").push("wear");
    }

    private static final ModConfigSpec.DoubleValue SPREADS_BELOW = BUILDER
            .comment("With less left than this it shoots wider and weaker, the more so the less there is left.")
            .defineInRange("spreadsBelow", 0.7, 0.0, 1.0);
    private static final ModConfigSpec.DoubleValue WORST_SPREAD = BUILDER
            .comment("How many times as wide, with nothing left.")
            .defineInRange("worstSpread", 3.0, 1.0, 100.0);
    private static final ModConfigSpec.DoubleValue WORST_DAMAGE = BUILDER
            .comment("How much of the damage, with nothing left.")
            .defineInRange("worstDamage", 0.85, 0.0, 1.0);
    private static final ModConfigSpec.DoubleValue JAMS_BELOW = BUILDER
            .comment("With less left than this it jams now and then, the more often the less there is left.")
            .defineInRange("jamsBelow", 0.4, 0.0, 1.0);
    private static final ModConfigSpec.DoubleValue WORST_JAMS = BUILDER
            .comment("How often, with nothing left: the chance of it at each shot.")
            .defineInRange("worstJams", 0.04, 0.0, 1.0);

    static {
        BUILDER.pop();
        BUILDER.push("repair");
    }

    private static final ModConfigSpec.DoubleValue OWN_LOSS = BUILDER
            .comment("What repairing a gun oneself takes off what it can have again, as a share of what it gives back:",
                    "with 0.25, giving it back 0.4 costs it 0.1.")
            .defineInRange("ownLoss", 0.25, 0.0, 1.0);

    static {
        BUILDER.pop();
    }

    static final ModConfigSpec SPEC = BUILDER.build();

    private GunsConfig() {}

    public static double spreadsBelow() {
        return SPREADS_BELOW.get();
    }

    public static double worstSpread() {
        return WORST_SPREAD.get();
    }

    public static double worstDamage() {
        return WORST_DAMAGE.get();
    }

    public static double jamsBelow() {
        return JAMS_BELOW.get();
    }

    public static double worstJams() {
        return WORST_JAMS.get();
    }

    public static double ownLoss() {
        return OWN_LOSS.get();
    }
}
