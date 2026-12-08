package dev.apoc.mobs;

import dev.apoc.mobs.threat.Threat;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-mobs' server config ({@code serverconfig/apoc_mobs-server.toml}): how the threat level is reckoned, what it does
 * to the infected's numbers, how often they bite, and how much they may break. The defaults are the mod on its own; the pack changes the
 * griefing rule (design doc, core guardrails: mobGriefing off, the infected on their own budget).
 */
public final class MobsConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.comment("The threat level T (0-100), fixed for each infected when it spawns.").push("threat");
    }

    static final ModConfigSpec.EnumValue<Threat.Source> SOURCE = BUILDER
            .comment("Where T comes from. AUTO: the region's miasma when a mod provides region queries (apoc-raid),",
                    "otherwise LOCAL. REGION: always the region's miasma (0 without a provider). LOCAL: the world's age",
                    "and how long players have spent in the chunk.")
            .defineEnum("source", Threat.Source.AUTO);

    static final ModConfigSpec.DoubleValue DAYS_FOR_HALF = BUILDER
            .comment("LOCAL: in-game days for the world's age to give half of T (50); it gives no more than that.")
            .defineInRange("daysForHalf", 100.0, 1.0, 100000.0);

    static final ModConfigSpec.DoubleValue HOURS_FOR_HALF = BUILDER
            .comment("LOCAL: hours players have spent in the chunk (vanilla's inhabited time) for the other half of T.")
            .defineInRange("hoursForHalf", 50.0, 0.1, 100000.0);

    static final ModConfigSpec.DoubleValue HEALTH_PER_LEVEL = BUILDER
            .comment("Health added per level of T, as a share of the base (0.005: +50% at T 100). The core does not",
                    "harden: the higher T, the more aiming for it pays.")
            .defineInRange("healthPerLevel", 0.005, 0.0, 1.0);

    static final ModConfigSpec.DoubleValue DAMAGE_PER_LEVEL = BUILDER
            .comment("Attack damage added per level of T, as a share of the base.")
            .defineInRange("damagePerLevel", 0.005, 0.0, 1.0);

    static final ModConfigSpec.DoubleValue SPEED_PER_LEVEL = BUILDER
            .comment("Speed added per level of T, as a share of the base.")
            .defineInRange("speedPerLevel", 0.001, 0.0, 1.0);

    static {
        BUILDER.pop();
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
        BUILDER.comment("Breaking doors and barricades.").push("breaking");
    }

    static final ModConfigSpec.BooleanValue OBEY_MOB_GRIEFING = BUILDER
            .comment("Follow the mobGriefing game rule. The pack turns mobGriefing off for everything else and this",
                    "off, so the infected break only by their own budget below. Protection mods and the ark's hull are",
                    "asked either way.")
            .define("obeyMobGriefing", true);

    static final ModConfigSpec.IntValue PER_SECOND = BUILDER
            .comment("Blocks all the infected on the server may break per second.")
            .defineInRange("perSecond", 8, 0, 1000);

    static final ModConfigSpec.IntValue PER_CHUNK = BUILDER
            .comment("Blocks they may break in one chunk per ten seconds.")
            .defineInRange("perChunkPerTenSeconds", 4, 0, 1000);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private MobsConfig() {}

    public static Threat.Source threatSource() {
        return SPEC.isLoaded() ? SOURCE.get() : SOURCE.getDefault();
    }

    public static Threat.Local local() {
        return new Threat.Local(value(DAYS_FOR_HALF), value(HOURS_FOR_HALF));
    }

    public static double healthPerLevel() {
        return value(HEALTH_PER_LEVEL);
    }

    public static double damagePerLevel() {
        return value(DAMAGE_PER_LEVEL);
    }

    public static double speedPerLevel() {
        return value(SPEED_PER_LEVEL);
    }

    public static float biteChance() {
        return (float) value(BITE_CHANCE);
    }

    public static boolean obeyMobGriefing() {
        return SPEC.isLoaded() ? OBEY_MOB_GRIEFING.getAsBoolean() : OBEY_MOB_GRIEFING.getDefault();
    }

    public static int perSecond() {
        return SPEC.isLoaded() ? PER_SECOND.getAsInt() : PER_SECOND.getDefault();
    }

    public static int perChunk() {
        return SPEC.isLoaded() ? PER_CHUNK.getAsInt() : PER_CHUNK.getDefault();
    }

    /** For tests: sets the per-chunk budget, returning the old value. Only while the config is loaded. */
    public static int setPerChunkForTests(int perChunk) {
        int was = perChunk();
        PER_CHUNK.set(perChunk);
        return was;
    }

    /** For tests: sets the griefing rule, returning the old value. Only while the config is loaded. */
    public static boolean setObeyMobGriefing(boolean obey) {
        boolean was = obeyMobGriefing();
        OBEY_MOB_GRIEFING.set(obey);
        return was;
    }

    private static double value(ModConfigSpec.DoubleValue v) {
        return SPEC.isLoaded() ? v.getAsDouble() : v.getDefault();
    }

    public static double armlessReach() {
        return SPEC.isLoaded() ? ARMLESS_REACH.getAsDouble() : ARMLESS_REACH.getDefault();
    }
}
