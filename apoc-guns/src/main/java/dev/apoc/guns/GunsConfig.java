package dev.apoc.guns;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-guns' server config ({@code serverconfig/apoc_guns-server.toml}): what comes of a gun that is worn, and what it
 * costs to repair one oneself; armour against bullets. How long guns last is data ({@link dev.apoc.guns.wear.Lasting}).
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
        BUILDER.comment("Armour against bullets. Which pieces are armour, of what class, is data (apoc_guns/armour); how well each calibre",
                "gets through, too (apoc_guns/penetration), ten to a class: a bullet 10 better than what the armour is worth now always",
                "gets through, 10 worse never, and between as far as it goes.").push("armour");
    }

    private static final ModConfigSpec.DoubleValue DEFAULT_PENETRATION = BUILDER
            .comment("The penetration of a calibre the data says nothing of.")
            .defineInRange("defaultPenetration", 25.0, 0.0, 1000.0);
    private static final ModConfigSpec.DoubleValue STOPPED_WEAR = BUILDER
            .comment("How much a bullet the armour stops wears it, for each point of the bullet's damage, in the armour's points.")
            .defineInRange("stoppedWear", 1.0, 0.0, 100.0);
    private static final ModConfigSpec.DoubleValue PIERCED_WEAR = BUILDER
            .comment("How much a bullet that gets through wears it, likewise.")
            .defineInRange("piercedWear", 0.5, 0.0, 100.0);
    private static final ModConfigSpec.DoubleValue PLAIN_BLUNT = BUILDER
            .comment("Armour not in the data (vanilla's, of any material) counts as class 1: how much of a bullet it stops still hurts.")
            .defineInRange("plainBlunt", 0.5, 0.0, 1.0);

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

    public static double defaultPenetration() {
        return SPEC.isLoaded() ? DEFAULT_PENETRATION.get() : 25.0;
    }

    public static double stoppedWear() {
        return SPEC.isLoaded() ? STOPPED_WEAR.get() : 1.0;
    }

    public static double piercedWear() {
        return SPEC.isLoaded() ? PIERCED_WEAR.get() : 0.5;
    }

    public static double plainBlunt() {
        return SPEC.isLoaded() ? PLAIN_BLUNT.get() : 0.5;
    }
}
