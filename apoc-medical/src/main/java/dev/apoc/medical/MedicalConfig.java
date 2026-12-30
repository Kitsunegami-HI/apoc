package dev.apoc.medical;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-medical's server config ({@code serverconfig/apoc_medical-server.toml}): the difficulty {@link Preset}, which
 * {@link Subsystem}s are on, and the numbers. A {@link Setting} is what the preset says it is until it is written here;
 * the rest are the same at every difficulty.
 */
public final class MedicalConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    /** In a setting's place in the config: whatever the preset says. */
    private static final String BY_PRESET = "preset";

    /**
     * A number (or a switch) that goes by the preset, unless the config has one of its own in its place.
     *
     * @param written what the config has: {@link #BY_PRESET}, or the setting itself
     * @param read    the setting as the config has it
     */
    public record Setting<T>(ModConfigSpec.ConfigValue<Object> written, Function<Object, T> read, T casual, T survival, T hardcore) {
        /** What the preset says. */
        public T in(Preset preset) {
            return switch (preset) {
                case CASUAL -> casual;
                case SURVIVAL -> survival;
                case HARDCORE -> hardcore;
            };
        }
    }

    private static Setting<Double> number(String key, double casual, double survival, double hardcore, double min, double max, String... comment) {
        return setting(key, o -> o instanceof Number n && n.doubleValue() >= min && n.doubleValue() <= max, o -> ((Number) o).doubleValue(),
                casual, survival, hardcore, "a number, " + min + " to " + max, comment);
    }

    private static Setting<Integer> whole(String key, int casual, int survival, int hardcore, int min, int max, String... comment) {
        return setting(key, o -> (o instanceof Integer || o instanceof Long) && ((Number) o).longValue() >= min && ((Number) o).longValue() <= max,
                o -> ((Number) o).intValue(), casual, survival, hardcore, "a whole number, " + min + " to " + max, comment);
    }

    private static Setting<Boolean> flag(String key, boolean casual, boolean survival, boolean hardcore, String... comment) {
        return setting(key, o -> o instanceof Boolean, o -> (Boolean) o, casual, survival, hardcore, "true or false", comment);
    }

    private static <T> Setting<T> setting(String key, Predicate<Object> valid, Function<Object, T> read, T casual, T survival, T hardcore,
            String what, String... comment) {
        List<String> lines = new ArrayList<>(List.of(comment));
        lines.add("\"" + BY_PRESET + "\" (casual " + casual + ", survival " + survival + ", hardcore " + hardcore + "), or " + what + ".");
        return new Setting<>(BUILDER.comment(lines.toArray(String[]::new)).define(key, (Object) BY_PRESET, o -> BY_PRESET.equals(o) || valid.test(o)),
                read, casual, survival, hardcore);
    }

    public static final ModConfigSpec.EnumValue<Preset> PRESET = BUILDER
            .comment("How hard being hurt is. Everything under [rules] that says \"preset\" goes by it; write a value there and that stands",
                    "instead. Can be changed at any time, here or with /apoc_medical preset.")
            .defineEnum("preset", Preset.SURVIVAL);

    static {
        BUILDER.comment("Each can be switched off, at any time.").push("systems");
    }

    static final Map<Subsystem, ModConfigSpec.BooleanValue> SYSTEMS = new EnumMap<>(Subsystem.class);

    static {
        for (Subsystem s : Subsystem.values()) SYSTEMS.put(s, BUILDER.comment(s.comment).define(s.key, true));
    }

    static final ModConfigSpec.ConfigValue<List<? extends String>> DOWNED_MODS = BUILDER
            .comment("Mods that down players themselves: with one of these installed, apoc-medical leaves going down to it.")
            .defineListAllowEmpty("downedMods", List.of("playerrevive", "hardcorerevival", "revive_me"), () -> "", o -> o instanceof String);

    static {
        BUILDER.pop();
        BUILDER.push("rules");
        BUILDER.comment("The body.").push("body");
    }

    static final Setting<Double> LIMB_OVERFLOW = number("limbOverflow", 0.5, 0.7, 0.8, 0.0, 1.0,
            "Damage an empty arm or leg cannot take, now or from later hits, goes on to the abdomen and the chest",
            "times this. A first guess, to be tuned in M1 play.");

    static final Setting<Double> ABDOMEN_OVERFLOW = number("abdomenOverflow", 1.0, 1.5, 1.5, 1.0, 3.0,
            "Damage an empty abdomen cannot take (its own and what empty limbs pass on to it) goes on to the chest",
            "times this: the belly spreads damage rather than soaking it (decision 15).");

    static final Setting<Integer> DOWNED_SECONDS = whole("downedSeconds", 180, 90, 60, 1, 3600,
            "How long a downed player lasts before bleeding out, in seconds (design doc: 90).");

    static final Setting<Integer> UNCONSCIOUS_SECONDS = whole("unconsciousSeconds", 60, 30, 20, 1, 3600,
            "How long a player knocked unconscious (head at zero) lasts before bleeding out, in seconds.");

    public static final Setting<Integer> RESCUE_SECONDS = whole("rescueSeconds", 3, 5, 5, 1, 600,
            "How long one rescuer holds the use key on a downed player to get them up, in seconds (design doc: 5).",
            "Several rescuers add up; the downed clock stands still while anyone is at it.");

    public static final ModConfigSpec.BooleanValue RESCUE_SQUAD_ONLY = BUILDER
            .comment("Only squad mates can get a downed player up (apoc-raid's squads; without it, scoreboard teams).",
                    "Off: anyone who is up can.")
            .define("rescueSquadOnly", false);

    public static final Setting<Integer> LETHAL_WOUND_SECONDS = whole("lethalWoundSeconds", 1200, 600, 400, 1, 36000,
            "Once got up, a lethally wounded player's chest (a tenth, hidden) drains away over this many seconds and",
            "they die, unless a surgery kit stops it (design doc: about 10 minutes, half a game day).");

    public static final ModConfigSpec.BooleanValue NATURAL_REGENERATION = BUILDER
            .comment("Parts recover by themselves while the player is fed, on vanilla's clock and food cost (food 18 or more:",
                    "a heart's worth every 4 seconds; full and saturated: faster). Lightly hurt parts fill up; heavily hurt ones",
                    "(below half) recover slower and only to half; disabled ones (at zero) not at all. This replaces vanilla's",
                    "natural regeneration for players whatever the naturalRegeneration game rule says.")
            .define("naturalRegeneration", true);

    public static final ModConfigSpec.DoubleValue BED_REGEN = BUILDER
            .comment("How many times as fast parts recover by themselves while lying on a surgery bed, for the same food.")
            .defineInRange("bedRegenFactor", 3.0, 1.0, 100.0);

    public static final ModConfigSpec.DoubleValue BED_USE = BUILDER
            .comment("How long a medical item takes, of the usual, on whoever lies on a surgery bed, whoever uses it: surgery too.")
            .defineInRange("bedUseFactor", 0.5, 0.01, 1.0);

    public static final ModConfigSpec.DoubleValue FOLDING_BED_USE = BUILDER
            .comment("The same of a folding surgery bed.")
            .defineInRange("foldingBedUseFactor", 0.667, 0.01, 1.0);

    public static final ModConfigSpec.DoubleValue CARRY_SPEED = BUILDER
            .comment("Carrying someone on the shoulder (sneak and use on one down), a player walks at this share of his walking",
                    "speed: no sprinting, jumping or climbing ladders either. A first guess.")
            .defineInRange("carrySpeed", 0.6, 0.05, 1.0);

    public static final Setting<Double> HEAVY_REGEN_RATE = number("heavyRegenRate", 0.5, 0.25, 0.15, 0.0, 1.0,
            "How fast a heavily hurt part recovers, against a lightly hurt one. A first guess.");

    static {
        BUILDER.pop();
        BUILDER.comment("What a hurt part does to the player. Heavily hurt: below half (and not full again since); disabled: at zero,",
                "which counts as heavily hurt too. A fracture doubles its part's debuffs and makes it count as heavily hurt;",
                "splinted, it does neither: it only hurts, and makes falls worse. First guesses.").push("debuffs");
    }

    public static final Setting<Double> ARM_HEAVY = number("armHeavy", 0.1, 0.15, 0.2, 0.0, 1.0,
            "Attack speed lost for each heavily hurt (or disabled) arm, as a share.");
    public static final Setting<Double> LEG_HEAVY = number("legHeavy", 0.05, 0.1, 0.15, 0.0, 1.0,
            "Walking speed lost for each heavily hurt (or disabled) leg, as a share.");
    public static final Setting<Double> ABDOMEN_HEAVY_HUNGER = number("abdomenHeavyHunger", 1.25, 1.5, 2.0, 1.0, 10.0,
            "Hunger (food exhaustion) times this while the abdomen is heavily hurt.");
    public static final Setting<Double> ABDOMEN_DISABLED_HUNGER = number("abdomenDisabledHunger", 2.0, 3.0, 3.0, 1.0, 10.0,
            "Hunger times this while the abdomen is disabled (design doc: 3).");
    public static final Setting<Double> ABDOMEN_DISABLED_FOOD = number("abdomenDisabledFood", 0.75, 0.5, 0.5, 0.0, 1.0,
            "What eating gives while the abdomen is disabled, as a share (design doc: half).");
    public static final Setting<Integer> BREATHLESS_AFTER = whole("breathlessAfterSeconds", 8, 5, 4, 1, 600,
            "With the chest heavily hurt, sprinting this many seconds in a row leaves the player out of breath.");
    public static final Setting<Integer> BREATHLESS_FOR = whole("breathlessSeconds", 2, 3, 4, 0, 600,
            "How long out of breath lasts, in seconds: no sprinting.");
    public static final Setting<Double> PAIN_SHOCK_THRESHOLD = number("painShock", 10.0, 7.0, 6.0, 0.0, 100.0,
            "Net pain from which the player blacks out in pain shock.");
    public static final ModConfigSpec.IntValue PAIN_SHOCK_SECONDS = BUILDER
            .comment("How long a pain shock blackout lasts, in seconds.")
            .defineInRange("painShockSeconds", 10, 1, 120);
    public static final ModConfigSpec.IntValue PAIN_SHOCK_COOLDOWN = BUILDER
            .comment("Seconds after waking from a blackout before pain shock can strike again.")
            .defineInRange("painShockCooldownSeconds", 30, 1, 600);
    public static final ModConfigSpec.DoubleValue PAIN_SPREAD = BUILDER
            .comment("Max degrees of extra gun spread from severe pain.")
            .defineInRange("painSpread", 3.0, 0.0, 45.0);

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
    public static final Setting<Double> STRAIN_DAMAGE = number("strainDamage", 0.25, 0.5, 0.5, 0.0, 20.0,
            "Damage to a disabled leg for each jump and each second of sprinting on it. The leg is empty, so it goes",
            "on to the trunk as any other hit on it does.");
    public static final ModConfigSpec.DoubleValue STRAIN_PAIN = BUILDER
            .comment("Pain each strain adds to the leg, building up to 2 and fading a minute after the last.")
            .defineInRange("strainPain", 0.5, 0.0, 2.0);
    public static final ModConfigSpec.IntValue TREMOR_ONE_ARM = BUILDER
            .comment("Weakness and mining fatigue level of the tremor with one arm disabled.")
            .defineInRange("tremorOneArm", 1, 0, 10);
    public static final Setting<Integer> TREMOR_BOTH_ARMS = whole("tremorBothArms", 2, 4, 4, 0, 10,
            "Weakness and mining fatigue level of the tremor with both arms disabled.");
    public static final ModConfigSpec.DoubleValue ONE_ARM_SPREAD = BUILDER
            .comment("With one arm disabled, shots from a gun go up to this many degrees off, on top of the gun's own spread. With both,",
                    "none go off.")
            .defineInRange("oneArmSpread", 4.0, 0.0, 45.0);
    public static final Setting<Double> DROP_ONE_ARM = number("dropOneArm", 0.05, 0.1, 0.1, 0.0, 1.0,
            "Chance that a trembling hand lets go of what it holds: the main hand on each attack, the off hand on each use",
            "(raising a shield, placing or using what it holds), when that hand's arm is the one disabled. Which arm is the",
            "main one goes by the player's main hand setting.");
    public static final Setting<Double> DROP_BOTH_ARMS = number("dropBothArms", 0.2, 0.4, 0.4, 0.0, 1.0,
            "The same chance with both arms disabled.");
    public static final Setting<Double> SEVER_AT = number("severAt", 2.0, 1.0, 1.0, 0.0, 100.0,
            "An arm or a leg already at zero comes off when one blow's damage, after armour, times what the weapon is worth",
            "against a limb (a sword: 1) comes to this many times the limb's maximum. 0: limbs never come off.");
    public static final ModConfigSpec.DoubleValue FRACTURE_FALL_FACTOR = BUILDER
            .comment("Fall damage multiplier with an untreated leg fracture; a splinted one adds 0.4 of what it adds over 1.")
            .defineInRange("fractureFallFactor", 1.5, 1.0, 5.0);
    public static final ModConfigSpec.DoubleValue FRACTURE_LOUDNESS = BUILDER
            .comment("How loud a fractured leg shifting on a jump or fall is, in blocks (a splinted one: only on a fall, 0.4 as loud).")
            .defineInRange("fractureLoudness", 14.0, 0.0, 256.0);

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
    public static final Setting<Double> LOAD_MILD = number("loadMild", 80.0, 40.0, 32.0, 0.0, 10000.0,
            "Drug load from which the player is nauseous (sight sways, eating gives half).");
    public static final Setting<Double> LOAD_MODERATE = number("loadModerate", 140.0, 70.0, 56.0, 0.0, 10000.0,
            "Drug load from which the player vomits now and then (food lost, the abdomen hurt) and their hands shake.");
    public static final Setting<Double> LOAD_SEVERE = number("loadSevere", 200.0, 100.0, 80.0, 0.0, 10000.0,
            "Drug load from which the heart falters: the chest is hurt now and then, sight darkens, the player may go down.");
    public static final Setting<Double> LOAD_LETHAL = number("loadLethal", 260.0, 130.0, 104.0, 0.0, 10000.0,
            "Drug load that kills outright (an overdose).");
    public static final Setting<Boolean> OVERDOSE_KILLS = flag("overdoseKills", false, true, true,
            "Whether reaching the lethal load kills. Off: it stays at the severe symptoms (the casual preset).");
    public static final ModConfigSpec.DoubleValue TREAT_RANGE = BUILDER
            .comment("Using a drug on someone else from the medical screen (#135): how near they must be, in blocks. Further, and it stops.")
            .defineInRange("treatRange", 3.0, 1.0, 16.0);
    public static final ModConfigSpec.IntValue SCAN_SECONDS = BUILDER
            .comment("How long the health scanner (#158) takes, in seconds. It reaches as far as treatRange.")
            .defineInRange("scanSeconds", 3, 1, 600);

    static {
        BUILDER.pop();
        BUILDER.comment("Dependence on drugs and withdrawal.").push("addiction");
    }

    public static final Setting<Boolean> ADDICTION = flag("enabled", false, true, true, "Keep a level for each drug class.");
    public static final Setting<Boolean> KEPT_AT_DEATH = flag("keptAtDeath", false, false, true, "Keep dependence at death.");
    public static final ModConfigSpec.DoubleValue DEPENDENT_AT = BUILDER.defineInRange("dependentAt", 40.0, 0.0, 100.0);
    public static final ModConfigSpec.DoubleValue BAD_AT = BUILDER.defineInRange("badAt", 80.0, 0.0, 100.0);
    public static final ModConfigSpec.DoubleValue FREE_BELOW = BUILDER.defineInRange("freeBelow", 20.0, 0.0, 100.0);
    public static final ModConfigSpec.DoubleValue FALL_PER_MINUTE = BUILDER.defineInRange("fallPerMinute", 0.5, 0.0, 100.0);
    public static final ModConfigSpec.IntValue WITHDRAWAL_AFTER = BUILDER.defineInRange("withdrawalAfterSeconds", 300, 0, 86400);

    static {
        BUILDER.pop();
        BUILDER.comment("The infection. The infected (#apoc:infected) pass it on by biting (#apoc:bite) and, on a part that bleeds, by any",
                "other melee hit; armour lowers the chance as it lowers the hit. In the window a disinfectant or an antibiotic ends",
                "it; then it lies quiet, then come four stages, then death.").push("infection");
    }

    public static final Setting<Double> BITE_CHANCE = number("biteChance", 0.15, 0.3, 0.3, 0.0, 1.0,
            "Chance that a bite infects.");
    public static final ModConfigSpec.DoubleValue OPEN_WOUND_FACTOR = BUILDER
            .comment("A bite on a bleeding part: the chance times this.")
            .defineInRange("openWoundFactor", 1.5, 1.0, 10.0);
    public static final Setting<Double> LIGHT_BLEED_CHANCE = number("lightBleedChance", 0.02, 0.05, 0.05, 0.0, 1.0,
            "Chance that a claw infects on a part that bleeds lightly.");
    public static final Setting<Double> HEAVY_BLEED_CHANCE = number("heavyBleedChance", 0.06, 0.12, 0.12, 0.0, 1.0,
            "Chance that a claw infects on a part that bleeds heavily.");
    public static final Setting<Double> HEMORRHAGE_CHANCE = number("hemorrhageChance", 0.12, 0.25, 0.25, 0.0, 1.0,
            "Chance that a claw infects at the stump of a limb that came off, while it bleeds (decision 43).");
    public static final Setting<Integer> WINDOW_SECONDS = whole("windowSeconds", 120, 60, 60, 0, 36000,
            "How long after the infecting hit a disinfectant or an antibiotic still helps, in seconds.");
    public static final Setting<Integer> INCUBATION_SECONDS = whole("incubationSeconds", 480, 240, 240, 0, 36000,
            "How long from the end of the window to the first stage, in seconds.");
    public static final Setting<Integer> STAGE_SECONDS = whole("stageSeconds", 240, 120, 120, 1, 36000,
            "How long each of the four stages lasts, in seconds.");
    public static final Setting<Double> WASTING_DAMAGE = number("wastingDamage", 0.15, 0.25, 0.35, 0.0, 20.0,
            "Damage each second from the third stage on until the last minute, over the whole body. A first guess.");
    public static final ModConfigSpec.IntValue BITTEN_SECONDS = BUILDER
            .comment("How long an animal or a companion lives once someone in the last minute has bitten it, in seconds.")
            .defineInRange("bittenSeconds", 600, 1, 36000);

    static {
        BUILDER.pop();
        BUILDER.comment("Catching illnesses. How long they last and what they feel like is data (apoc_medical/illness).").push("illness");
    }

    public static final Setting<Double> COLD_CHANCE = number("coldChance", 0.0015, 0.003, 0.003, 0.0, 1.0,
            "Chance of a cold, each second the player is chilled (core temperature below [rules.temperature] chilledBelow). A first guess.");
    public static final Setting<Double> WOUND_INFECTION_CHANCE = number("woundInfectionChance", 0.001, 0.002, 0.002, 0.0, 1.0,
            "Chance that a wound goes bad, each second the player bleeds from one that is not treated. A first guess.");
    public static final Setting<Double> DIRTY_FOOD_CHANCE = number("dirtyFoodChance", 0.15, 0.3, 0.3, 0.0, 1.0,
            "Chance of typhoid from eating something raw or rotten (#apoc_medical:dirty_food). A first guess.");

    static {
        BUILDER.pop();
        BUILDER.comment("Radiation: a dose that only adds up, and what it comes to.").push("radiation");
    }

    public static final Setting<Double> DOSE_SICK = number("doseSick", 150.0, 100.0, 100.0, 0.0, 1000000.0,
            "Dose from which the player is sick of it: nauseous, weak.");
    public static final Setting<Double> DOSE_BAD = number("doseBad", 450.0, 300.0, 300.0, 0.0, 1000000.0,
            "Dose from which they are dizzy too, and see lights that are not there.");
    public static final Setting<Double> DOSE_SEVERE = number("doseSevere", 675.0, 450.0, 450.0, 0.0, 1000000.0,
            "Dose from which the skin burns, bleeds open by themselves and there is less health to have.");
    public static final Setting<Double> DOSE_LETHAL = number("doseLethal", 900.0, 600.0, 600.0, 0.0, 1000000.0,
            "Dose that kills.");

    static {
        BUILDER.pop();
        BUILDER.comment("Body temperature (design doc, raid: M3b natural disasters and body temperature). Each second the player feels",
                "how warm it is around them, in degrees Celsius, and their core temperature goes towards it. First guesses all.").push("temperature");
    }

    public static final ModConfigSpec.DoubleValue COMFORT = BUILDER
            .comment("Below this felt temperature the core cools; above it, it warms back up to 37.")
            .defineInRange("comfort", 10.0, -100.0, 100.0);
    public static final Setting<Double> COOLING = number("cooling", 0.00015, 0.00025, 0.00025, 0.0, 1.0,
            "Degrees the core loses each second, for each degree the player feels below comfort.");
    public static final ModConfigSpec.DoubleValue WARMING = BUILDER
            .comment("Degrees the core gains each second while the player feels at least comfort, before the extra below.")
            .defineInRange("warming", 0.005, 0.0, 1.0);
    public static final ModConfigSpec.DoubleValue WARMING_PER_DEGREE = BUILDER
            .comment("Degrees more the core gains each second, for each degree the player feels above comfort.")
            .defineInRange("warmingPerDegree", 0.0005, 0.0, 1.0);
    public static final ModConfigSpec.DoubleValue PLACE_SCALE = BUILDER
            .comment("What a place feels like: this times vanilla's temperature there (the biome's, colder above y 80), plus the offset below.")
            .defineInRange("placeScale", 30.0, 0.0, 1000.0);
    public static final ModConfigSpec.DoubleValue PLACE_OFFSET = BUILDER
            .comment("Added to the place's temperature.")
            .defineInRange("placeOffset", -6.0, -1000.0, 1000.0);
    public static final ModConfigSpec.DoubleValue PLACE_MAX = BUILDER
            .comment("No place feels warmer than this: there is no heat stroke.")
            .defineInRange("placeMax", 30.0, -100.0, 100.0);
    public static final ModConfigSpec.DoubleValue NIGHT = BUILDER
            .comment("Degrees added at night (negative: colder); half of it under a roof.")
            .defineInRange("night", -5.0, -100.0, 100.0);
    public static final ModConfigSpec.DoubleValue SNOW = BUILDER
            .comment("Degrees added while snowed on.")
            .defineInRange("snow", -6.0, -100.0, 100.0);
    public static final ModConfigSpec.DoubleValue WATER = BUILDER
            .comment("Degrees added while in water.")
            .defineInRange("water", -10.0, -100.0, 100.0);
    public static final ModConfigSpec.DoubleValue WET = BUILDER
            .comment("Degrees added while rained on, or still wet from water or rain.")
            .defineInRange("wet", -6.0, -100.0, 100.0);
    public static final ModConfigSpec.IntValue WET_SECONDS = BUILDER
            .comment("Seconds the player stays wet once out of the water or the rain. Their clothes warm half as much while wet.")
            .defineInRange("wetSeconds", 120, 0, 36000);
    public static final ModConfigSpec.DoubleValue HOT_FOOD = BUILDER
            .comment("Degrees added for a while after eating something hot (#apoc_medical:hot_food).")
            .defineInRange("hotFood", 10.0, 0.0, 100.0);
    public static final ModConfigSpec.IntValue HOT_FOOD_SECONDS = BUILDER
            .comment("Seconds something hot eaten keeps the player warm.")
            .defineInRange("hotFoodSeconds", 180, 0, 36000);
    public static final ModConfigSpec.IntValue HEAT_RADIUS = BUILDER
            .comment("Blocks out to which a heat source (data map apoc_medical:heat) warms: all of its heat next to it, none past this.",
                    "Only the warmest one near counts.")
            .defineInRange("heatRadius", 4, 1, 8);
    public static final ModConfigSpec.DoubleValue FROZEN = BUILDER
            .comment("Degrees the core loses each second while freezing (powder snow, and anything else that freezes as vanilla does);",
                    "twice that once fully frozen.")
            .defineInRange("frozen", 0.05, 0.0, 10.0);
    public static final ModConfigSpec.DoubleValue CHILL_PER_DAMAGE = BUILDER
            .comment("Degrees the core loses for each point of cold damage taken (#apoc_medical:chilling).")
            .defineInRange("chillPerDamage", 0.1, 0.0, 10.0);
    public static final ModConfigSpec.DoubleValue LOWEST = BUILDER
            .comment("The core never goes below this.")
            .defineInRange("lowest", 25.0, 0.0, 37.0);
    public static final ModConfigSpec.DoubleValue CHILLED_BELOW = BUILDER
            .comment("Below this core temperature the player feels chilled, and can catch a cold.")
            .defineInRange("chilledBelow", 36.0, 0.0, 37.0);
    public static final ModConfigSpec.DoubleValue SHIVERING_BELOW = BUILDER
            .comment("Below this they shiver and are weak.")
            .defineInRange("shiveringBelow", 35.0, 0.0, 37.0);
    public static final ModConfigSpec.DoubleValue NUMB_BELOW = BUILDER
            .comment("Below this they are numb, badly weak and drowsy.")
            .defineInRange("numbBelow", 33.0, 0.0, 37.0);
    public static final ModConfigSpec.DoubleValue FREEZING_BELOW = BUILDER
            .comment("Below this the cold kills them, a point at a time.")
            .defineInRange("freezingBelow", 31.0, 0.0, 37.0);
    public static final ModConfigSpec.IntValue FREEZING_EVERY = BUILDER
            .comment("Seconds between those points.")
            .defineInRange("freezingEverySeconds", 4, 1, 3600);
    public static final ModConfigSpec.DoubleValue FREEZING_DAMAGE = BUILDER
            .comment("How much each takes, spread over the whole body.")
            .defineInRange("freezingDamage", 1.0, 0.0, 100.0);

    static {
        BUILDER.pop();
        BUILDER.comment("Miasma (design doc, medical: body, temperature and miasma). Each second the player breathes the air where they are:",
                "the region's miasma (apoc-raid's, 0-100; clean air without it), fouler outdoors during a surge's waves. First guesses all.").push("miasma");
    }

    public static final ModConfigSpec.DoubleValue MIASMA_SAFE_BELOW = BUILDER
            .comment("Air this foul or cleaner does no harm. Each second nothing gets through, the dose goes down.")
            .defineInRange("safeBelow", 40.0, 0.0, 1000.0);
    public static final ModConfigSpec.DoubleValue MIASMA_PER_POINT = BUILDER
            .comment("Dose breathed in each second for each point the air is fouler than safeBelow, before what is worn keeps any out.")
            .defineInRange("perPoint", 0.01, 0.0, 100.0);
    public static final ModConfigSpec.DoubleValue MIASMA_SURGE_WAVE = BUILDER
            .comment("Points the air is fouler under the open sky during a surge's waves.")
            .defineInRange("surgeWave", 50.0, 0.0, 1000.0);
    public static final ModConfigSpec.DoubleValue MIASMA_CLEARS = BUILDER
            .comment("Dose that goes down each second nothing is breathed in.")
            .defineInRange("clears", 0.05, 0.0, 1000.0);
    public static final ModConfigSpec.DoubleValue LAMP_RADIUS = BUILDER
            .comment("How far a purifying lamp reaches, in blocks.")
            .defineInRange("lampRadius", 6.0, 0.0, 64.0);
    public static final ModConfigSpec.DoubleValue LAMP_LEAVES = BUILDER
            .comment("What share of the miasma is left there while it burns.")
            .defineInRange("lampLeaves", 0.1, 0.0, 1.0);
    public static final Setting<Double> MIASMA_SICK = number("doseSick", 75.0, 50.0, 50.0, 0.0, 1000000.0,
            "Dose from which the player coughs (and the cough draws monsters).");
    public static final Setting<Double> MIASMA_BAD = number("doseBad", 225.0, 150.0, 150.0, 0.0, 1000000.0,
            "Dose from which they cough badly, are dizzy and weak.");
    public static final Setting<Double> MIASMA_SEVERE = number("doseSevere", 375.0, 250.0, 250.0, 0.0, 1000000.0,
            "Dose from which the heart falters, crystals grow on the skin and there is less health to have.");
    public static final Setting<Double> MIASMA_LETHAL = number("doseLethal", 525.0, 350.0, 350.0, 0.0, 1000000.0,
            "Dose that kills.");

    static {
        BUILDER.pop();
        BUILDER.comment("What being ill feels like, whichever illness it is.").push("symptoms");
    }

    public static final Setting<Double> WEAKNESS = number("weakness", 0.1, 0.15, 0.15, 0.0, 1.0,
            "Walking speed lost while weak, as a share. A first guess.");
    public static final Setting<Double> BAD_WEAKNESS = number("badWeakness", 0.2, 0.3, 0.4, 0.0, 1.0,
            "Walking speed, attack damage and speed, and mining speed lost while badly weak, as a share; no sprinting either.",
            "A first guess.");
    public static final Setting<Double> FRAILTY = number("frailty", 0.2, 0.3, 0.3, 0.0, 0.95,
            "Max health lost while the body gives out, as a share. A first guess.");
    public static final ModConfigSpec.DoubleValue COUGH_LOUDNESS = BUILDER
            .comment("How loud a cough is, as a noise of so many blocks; a bad one twice that.")
            .defineInRange("coughLoudness", 8.0, 0.0, 256.0);

    static {
        BUILDER.pop();
        BUILDER.comment("Blood draws monsters (decision 44): while a player bleeds, and for a while after, they give off a scent every",
                "five seconds, as loud as a noise of so many blocks.").push("scent");
    }

    public static final Setting<Double> LIGHT_BLEED_SCENT = number("lightBleed", 8.0, 16.0, 16.0, 0.0, 256.0,
            "Loudness while the worst bleed is a light one.");
    public static final Setting<Double> HEAVY_BLEED_SCENT = number("heavyBleed", 16.0, 32.0, 32.0, 0.0, 256.0,
            "Loudness while any bleed is a heavy one.");
    public static final Setting<Double> HEMORRHAGE_SCENT = number("hemorrhage", 32.0, 64.0, 64.0, 0.0, 256.0,
            "Loudness while the stump of a limb that came off bleeds (decision 44).");
    public static final ModConfigSpec.IntValue SCENT_SECONDS = BUILDER
            .comment("How long the scent hangs on once the bleeding stops, in seconds.")
            .defineInRange("lingerSeconds", 30, 0, 3600);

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
        BUILDER.comment("Rules a modpack wants: on at hardcore.").push("pack");
    }

    static final Setting<Boolean> DISABLE_TOTEMS = flag("disableTotems", false, false, true,
            "Totems of undying do nothing: a player whose head gives out dies.");

    static final Setting<Boolean> IGNORE_MAX_HEALTH_BONUSES = flag("ignoreMaxHealthBonuses", false, false, true,
            "Modifiers that add to max health (effects, gear, other mods) do not make the body parts any bigger.",
            "The hearts they add stay empty. Ones that lower max health still count.");

    static {
        BUILDER.pop(2);
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private MedicalConfig() {}

    /** The share of what an empty limb cannot take that goes on to the abdomen and the chest. */
    public static float limbOverflow() {
        return (float) (double) value(LIMB_OVERFLOW);
    }

    /** What an empty abdomen cannot take goes on to the chest times this. */
    public static float abdomenOverflow() {
        return (float) (double) value(ABDOMEN_OVERFLOW);
    }

    /** How long a downed player lasts before bleeding out, in ticks. */
    public static int downedTicks() {
        return 20 * value(DOWNED_SECONDS);
    }

    /** How long an unconscious (head-at-zero) player lasts before bleeding out, in ticks. */
    public static int unconsciousTicks() {
        return 20 * value(UNCONSCIOUS_SECONDS);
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

    /** {@code setting}'s value: as the config has it, or as the preset says; survival's before the config has loaded. */
    public static <T> T value(Setting<T> setting) {
        if (!SPEC.isLoaded()) return setting.survival();
        Object written = setting.written().get();
        return BY_PRESET.equals(written) ? setting.in(PRESET.get()) : setting.read().apply(written);
    }

    /** Whether each part is protected as if its covering pieces were a full set. */
    public static boolean fullSetEquivalent() {
        return value(FULL_SET_EQUIVALENT);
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

    /** As {@link #with(ModConfigSpec.ConfigValue, Object, Runnable)}, writing the setting into the config over the preset. */
    public static <T> void with(Setting<T> setting, T value, Runnable body) {
        with(setting.written(), (Object) value, body);
    }

    /** For GameTests: as {@link #with(ModConfigSpec.ConfigValue, Object, Runnable)}, with {@code system} switched off. */
    public static void without(Subsystem system, Runnable body) {
        with(SYSTEMS.get(system), false, body);
    }

    public static int rescueTicks() {
        return 20 * value(RESCUE_SECONDS);
    }

    public static int lethalWoundTicks() {
        return 20 * value(LETHAL_WOUND_SECONDS);
    }

    public static boolean totemsDisabled() {
        return value(DISABLE_TOTEMS);
    }

    public static boolean ignoreMaxHealthBonuses() {
        return value(IGNORE_MAX_HEALTH_BONUSES);
    }

    /** For GameTests: sets both pack rules, runs {@code body}, and puts them back. */
    public static void withPackRules(boolean disableTotems, boolean ignoreMaxHealthBonuses, Runnable body) {
        with(DISABLE_TOTEMS, disableTotems, () -> with(IGNORE_MAX_HEALTH_BONUSES, ignoreMaxHealthBonuses, body));
    }
}
