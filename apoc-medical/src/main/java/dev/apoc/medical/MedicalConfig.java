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

    static final ModConfigSpec.DoubleValue ABDOMEN_OVERFLOW = BUILDER
            .comment("Damage an empty abdomen cannot take (its own and what empty limbs pass on to it) goes on to the chest",
                    "times this: the belly spreads damage rather than soaking it (decision 15).")
            .defineInRange("abdomenOverflow", 1.5, 1.0, 3.0);

    static final ModConfigSpec.IntValue DOWNED_SECONDS = BUILDER
            .comment("How long a downed player lasts before bleeding out, in seconds (design doc: 90).")
            .defineInRange("downedSeconds", 90, 1, 3600);

    public static final ModConfigSpec.IntValue RESCUE_SECONDS = BUILDER
            .comment("How long one rescuer holds the use key on a downed player to get them up, in seconds (design doc: 5).",
                    "Several rescuers add up; the downed clock stands still while anyone is at it.")
            .defineInRange("rescueSeconds", 5, 1, 600);

    public static final ModConfigSpec.BooleanValue RESCUE_SQUAD_ONLY = BUILDER
            .comment("Only squad mates can get a downed player up (apoc-raid's squads; without it, scoreboard teams).",
                    "Off: anyone who is up can.")
            .define("rescueSquadOnly", false);

    public static final ModConfigSpec.IntValue LETHAL_WOUND_SECONDS = BUILDER
            .comment("Once got up, a lethally wounded player's chest (a tenth, hidden) drains away over this many seconds and",
                    "they die, unless a surgery kit stops it (design doc: about 10 minutes, half a game day).")
            .defineInRange("lethalWoundSeconds", 600, 1, 36000);

    public static final ModConfigSpec.BooleanValue NATURAL_REGENERATION = BUILDER
            .comment("Parts recover by themselves while the player is fed, on vanilla's clock and food cost (food 18 or more:",
                    "a heart's worth every 4 seconds; full and saturated: faster). Lightly hurt parts fill up; heavily hurt ones",
                    "(below half) recover slower and only to half; disabled ones (at zero) not at all. This replaces vanilla's",
                    "natural regeneration for players whatever the naturalRegeneration game rule says.")
            .define("naturalRegeneration", true);

    public static final ModConfigSpec.DoubleValue HEAVY_REGEN_RATE = BUILDER
            .comment("How fast a heavily hurt part recovers, against a lightly hurt one. A first guess.")
            .defineInRange("heavyRegenRate", 0.25, 0.0, 1.0);

    static {
        BUILDER.pop();
        BUILDER.comment("What a hurt part does to the player. Heavily hurt: below half (and not full again since); disabled: at zero,",
                "which counts as heavily hurt too. A fracture doubles its part's debuffs and makes it count as heavily hurt;",
                "splinted, it counts once. First guesses.").push("debuffs");
    }

    public static final ModConfigSpec.DoubleValue ARM_HEAVY = BUILDER
            .comment("Attack speed lost for each heavily hurt (or disabled) arm, as a share.")
            .defineInRange("armHeavy", 0.15, 0.0, 1.0);
    public static final ModConfigSpec.DoubleValue LEG_HEAVY = BUILDER
            .comment("Walking speed lost for each heavily hurt (or disabled) leg, as a share.")
            .defineInRange("legHeavy", 0.1, 0.0, 1.0);
    public static final ModConfigSpec.DoubleValue ABDOMEN_HEAVY_HUNGER = BUILDER
            .comment("Hunger (food exhaustion) times this while the abdomen is heavily hurt.")
            .defineInRange("abdomenHeavyHunger", 1.5, 1.0, 10.0);
    public static final ModConfigSpec.DoubleValue ABDOMEN_DISABLED_HUNGER = BUILDER
            .comment("Hunger times this while the abdomen is disabled (design doc: 3).")
            .defineInRange("abdomenDisabledHunger", 3.0, 1.0, 10.0);
    public static final ModConfigSpec.DoubleValue ABDOMEN_DISABLED_FOOD = BUILDER
            .comment("What eating gives while the abdomen is disabled, as a share (design doc: half).")
            .defineInRange("abdomenDisabledFood", 0.5, 0.0, 1.0);
    public static final ModConfigSpec.IntValue BREATHLESS_AFTER = BUILDER
            .comment("With the chest heavily hurt, sprinting this many seconds in a row leaves the player out of breath.")
            .defineInRange("breathlessAfterSeconds", 5, 1, 600);
    public static final ModConfigSpec.IntValue BREATHLESS_FOR = BUILDER
            .comment("How long out of breath lasts, in seconds: no sprinting.")
            .defineInRange("breathlessSeconds", 3, 0, 600);

    static {
        BUILDER.pop();
        BUILDER.comment("Disabled arms and legs (#112). A disabled leg limps and a disabled arm trembles, as strong as vanilla's",
                "slowness, and weakness with mining fatigue, at the levels below. A wound with a grade on a disabled limb (an",
                "unsplinted fracture: 1) puts its limp or tremor that many levels up. First guesses, to be tuned in play.").push("limbs");
    }

    public static final ModConfigSpec.IntValue LIMP_ONE_LEG = BUILDER
            .comment("Slowness level of the limp with one leg disabled. The player can still sprint and jump, at a cost (strain).")
            .defineInRange("limpOneLeg", 1, 0, 10);
    public static final ModConfigSpec.IntValue LIMP_BOTH_LEGS = BUILDER
            .comment("Slowness level with both legs disabled while a painkiller lets the player stand. Without one they crawl.",
                    "Either way, no sprinting and no jumping.")
            .defineInRange("limpBothLegs", 3, 0, 10);
    public static final ModConfigSpec.DoubleValue STRAIN_DAMAGE = BUILDER
            .comment("Damage to a disabled leg for each jump and each second of sprinting on it. The leg is empty, so it goes",
                    "on to the trunk as any other hit on it does.")
            .defineInRange("strainDamage", 0.5, 0.0, 20.0);
    public static final ModConfigSpec.DoubleValue STRAIN_PAIN = BUILDER
            .comment("Pain each strain adds to the leg, building up to 2 and fading a minute after the last.")
            .defineInRange("strainPain", 0.5, 0.0, 2.0);
    public static final ModConfigSpec.IntValue TREMOR_ONE_ARM = BUILDER
            .comment("Weakness and mining fatigue level of the tremor with one arm disabled.")
            .defineInRange("tremorOneArm", 1, 0, 10);
    public static final ModConfigSpec.IntValue TREMOR_BOTH_ARMS = BUILDER
            .comment("Weakness and mining fatigue level of the tremor with both arms disabled.")
            .defineInRange("tremorBothArms", 4, 0, 10);
    public static final ModConfigSpec.DoubleValue DROP_ONE_ARM = BUILDER
            .comment("Chance that a trembling hand lets go of what it holds: the main hand on each attack, the off hand on each use",
                    "(raising a shield, placing or using what it holds), when that hand's arm is the one disabled. Which arm is the",
                    "main one goes by the player's main hand setting.")
            .defineInRange("dropOneArm", 0.1, 0.0, 1.0);
    public static final ModConfigSpec.DoubleValue DROP_BOTH_ARMS = BUILDER
            .comment("The same chance with both arms disabled.")
            .defineInRange("dropBothArms", 0.4, 0.0, 1.0);

    static {
        BUILDER.pop();
        BUILDER.comment("Drugs (design: 医疗 药品与用药 v0.1). Every number a first guess, to be tuned in M1 play.").push("drugs");
    }

    public static final ModConfigSpec.DoubleValue DOWNED_USE_FACTOR = BUILDER
            .comment("Using a medical item while downed takes this many times as long.")
            .defineInRange("downedUseFactor", 1.5, 1.0, 10.0);
    public static final ModConfigSpec.IntValue LOAD_HALF_LIFE = BUILDER
            .comment("Drug load halves every this many seconds (resting and eating do not speed it up).")
            .defineInRange("loadHalfLifeSeconds", 600, 1, 36000);
    public static final ModConfigSpec.DoubleValue LOAD_MILD = BUILDER
            .comment("Drug load from which the player is nauseous (sight sways, eating gives half).")
            .defineInRange("loadMild", 40.0, 0.0, 10000.0);
    public static final ModConfigSpec.DoubleValue LOAD_MODERATE = BUILDER
            .comment("Drug load from which the player vomits now and then (food lost, the abdomen hurt) and their hands shake.")
            .defineInRange("loadModerate", 70.0, 0.0, 10000.0);
    public static final ModConfigSpec.DoubleValue LOAD_SEVERE = BUILDER
            .comment("Drug load from which the heart falters: the chest is hurt now and then, sight darkens, the player may go down.")
            .defineInRange("loadSevere", 100.0, 0.0, 10000.0);
    public static final ModConfigSpec.DoubleValue LOAD_LETHAL = BUILDER
            .comment("Drug load that kills outright (an overdose).")
            .defineInRange("loadLethal", 130.0, 0.0, 10000.0);
    public static final ModConfigSpec.BooleanValue OVERDOSE_KILLS = BUILDER
            .comment("Whether reaching the lethal load kills. Off: it stays at the severe symptoms (the casual preset).")
            .define("overdoseKills", true);
    public static final ModConfigSpec.DoubleValue TREAT_RANGE = BUILDER
            .comment("Using a drug on someone else from the medical screen (#135): how near they must be to start, in blocks.")
            .defineInRange("treatRange", 3.0, 1.0, 16.0);
    public static final ModConfigSpec.DoubleValue TREAT_KEEP_RANGE = BUILDER
            .comment("How far they may get while the use goes on before it stops, in blocks; a little more than treatRange,",
                    "so standing at its edge does not break it off.")
            .defineInRange("treatKeepRange", 4.0, 1.0, 16.0);
    public static final ModConfigSpec.IntValue TREAT_REQUEST_SECONDS = BUILDER
            .comment("How long a player who is up has to agree to being treated by someone else, in seconds.")
            .defineInRange("treatRequestSeconds", 20, 1, 600);
    public static final ModConfigSpec.IntValue TREAT_CONSENT_SECONDS = BUILDER
            .comment("Once they agree, how long the same person may go on using that drug on them without asking again, in seconds.")
            .defineInRange("treatConsentSeconds", 60, 0, 3600);
    public static final ModConfigSpec.IntValue TREAT_COOLDOWN_SECONDS = BUILDER
            .comment("After they say no, or do not answer, how long the same person cannot ask them again, in seconds.")
            .defineInRange("treatCooldownSeconds", 10, 0, 600);

    static {
        BUILDER.pop();
        BUILDER.comment("Armour by body part: a hit is reduced only by the pieces covering where it lands (helmet: head;",
                "chestplate: chest, abdomen, arms; leggings and boots: legs). Armour from anything else covers every part.").push("armor");
    }

    public static final ModConfigSpec.BooleanValue FULL_SET_EQUIVALENT = BUILDER
            .comment("Each part is protected as if the pieces covering it were the whole set (their armour divided by the share",
                    "of a set those slots carry, 3/8/6/3 of 20; their toughness by the share of the four slots), so a full set",
                    "protects every part as in vanilla and a missing piece leaves its parts bare. Off: the covering pieces count as they are.")
            .define("fullSetEquivalent", true);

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

    /** What an empty abdomen cannot take goes on to the chest times this. */
    public static float abdomenOverflow() {
        return (float) (SPEC.isLoaded() ? ABDOMEN_OVERFLOW.getAsDouble() : ABDOMEN_OVERFLOW.getDefault());
    }

    /** How long a downed player lasts before bleeding out, in ticks. */
    public static int downedTicks() {
        return 20 * (SPEC.isLoaded() ? DOWNED_SECONDS.getAsInt() : DOWNED_SECONDS.getDefault());
    }

    public static boolean naturalRegeneration() {
        return value(NATURAL_REGENERATION);
    }

    public static float heavyRegenRate() {
        return (float) (double) value(HEAVY_REGEN_RATE);
    }

    /** {@code key}'s value; its default before the config has loaded (unit tests, early calls). */
    public static <T> T value(ModConfigSpec.ConfigValue<T> key) {
        return SPEC.isLoaded() ? key.get() : key.getDefault();
    }

    /** Whether each part is protected as if its covering pieces were a full set. */
    public static boolean fullSetEquivalent() {
        return SPEC.isLoaded() ? FULL_SET_EQUIVALENT.getAsBoolean() : FULL_SET_EQUIVALENT.getDefault();
    }

    /**
     * For GameTests: sets {@code key} to {@code value}, runs {@code body}, and puts it back. Only while the test body is
     * synchronous (GameTests run on the server thread).
     */
    public static <T> void with(ModConfigSpec.ConfigValue<T> key, T value, Runnable body) {
        T was = key.get();
        key.set(value);
        try {
            body.run();
        } finally {
            key.set(was);
        }
    }

    public static int rescueTicks() {
        return 20 * value(RESCUE_SECONDS);
    }

    public static int lethalWoundTicks() {
        return 20 * value(LETHAL_WOUND_SECONDS);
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
