package dev.apoc.mobs;

import dev.apoc.mobs.threat.Peril;
import dev.apoc.mobs.threat.Threat;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-mobs' server config ({@code serverconfig/apoc_mobs-server.toml}): how the threat level is reckoned, what it does
 * to the infected's numbers, how near one wakes them, how often they bite, how much they may break, how elites call for help, how many of a horde are here at once, how far off a lamp is seen, what those of the water hear and do, how they come aboard the boats one walks about on, and the crows. The defaults are the mod on its own; the pack changes the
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
        BUILDER.comment("The infected that are born asleep, against a wall or on the ground.").push("sleep");
    }

    static final ModConfigSpec.DoubleValue WAKE_RANGE = BUILDER
            .comment("How near a player on his feet wakes one, in blocks. A noise, or a blow that does not kill, wakes it too.")
            .defineInRange("wakeRange", 8.0, 0.0, 64.0);

    static final ModConfigSpec.DoubleValue CREEPING_WAKE_RANGE = BUILDER
            .comment("How near one who creeps does. A knife reaches a head from two and a half to three blocks off.")
            .defineInRange("creepingWakeRange", 2.0, 0.0, 64.0);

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

    static {
        BUILDER.comment("Elites (design decision 40): the corroded infected, after vanilla's zombie leaders. Their core and limbs",
                "are their anatomy's (data); how often they come is apoc-raid's director's.").push("elites");
    }

    static final ModConfigSpec.DoubleValue ELITE_HEALTH = BUILDER
            .comment("An elite's health, times its archetype's (with the threat level's bonus): a shambler's 30 becomes 60.",
                    "Set when it spawns, at full health.")
            .defineInRange("health", 2.0, 1.0, 20.0);

    static final ModConfigSpec.DoubleValue ELITE_DAMAGE = BUILDER
            .comment("An elite's claw, times its archetype's (with the threat level's bonus).")
            .defineInRange("damage", 1.5, 1.0, 20.0);

    static final ModConfigSpec.DoubleValue ELITE_KNOCKBACK = BUILDER
            .comment("An elite's knockback resistance (0 none, 1 immovable).")
            .defineInRange("knockbackResistance", 0.5, 0.0, 1.0);

    static final ModConfigSpec.IntValue ELITE_XP = BUILDER
            .comment("Experience an elite drops (an infected's is 5).")
            .defineInRange("experience", 15, 0, 10000);

    static final ModConfigSpec.DoubleValue THREAT_BONUS = BUILDER
            .comment("How far an elite's threat level is raised when it draws its abilities (it still draws them at no",
                    "more than 100). Its numbers grow with the threat level where it spawns, as any infected's.")
            .defineInRange("threatBonus", 15.0, 0.0, 100.0);

    static final ModConfigSpec.DoubleValue CALL_CHANCE = BUILDER
            .comment("How likely an elite is to call for help when something living hurts it (vanilla's leaders: 0.5 to",
                    "0.75 more than a zombie's). The call wakes the infected in callRadius and brings them to the fight, and",
                    "asks apoc-raid's director for a small visit within its own budget and caps.")
            .defineInRange("callChance", 0.6, 0.0, 1.0);

    static final ModConfigSpec.IntValue CALL_COOLDOWN = BUILDER
            .comment("Seconds before an elite can call again.")
            .defineInRange("callCooldownSeconds", 30, 0, 3600);

    static final ModConfigSpec.IntValue CALLS_PER_LIFE = BUILDER
            .comment("How many times one elite can call in its life.")
            .defineInRange("callsPerLife", 3, 0, 100);

    static final ModConfigSpec.DoubleValue CALL_RADIUS = BUILDER
            .comment("How far a call carries to the infected already about, in blocks.")
            .defineInRange("callRadius", 32.0, 0.0, 128.0);

    static final ModConfigSpec.IntValue CALL_SIZE = BUILDER
            .comment("How many a call asks the director for, at most (it grants what its budget and caps allow).")
            .defineInRange("callSize", 4, 0, 64);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("What the special infected leave behind them.").push("kinds");
    }

    static final ModConfigSpec.IntValue PUDDLES = BUILDER
            .comment("At most this many puddles of acid and fire on the ground in one dimension; one more takes the oldest away.")
            .defineInRange("puddles", 8, 0, 256);

    static {
        BUILDER.pop();
        BUILDER.comment("Hordes, as other mods (apoc-raid) ask for them.").push("hordes");
    }

    static final ModConfigSpec.BooleanValue SEEN_COMING = BUILDER
            .comment("On land, show those still to come walking in from afar.")
            .define("seenComing", true);

    static final ModConfigSpec.DoubleValue EBB_SECONDS = BUILDER
            .comment("Called back, a great horde (200 and more) turns and goes one after the other, evenly over so many seconds; each then",
                    "walks out of sight, which takes the last of them a minute or two more.")
            .defineInRange("ebbSeconds", 45.0, 1.0, 3600.0);

    static final ModConfigSpec.IntValue HORDE_HERE = BUILDER
            .comment("At most this many of one horde are in the world at once; the rest come as those fall.")
            .defineInRange("ofOneAtOnce", 16, 1, 128);

    static final ModConfigSpec.IntValue HORDES_HERE = BUILDER
            .comment("The same of all hordes on the server.")
            .defineInRange("ofAllAtOnce", 48, 1, 512);

    static {
        BUILDER.pop();
        BUILDER.comment("What the infected and bandits see.").push("sight");
    }

    static final ModConfigSpec.DoubleValue LAMP_RANGE = BUILDER
            .comment("How many times as far off as others they see a player with one of apoc-optics' lamps on, in the dark.",
                    "1: no further.")
            .defineInRange("lampRange", 1.5, 1.0, 8.0);

    static {
        BUILDER.pop();
        BUILDER.comment("The infected of the water. They see nothing; clients go by these too.").push("water");
    }

    static final ModConfigSpec.DoubleValue SWIMMING_HEARD = BUILDER
            .comment("How far off they hear somebody swim fast (sprinting), in blocks. Slow swimming and paddles they do not hear.")
            .defineInRange("swimmingHeard", 28.0, 0.0, 128.0);

    static final ModConfigSpec.DoubleValue STEPS_HEARD = BUILDER
            .comment("How far off those of a strain at home under ice (data: under_ice) hear somebody walk or run on it, in blocks. Who creeps they do not hear.")
            .defineInRange("stepsOnIceHeard", 24.0, 0.0, 128.0);

    static final ModConfigSpec.DoubleValue TOUCH = BUILDER
            .comment("How near somebody is before they know of them without a sound, in blocks. On land only of who walks upright.")
            .defineInRange("touch", 2.0, 0.0, 16.0);

    static final ModConfigSpec.IntValue QUIET = BUILDER
            .comment("Seconds without a sound before they go back into the water, and sleep there again.")
            .defineInRange("quietSeconds", 10, 0, 3600);

    static final ModConfigSpec.DoubleValue RISE_SPEED = BUILDER
            .comment("How fast they come up from the bed, in blocks a second.")
            .defineInRange("riseSpeed", 6.0, 0.5, 20.0);

    static final ModConfigSpec.IntValue HOLDERS = BUILDER
            .comment("How many can hold on to one person, or to one boat. A boat held by as many lies still.")
            .defineInRange("holders", 3, 1, 16);

    static final ModConfigSpec.DoubleValue DRAG_DOWN = BUILDER
            .comment("How fast whoever they hold goes down, in blocks a second, however many hold them.")
            .defineInRange("dragDown", 1.5, 0.0, 20.0);

    static final ModConfigSpec.DoubleValue HELD_SPEED = BUILDER
            .comment("How much of their pace whoever they hold keeps, to all sides.")
            .defineInRange("heldSpeed", 0.5, 0.0, 1.0);

    static final ModConfigSpec.DoubleValue HELD_BOAT_SPEED = BUILDER
            .comment("How much of its speed a boat keeps for each that holds on to it.")
            .defineInRange("heldBoatSpeed", 0.6, 0.0, 1.0);

    static final ModConfigSpec.DoubleValue FLOATER_DRIFT = BUILDER
            .comment("How fast a floater drifts to where it heard something, in blocks a second.")
            .defineInRange("floaterDrift", 0.3, 0.0, 20.0);

    static final ModConfigSpec.DoubleValue HAULER_HEARS = BUILDER
            .comment("How far off a hauler hears whoever swims about, or a boat under way, in blocks.")
            .defineInRange("haulerHears", 16.0, 0.0, 64.0);

    static final ModConfigSpec.DoubleValue CHAIN_LENGTH = BUILDER
            .comment("How long the chain on its anchor is, in blocks: no further does it throw it, nor a boat on it get.")
            .defineInRange("chainLength", 12.0, 1.0, 64.0);

    static final ModConfigSpec.DoubleValue CHAIN_HEALTH = BUILDER
            .comment("How much damage the chain takes before it breaks.")
            .defineInRange("chainHealth", 10.0, 0.1, 1000.0);

    static final ModConfigSpec.DoubleValue HAUL_SPEED = BUILDER
            .comment("How fast it hauls in whoever is on the hook, in blocks a second.")
            .defineInRange("haulSpeed", 3.0, 0.0, 20.0);

    static {
        BUILDER.pop();
        BUILDER.comment("The boats one walks about on (apoc-ark's), and the infected that hold on to them and come aboard.").push("walkedBoats");
    }

    static final ModConfigSpec.IntValue BOAT_HOLDERS = BUILDER
            .comment("How many of those of the water can hold on to one. Each leaves her [water] heldBoatSpeed of her speed.")
            .defineInRange("holders", 4, 0, 32);

    static final ModConfigSpec.IntValue BOAT_HELD = BUILDER
            .comment("Seconds they hang at her side before they climb over it.")
            .defineInRange("climbAfterSeconds", 3, 0, 3600);

    static final ModConfigSpec.IntValue ABOARD = BUILDER
            .comment("How many infected of all kinds can be aboard one at a time. No more than so many come.")
            .defineInRange("aboard", 6, 0, 256);

    static final ModConfigSpec.IntValue BOAT_DOOR = BUILDER
            .comment("Seconds they pound at one of her shut doors before it gives, however many of them do.")
            .defineInRange("doorSeconds", 6, 0, 3600);

    static {
        BUILDER.pop();
        BUILDER.comment("The crows of the dead towns. They harm nobody and help nobody.").push("crows");
    }

    static final ModConfigSpec.BooleanValue CROWS = BUILDER
            .comment("Whether crows come by themselves, in towns and at the structures in #apoc_mobs:crows. They are animals and",
                    "take up the room vanilla gives those.")
            .define("enabled", true);

    static final ModConfigSpec.IntValue CROWS_ROUND = BUILDER
            .comment("At most this many round one player.")
            .defineInRange("mostRoundPlayer", 6, 0, 64);

    static final ModConfigSpec.IntValue CROWS_TOGETHER = BUILDER
            .comment("At most this many where there is a shrine, or once a group has come down together.")
            .defineInRange("mostTogether", 10, 0, 64);

    static final ModConfigSpec.BooleanValue CROW_FLOCKS = BUILDER
            .comment("Whether new land gets the flocks its data gives it (data/*/apoc_mobs/crow_flock): over some shrines, over some",
                    "towns. Those that are there stay; /apoc_mobs crows flock works either way.")
            .define("flocks", true);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("The far end: what the infected are where regions are of tier 5 (apoc-raid's, by distance from 0,0). At tier 1 they",
                "are as the rest of this file has them; in between they are on a straight line from the one to the other. What they can",
                "do far out (dig, build, run, never sleep) is data: apoc_mobs/ability, by tier.").push("farEnd");
    }

    static final ModConfigSpec.DoubleValue FAR_HEALTH = BUILDER
            .comment("Times as much health.")
            .defineInRange("health", 3.0, 0.1, 100.0);

    static final ModConfigSpec.DoubleValue FAR_DAMAGE = BUILDER
            .comment("Times as much damage a blow.")
            .defineInRange("damage", 3.0, 0.1, 100.0);

    static final ModConfigSpec.DoubleValue FAR_PACE = BUILDER
            .comment("Times as fast over the ground.")
            .defineInRange("pace", 1.55, 0.1, 10.0);

    static final ModConfigSpec.DoubleValue FAR_SIGHT = BUILDER
            .comment("Times as far that they see, hunt and find their way.")
            .defineInRange("sight", 1.5, 0.1, 4.0);

    static final ModConfigSpec.DoubleValue FAR_ARMOR = BUILDER
            .comment("Armour (a full set of iron is 15). What goes through armour goes through this.")
            .defineInRange("armor", 12.0, 0.0, 30.0);

    static final ModConfigSpec.DoubleValue FAR_CORE = BUILDER
            .comment("Times as much that the core takes before it shatters.")
            .defineInRange("core", 3.0, 0.1, 100.0);

    static final ModConfigSpec.DoubleValue FAR_KNOCKBACK = BUILDER
            .comment("Knockback resistance (0 none, 1 immovable).")
            .defineInRange("knockbackResistance", 0.8, 0.0, 1.0);

    static final ModConfigSpec.IntValue FAR_BLOW_TICKS = BUILDER
            .comment("Ticks between one's blows (20 near the origin).")
            .defineInRange("blowTicks", 8, 1, 20);

    static final ModConfigSpec.IntValue FAR_BREATHER = BUILDER
            .comment("Ticks for which whoever they struck cannot be hurt again (10 near the origin, as in vanilla): the fewer, the worse",
                    "it is to have many of them about one.")
            .defineInRange("breatherTicks", 4, 0, 10);

    static final ModConfigSpec.DoubleValue FAR_DIGGING = BUILDER
            .comment("Times as fast that they break what is in their way.")
            .defineInRange("digging", 4.0, 0.1, 100.0);

    static final ModConfigSpec.DoubleValue FAR_BREAKING = BUILDER
            .comment("Times as many blocks that they may break a second and in one chunk ([breaking]), and steps of ash they may grow.")
            .defineInRange("breaking", 16.0, 0.1, 100.0);

    static final ModConfigSpec.DoubleValue FAR_AT_ONCE = BUILDER
            .comment("Times as many of a horde, and of all hordes, that are in the world at once ([hordes]).")
            .defineInRange("hordeAtOnce", 7.0, 0.1, 32.0);

    static final ModConfigSpec.DoubleValue FAR_HORDE = BUILDER
            .comment("Times as many that come in a horde. This alone is on no straight line but by the cube of how far out it is: 17 times",
                    "at tier 2 with 1000, 126 at tier 3, 422 at tier 4.")
            .defineInRange("hordeSize", 1000.0, 1.0, 10000.0);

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

    public static double farHealth() {
        return value(FAR_HEALTH);
    }

    public static double farDamage() {
        return value(FAR_DAMAGE);
    }

    public static double farPace() {
        return value(FAR_PACE);
    }

    public static double farSight() {
        return value(FAR_SIGHT);
    }

    public static double farArmor() {
        return value(FAR_ARMOR);
    }

    public static double farCore() {
        return value(FAR_CORE);
    }

    public static double farKnockbackResistance() {
        return value(FAR_KNOCKBACK);
    }

    /** Ticks between blows, so far out. */
    public static int blowTicks(float peril) {
        return Math.round(Mth.lerp(peril, 20, SPEC.isLoaded() ? FAR_BLOW_TICKS.getAsInt() : FAR_BLOW_TICKS.getDefault()));
    }

    /** Ticks for which one struck is safe from the next, so far out. */
    public static int breather(float peril) {
        return Math.round(Mth.lerp(peril, 10, SPEC.isLoaded() ? FAR_BREATHER.getAsInt() : FAR_BREATHER.getDefault()));
    }

    /** Times as fast at breaking, so far out. */
    public static double digging(float peril) {
        return Peril.times(peril, value(FAR_DIGGING));
    }

    public static int perSecond(float peril) {
        return (int) Math.round(perSecond() * Peril.times(peril, value(FAR_BREAKING)));
    }

    public static int perChunk(float peril) {
        return (int) Math.round(perChunk() * Peril.times(peril, value(FAR_BREAKING)));
    }

    public static int hordeHere(float peril) {
        return (int) Math.round(hordeHere() * Peril.times(peril, value(FAR_AT_ONCE)));
    }

    public static int hordesHere(float peril) {
        return (int) Math.round(hordesHere() * Peril.times(peril, value(FAR_AT_ONCE)));
    }

    /** How many come where {@code size} were asked for, so far out. */
    public static int hordeSize(int size, float peril) {
        return (int) Math.min(Integer.MAX_VALUE, Math.round(size * (1 + (value(FAR_HORDE) - 1) * peril * peril * peril)));
    }

    public static double wakeRange() {
        return value(WAKE_RANGE);
    }

    public static double creepingWakeRange() {
        return value(CREEPING_WAKE_RANGE);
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

    public static double eliteHealth() {
        return value(ELITE_HEALTH);
    }

    public static double eliteDamage() {
        return value(ELITE_DAMAGE);
    }

    public static double eliteKnockbackResistance() {
        return value(ELITE_KNOCKBACK);
    }

    public static int eliteExperience() {
        return SPEC.isLoaded() ? ELITE_XP.getAsInt() : ELITE_XP.getDefault();
    }

    /** For tests: sets how far a call carries, returning the old value. Only while the config is loaded. */
    public static double setCallRadiusForTests(double radius) {
        double was = callRadius();
        CALL_RADIUS.set(radius);
        return was;
    }

    /** For tests: sets the cooldown between calls in seconds, returning the old value. Only while the config is loaded. */
    public static int setCallCooldownSecondsForTests(int seconds) {
        int was = callCooldownTicks() / 20;
        CALL_COOLDOWN.set(seconds);
        return was;
    }

    public static float eliteThreatBonus() {
        return (float) value(THREAT_BONUS);
    }

    public static double callChance() {
        return value(CALL_CHANCE);
    }

    /** For tests: sets the call chance, returning the old value. Only while the config is loaded. */
    public static double setCallChanceForTests(double chance) {
        double was = callChance();
        CALL_CHANCE.set(chance);
        return was;
    }

    public static int callCooldownTicks() {
        return (SPEC.isLoaded() ? CALL_COOLDOWN.getAsInt() : CALL_COOLDOWN.getDefault()) * 20;
    }

    public static int callsPerLife() {
        return SPEC.isLoaded() ? CALLS_PER_LIFE.getAsInt() : CALLS_PER_LIFE.getDefault();
    }

    public static double callRadius() {
        return value(CALL_RADIUS);
    }

    public static int callSize() {
        return SPEC.isLoaded() ? CALL_SIZE.getAsInt() : CALL_SIZE.getDefault();
    }

    public static int puddles() {
        return SPEC.isLoaded() ? PUDDLES.getAsInt() : PUDDLES.getDefault();
    }

    /** For tests: sets how many puddles may lie, returning the old value. Only while the config is loaded. */
    public static int setPuddlesForTests(int most) {
        int was = puddles();
        PUDDLES.set(most);
        return was;
    }

    public static boolean seenComing() {
        return SPEC.isLoaded() ? SEEN_COMING.getAsBoolean() : SEEN_COMING.getDefault();
    }

    public static boolean setSeenComingForTests(boolean enabled) {
        boolean was = seenComing();
        SEEN_COMING.set(enabled);
        return was;
    }

    public static float ebbSeconds() {
        return (float) value(EBB_SECONDS);
    }

    public static int hordeHere() {
        return SPEC.isLoaded() ? HORDE_HERE.getAsInt() : HORDE_HERE.getDefault();
    }

    /** For tests: sets how many of one horde may be here, returning the old value. Only while the config is loaded. */
    public static int setHordeHereForTests(int most) {
        int was = hordeHere();
        HORDE_HERE.set(most);
        return was;
    }

    public static int hordesHere() {
        return SPEC.isLoaded() ? HORDES_HERE.getAsInt() : HORDES_HERE.getDefault();
    }

    public static double lampRange() {
        return value(LAMP_RANGE);
    }

    /** For tests: sets how much further off a lamp is seen, returning the old value. Only while the config is loaded. */
    public static double setLampRangeForTests(double times) {
        double was = lampRange();
        LAMP_RANGE.set(times);
        return was;
    }

    public static double swimmingHeard() {
        return value(SWIMMING_HEARD);
    }

    public static double stepsOnIceHeard() {
        return value(STEPS_HEARD);
    }

    public static double touch() {
        return value(TOUCH);
    }

    public static int quietTicks() {
        return (SPEC.isLoaded() ? QUIET.getAsInt() : QUIET.getDefault()) * 20;
    }

    public static double riseSpeed() {
        return value(RISE_SPEED);
    }

    public static int holders() {
        return SPEC.isLoaded() ? HOLDERS.getAsInt() : HOLDERS.getDefault();
    }

    public static double dragDown() {
        return value(DRAG_DOWN);
    }

    public static double heldSpeed() {
        return value(HELD_SPEED);
    }

    public static double heldBoatSpeed() {
        return value(HELD_BOAT_SPEED);
    }

    public static int boatHolders() {
        return SPEC.isLoaded() ? BOAT_HOLDERS.getAsInt() : BOAT_HOLDERS.getDefault();
    }

    public static int boatHeldTicks() {
        return (SPEC.isLoaded() ? BOAT_HELD.getAsInt() : BOAT_HELD.getDefault()) * 20;
    }

    public static int aboard() {
        return SPEC.isLoaded() ? ABOARD.getAsInt() : ABOARD.getDefault();
    }

    public static int boatDoorTicks() {
        return (SPEC.isLoaded() ? BOAT_DOOR.getAsInt() : BOAT_DOOR.getDefault()) * 20;
    }

    public static double floaterDrift() {
        return value(FLOATER_DRIFT);
    }

    public static double haulerHears() {
        return value(HAULER_HEARS);
    }

    public static double chainLength() {
        return value(CHAIN_LENGTH);
    }

    public static double chainHealth() {
        return value(CHAIN_HEALTH);
    }

    public static double haulSpeed() {
        return value(HAUL_SPEED);
    }

    public static boolean crows() {
        return SPEC.isLoaded() ? CROWS.getAsBoolean() : CROWS.getDefault();
    }

    public static int crowsRound() {
        return SPEC.isLoaded() ? CROWS_ROUND.getAsInt() : CROWS_ROUND.getDefault();
    }

    public static int crowsTogether() {
        return SPEC.isLoaded() ? CROWS_TOGETHER.getAsInt() : CROWS_TOGETHER.getDefault();
    }

    public static boolean crowFlocks() {
        return SPEC.isLoaded() ? CROW_FLOCKS.getAsBoolean() : CROW_FLOCKS.getDefault();
    }

    private static double value(ModConfigSpec.DoubleValue v) {
        return SPEC.isLoaded() ? v.getAsDouble() : v.getDefault();
    }

    public static double armlessReach() {
        return SPEC.isLoaded() ? ARMLESS_REACH.getAsDouble() : ARMLESS_REACH.getDefault();
    }
}
