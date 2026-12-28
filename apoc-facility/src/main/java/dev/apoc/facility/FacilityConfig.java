package dev.apoc.facility;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server configuration for apoc-facility ({@code serverconfig/apoc_facility-server.toml}). */
public final class FacilityConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.comment("Reactors that blow up by themselves: so far the icebreaker's port one.").push("reactor");
    }

    public static final ModConfigSpec.BooleanValue REACTOR_BLOWS_UP = BUILDER
            .comment("Whether they do. By hand one can be blown up in any case.")
            .define("blowsUp", true);
    public static final ModConfigSpec.DoubleValue REACTOR_CHANCE = BUILDER
            .comment("How likely, each of the three times it is drawn between two refreshes of the map: when somebody comes within 120 blocks",
                    "for the first time ten minutes after one, in the second half, and in the last half hour.")
            .defineInRange("chance", 0.1, 0.0, 1.0);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Security doors, shutters and keycard readers.").push("security");
    }

    public static final ModConfigSpec.IntValue DEFAULT_AUTO_CLOSE_SECONDS = BUILDER
            .comment("Seconds after which an opened security door or shutter closes by itself, where its lock does not say (0: it stays open until",
                    "the sortie of whoever opened it ends, by extraction or by death).")
            .defineInRange("defaultAutoCloseSeconds", 0, 0, 600);

    public static final ModConfigSpec.DoubleValue BLAST_DOOR_NOISE = BUILDER
            .comment("How far a blast door or a shutter is heard as it is opened, in blocks.")
            .defineInRange("blastDoorNoise", 36.0, 0.0, 128.0);

    public static final ModConfigSpec.DoubleValue KEY_DOOR_NOISE = BUILDER
            .comment("How far any other locked door is heard as it is opened, in blocks.")
            .defineInRange("keyDoorNoise", 12.0, 0.0, 128.0);

    static {
        BUILDER.pop();
        BUILDER.comment("Field fortifications and defensive obstacles.").push("military");
    }

    public static final ModConfigSpec.DoubleValue RAZOR_WIRE_DAMAGE = BUILDER
            .comment("Damage dealt by razor wire per movement tick interval (20 ticks).")
            .defineInRange("razorWireDamage", 1.0, 0.0, 20.0);

    public static final ModConfigSpec.DoubleValue RAZOR_WIRE_INJURY_SEVERITY = BUILDER
            .comment("Light-bleed injury severity applied via MedicalApi when moving through razor wire.")
            .defineInRange("razorWireInjurySeverity", 0.25, 0.0, 1.0);

    static {
        BUILDER.pop();
        BUILDER.comment("The heavy machine gun.").push("heavyMachineGun");
    }

    public static final ModConfigSpec.IntValue MACHINE_GUN_AMMO_MIN = BUILDER
            .comment("The fewest rounds one is found with. Rolled as someone first mans it, and again after each surge.")
            .defineInRange("ammoMin", 60, 0, 100_000);

    public static final ModConfigSpec.IntValue MACHINE_GUN_AMMO_MAX = BUILDER
            .comment("The most rounds one is found with.")
            .defineInRange("ammoMax", 200, 0, 100_000);

    public static final ModConfigSpec.DoubleValue MACHINE_GUN_DAMAGE = BUILDER
            .comment("Damage a round does to the first it strikes.")
            .defineInRange("damage", 16.0, 0.0, 1000.0);

    public static final ModConfigSpec.IntValue MACHINE_GUN_TARGETS = BUILDER
            .comment("How many a round goes through, the last included.")
            .defineInRange("targets", 2, 1, 100);

    public static final ModConfigSpec.DoubleValue MACHINE_GUN_PIERCE = BUILDER
            .comment("How much of its damage a round keeps for the next.")
            .defineInRange("pierce", 0.7, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue MACHINE_GUN_RATE = BUILDER
            .comment("Rounds a second.")
            .defineInRange("rate", 8.0, 0.1, 100.0);

    public static final ModConfigSpec.DoubleValue MACHINE_GUN_RANGE = BUILDER
            .comment("How far a round goes from the muzzle, in blocks.")
            .defineInRange("range", 96.0, 1.0, 256.0);

    public static final ModConfigSpec.DoubleValue MACHINE_GUN_ARC = BUILDER
            .comment("How far it turns to either side, in degrees.")
            .defineInRange("arc", 70.0, 0.0, 180.0);

    public static final ModConfigSpec.DoubleValue MACHINE_GUN_UP = BUILDER
            .comment("How far it tilts up, in degrees.")
            .defineInRange("up", 45.0, 0.0, 90.0);

    public static final ModConfigSpec.DoubleValue MACHINE_GUN_DOWN = BUILDER
            .comment("How far it tilts down, in degrees.")
            .defineInRange("down", 25.0, 0.0, 90.0);

    public static final ModConfigSpec.DoubleValue MACHINE_GUN_RECOIL = BUILDER
            .comment("How far each round kicks the gunner's view up, in degrees.")
            .defineInRange("recoil", 0.4, 0.0, 45.0);

    public static final ModConfigSpec.DoubleValue MACHINE_GUN_NOISE = BUILDER
            .comment("How far it is heard as it fires, in blocks.")
            .defineInRange("noise", 64.0, 0.0, 256.0);

    static {
        BUILDER.pop();
        BUILDER.comment("Ark twin anti-aircraft ball turrets.").push("arkAaTurret");
    }

    public static final ModConfigSpec.DoubleValue ARK_AA_TURRET_DAMAGE = BUILDER
            .comment("Direct hit damage per autocannon round.")
            .defineInRange("damage", 14.0, 0.0, 1000.0);

    public static final ModConfigSpec.DoubleValue ARK_AA_TURRET_SPLASH_DAMAGE = BUILDER
            .comment("Maximum flak splash damage near the impact point.")
            .defineInRange("splashDamage", 6.0, 0.0, 1000.0);

    public static final ModConfigSpec.DoubleValue ARK_AA_TURRET_SPLASH_RADIUS = BUILDER
            .comment("Flak splash damage radius on impact, in blocks.")
            .defineInRange("splashRadius", 2.5, 0.0, 16.0);

    public static final ModConfigSpec.DoubleValue ARK_AA_TURRET_RATE = BUILDER
            .comment("Combined alternating rounds a second across both barrels.")
            .defineInRange("rate", 10.0, 0.5, 40.0);

    public static final ModConfigSpec.DoubleValue ARK_AA_TURRET_RANGE = BUILDER
            .comment("How far each round reaches, in blocks.")
            .defineInRange("range", 160.0, 16.0, 256.0);

    public static final ModConfigSpec.DoubleValue ARK_AA_TURRET_HEAT_PER_SHOT = BUILDER
            .comment("Heat added per round out of 100.")
            .defineInRange("heatPerShot", 2.8, 0.1, 100.0);

    public static final ModConfigSpec.DoubleValue ARK_AA_TURRET_COOL_PER_SECOND = BUILDER
            .comment("Heat dissipated per second while not firing.")
            .defineInRange("coolPerSecond", 22.0, 1.0, 100.0);

    public static final ModConfigSpec.DoubleValue ARK_AA_TURRET_OVERHEAT_COOL_PER_SECOND = BUILDER
            .comment("Heat dissipated per second while overheated.")
            .defineInRange("overheatCoolPerSecond", 20.0, 1.0, 100.0);

    public static final ModConfigSpec.DoubleValue ARK_AA_TURRET_RECOIL = BUILDER
            .comment("How far each round kicks the gunner's view up, in degrees.")
            .defineInRange("recoil", 0.25, 0.0, 45.0);

    public static final ModConfigSpec.DoubleValue ARK_AA_TURRET_NOISE = BUILDER
            .comment("How far the turret is heard as it fires, in blocks.")
            .defineInRange("noise", 80.0, 0.0, 256.0);

    static {
        BUILDER.pop();
        BUILDER.comment("Tripod automatic grenade launcher.").push("grenadeLauncher");
    }

    public static final ModConfigSpec.IntValue GRENADE_LAUNCHER_AMMO_MIN = BUILDER
            .comment("Fewest rounds found per surge.")
            .defineInRange("ammoMin", 16, 0, 100_000);

    public static final ModConfigSpec.IntValue GRENADE_LAUNCHER_AMMO_MAX = BUILDER
            .comment("Most rounds found per surge.")
            .defineInRange("ammoMax", 36, 0, 100_000);

    public static final ModConfigSpec.DoubleValue GRENADE_LAUNCHER_DIRECT_DUD_DAMAGE = BUILDER
            .comment("Kinetic impact damage dealt by an unarmed grenade hitting inside minimum arming distance.")
            .defineInRange("directDudDamage", 9.0, 0.0, 1000.0);

    public static final ModConfigSpec.DoubleValue GRENADE_LAUNCHER_BLAST_DAMAGE = BUILDER
            .comment("Peak blast damage dealt by an armed grenade.")
            .defineInRange("blastDamage", 18.0, 0.0, 1000.0);

    public static final ModConfigSpec.DoubleValue GRENADE_LAUNCHER_BLAST_RADIUS = BUILDER
            .comment("HE-Frag blast radius, in blocks.")
            .defineInRange("blastRadius", 4.0, 0.5, 32.0);

    public static final ModConfigSpec.DoubleValue GRENADE_LAUNCHER_ARMING_DISTANCE = BUILDER
            .comment("Minimum distance a grenade must travel before its fuze arms, in blocks.")
            .defineInRange("armingDistance", 8.0, 0.0, 64.0);

    public static final ModConfigSpec.DoubleValue GRENADE_LAUNCHER_RATE = BUILDER
            .comment("Rounds a second.")
            .defineInRange("rate", 3.5, 0.1, 20.0);

    public static final ModConfigSpec.DoubleValue GRENADE_LAUNCHER_SPEED = BUILDER
            .comment("Muzzle velocity, in blocks per tick.")
            .defineInRange("speed", 2.1, 0.2, 10.0);

    public static final ModConfigSpec.DoubleValue GRENADE_LAUNCHER_ARC = BUILDER
            .comment("Horizontal traverse to either side, in degrees.")
            .defineInRange("arc", 55.0, 0.0, 180.0);

    public static final ModConfigSpec.DoubleValue GRENADE_LAUNCHER_UP = BUILDER
            .comment("Maximum elevation angle, in degrees.")
            .defineInRange("up", 35.0, 0.0, 89.0);

    public static final ModConfigSpec.DoubleValue GRENADE_LAUNCHER_DOWN = BUILDER
            .comment("Maximum depression angle, in degrees.")
            .defineInRange("down", 20.0, 0.0, 89.0);

    public static final ModConfigSpec.DoubleValue GRENADE_LAUNCHER_RECOIL = BUILDER
            .comment("Camera pitch kick per round, in degrees.")
            .defineInRange("recoil", 0.6, 0.0, 45.0);

    public static final ModConfigSpec.DoubleValue GRENADE_LAUNCHER_NOISE = BUILDER
            .comment("How far firing is heard, in blocks.")
            .defineInRange("noise", 72.0, 0.0, 256.0);

    static {
        BUILDER.pop();
        BUILDER.comment("Field 82mm mortar emplacement.").push("mortar");
    }

    public static final ModConfigSpec.IntValue MORTAR_AMMO_MIN = BUILDER
            .comment("Fewest shells found per surge.")
            .defineInRange("ammoMin", 6, 0, 100_000);

    public static final ModConfigSpec.IntValue MORTAR_AMMO_MAX = BUILDER
            .comment("Most shells found per surge.")
            .defineInRange("ammoMax", 14, 0, 100_000);

    public static final ModConfigSpec.DoubleValue MORTAR_BLAST_DAMAGE = BUILDER
            .comment("Peak blast damage dealt by a detonated mortar shell.")
            .defineInRange("blastDamage", 34.0, 0.0, 1000.0);

    public static final ModConfigSpec.DoubleValue MORTAR_BLAST_RADIUS = BUILDER
            .comment("Mortar blast radius, in blocks.")
            .defineInRange("blastRadius", 6.5, 0.5, 32.0);

    public static final ModConfigSpec.DoubleValue MORTAR_ARMING_DISTANCE = BUILDER
            .comment("Minimum distance a shell must travel from the tube before arming, in blocks.")
            .defineInRange("armingDistance", 6.0, 0.0, 64.0);

    public static final ModConfigSpec.DoubleValue MORTAR_RATE = BUILDER
            .comment("Shells a second.")
            .defineInRange("rate", 0.5, 0.05, 10.0);

    public static final ModConfigSpec.DoubleValue MORTAR_SPEED = BUILDER
            .comment("Muzzle velocity, in blocks per tick.")
            .defineInRange("speed", 1.85, 0.2, 10.0);

    public static final ModConfigSpec.DoubleValue MORTAR_ARC = BUILDER
            .comment("Horizontal traverse to either side, in degrees.")
            .defineInRange("arc", 45.0, 0.0, 180.0);

    public static final ModConfigSpec.DoubleValue MORTAR_MIN_ELEVATION = BUILDER
            .comment("Lowest firing elevation above horizontal, in degrees.")
            .defineInRange("minElevation", 45.0, 10.0, 89.0);

    public static final ModConfigSpec.DoubleValue MORTAR_MAX_ELEVATION = BUILDER
            .comment("Highest firing elevation above horizontal, in degrees.")
            .defineInRange("maxElevation", 85.0, 10.0, 89.0);

    public static final ModConfigSpec.DoubleValue MORTAR_RECOIL = BUILDER
            .comment("Camera pitch kick per shell, in degrees.")
            .defineInRange("recoil", 1.2, 0.0, 45.0);

    public static final ModConfigSpec.DoubleValue MORTAR_NOISE = BUILDER
            .comment("How far firing is heard, in blocks.")
            .defineInRange("noise", 96.0, 0.0, 256.0);

    static {
        BUILDER.pop();
        BUILDER.comment("Tripod anti-armor recoilless rifle.").push("recoillessRifle");
    }

    public static final ModConfigSpec.IntValue RECOILLESS_AMMO_MIN = BUILDER
            .comment("Fewest rounds found per surge.")
            .defineInRange("ammoMin", 4, 0, 100_000);

    public static final ModConfigSpec.IntValue RECOILLESS_AMMO_MAX = BUILDER
            .comment("Most rounds found per surge.")
            .defineInRange("ammoMax", 8, 0, 100_000);

    public static final ModConfigSpec.DoubleValue RECOILLESS_DIRECT_DAMAGE = BUILDER
            .comment("Direct piercing damage on entity hit.")
            .defineInRange("directDamage", 42.0, 0.0, 1000.0);

    public static final ModConfigSpec.DoubleValue RECOILLESS_BLAST_DAMAGE = BUILDER
            .comment("Peak splash damage around impact point.")
            .defineInRange("blastDamage", 20.0, 0.0, 1000.0);

    public static final ModConfigSpec.DoubleValue RECOILLESS_BLAST_RADIUS = BUILDER
            .comment("HE splash radius on impact, in blocks.")
            .defineInRange("blastRadius", 3.2, 0.5, 32.0);

    public static final ModConfigSpec.DoubleValue RECOILLESS_BACKBLAST_DAMAGE = BUILDER
            .comment("Overpressure fire damage dealt inside the rear Venturi backblast cone.")
            .defineInRange("backblastDamage", 14.0, 0.0, 1000.0);

    public static final ModConfigSpec.DoubleValue RECOILLESS_BACKBLAST_RANGE = BUILDER
            .comment("Rear Venturi backblast hazard cone length, in blocks.")
            .defineInRange("backblastRange", 4.5, 0.0, 16.0);

    public static final ModConfigSpec.DoubleValue RECOILLESS_RATE = BUILDER
            .comment("Rounds a second.")
            .defineInRange("rate", 0.35, 0.05, 10.0);

    public static final ModConfigSpec.DoubleValue RECOILLESS_SPEED = BUILDER
            .comment("Muzzle velocity, in blocks per tick.")
            .defineInRange("speed", 4.0, 0.5, 12.0);

    public static final ModConfigSpec.DoubleValue RECOILLESS_ARC = BUILDER
            .comment("Horizontal traverse to either side, in degrees.")
            .defineInRange("arc", 50.0, 0.0, 180.0);

    public static final ModConfigSpec.DoubleValue RECOILLESS_UP = BUILDER
            .comment("Maximum elevation angle, in degrees.")
            .defineInRange("up", 25.0, 0.0, 89.0);

    public static final ModConfigSpec.DoubleValue RECOILLESS_DOWN = BUILDER
            .comment("Maximum depression angle, in degrees.")
            .defineInRange("down", 15.0, 0.0, 89.0);

    public static final ModConfigSpec.DoubleValue RECOILLESS_RECOIL = BUILDER
            .comment("Camera pitch kick per round, in degrees.")
            .defineInRange("recoil", 1.5, 0.0, 45.0);

    public static final ModConfigSpec.DoubleValue RECOILLESS_NOISE = BUILDER
            .comment("How far firing is heard, in blocks.")
            .defineInRange("noise", 110.0, 0.0, 256.0);

    static {
        BUILDER.pop();
        BUILDER.comment("Safehouses: the place round a safehouse generator that is on.").push("safehouse");
    }

    public static final ModConfigSpec.IntValue SAFEHOUSE_RADIUS = BUILDER
            .comment("How far a safehouse reaches round its generator, in blocks (measured flat, at any height).")
            .defineInRange("radius", 32, 1, 256);

    public static final ModConfigSpec.IntValue SAFEHOUSE_GENERATOR_DURABILITY = BUILDER
            .comment("How much damage from mobs a safehouse generator takes before it breaks and the safehouse falls.")
            .defineInRange("generatorDurability", 200, 1, 1_000_000);

    public static final ModConfigSpec.DoubleValue FENCE_DAMAGE = BUILDER
            .comment("What a wire mesh fence in a safehouse does to whoever touches it, every half second.")
            .defineInRange("fenceDamage", 1.0, 0, 1000);

    public static final ModConfigSpec.IntValue REPELLER_RADIUS = BUILDER
            .comment("How far a repeller's pulse reaches, in blocks.")
            .defineInRange("repellerRadius", 20, 1, 128);

    public static final ModConfigSpec.IntValue REPELLER_SECONDS = BUILDER
            .comment("Seconds from one pulse of a repeller to the next.")
            .defineInRange("repellerSeconds", 30, 1, 3600);

    public static final ModConfigSpec.IntValue REPELLED_SECONDS = BUILDER
            .comment("Seconds the infected run from a pulse; then they come back.")
            .defineInRange("repelledSeconds", 5, 0, 3600);

    static {
        BUILDER.pop();
        BUILDER.comment("The keys to a building's own locked rooms.").push("keys");
    }

    public static final ModConfigSpec.DoubleValue KEY_CONTAINER_CHANCE = BUILDER
            .comment("The chance that a container in the building, not locked up itself, has one, as its loot is rolled.")
            .defineInRange("unlockedContainerChance", 0.3, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue KEY_MOB_CHANCE = BUILDER
            .comment("The chance that a hostile mob killed by a player in the building or near it has one.")
            .defineInRange("mobChance", 0.08, 0.0, 1.0);

    public static final ModConfigSpec.IntValue KEY_MOB_RANGE = BUILDER
            .comment("How near: within this many blocks of the building.")
            .defineInRange("mobRange", 32, 0, 128);

    static {
        BUILDER.pop();
        BUILDER.comment("The loudspeakers of the towns.").push("loudspeakers");
    }

    public static final ModConfigSpec.BooleanValue LOUDSPEAKERS = BUILDER
            .comment("Whether anything comes out of them: the tune at five each day, and now and then something nobody asked for.",
                    "What and at what hour is in the data packs: data/<namespace>/apoc_facility/broadcast.")
            .define("enabled", true);

    public static final ModConfigSpec.DoubleValue LOUDSPEAKER_DAYS = BUILDER
            .comment("In how many days of the game a town has one that nobody asked for, on average. Two are never less than half a day",
                    "apart, and there is none where no player is in the town or near it.")
            .defineInRange("daysBetween", 2.0, 1.0, 100.0);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Hot springs: the water over a spring stone.").push("spring");
    }

    public static final ModConfigSpec.DoubleValue SPRING_WARMTH = BUILDER
            .comment("How many degrees Celsius warmer it feels to whoever is in it. Water makes one 10 colder, and clothes that are wet keep half as warm.")
            .defineInRange("warmth", 50.0, 0.0, 200.0);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Level crossings that ring by themselves, as if a train came: wherever a level crossing signal stands.").push("crossing");
    }

    public static final ModConfigSpec.BooleanValue CROSSING_RINGS = BUILDER
            .comment("Whether they do.")
            .define("rings", true);

    public static final ModConfigSpec.DoubleValue CROSSING_CHANCE = BUILDER
            .comment("How likely one rings when somebody comes within 40 blocks of it: some seconds later, or as they walk away.",
                    "By daylight it is about two thirds of this, from dusk to dawn nearly half as much again.")
            .defineInRange("chance", 0.33, 0.0, 1.0);

    public static final ModConfigSpec.IntValue CROSSING_LEAST_REST = BUILDER
            .comment("Once it has rung it does not again for so many minutes at least,")
            .defineInRange("leastRestMinutes", 10, 0, 1440);

    public static final ModConfigSpec.IntValue CROSSING_MOST_REST = BUILDER
            .comment("and for so many at most.")
            .defineInRange("mostRestMinutes", 20, 0, 1440);

    static {
        BUILDER.pop();
        BUILDER.comment("The bell of a fire watch tower that strikes by itself, seldom, while nobody is near it: wherever a fire bell hangs.").push("fire_bell");
    }

    public static final ModConfigSpec.BooleanValue FIRE_BELL_STRIKES = BUILDER
            .comment("Whether it does.")
            .define("strikes", true);

    public static final ModConfigSpec.DoubleValue FIRE_BELL_CHANCE = BUILDER
            .comment("How likely, asked about once a minute (by the game's random ticks) while somebody is 28 to 112 blocks off and nobody nearer.")
            .defineInRange("chance", 0.05, 0.0, 1.0);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private FacilityConfig() {}

    public static boolean loudspeakers() {
        return SPEC.isLoaded() ? LOUDSPEAKERS.get() : true;
    }

    public static double loudspeakerDays() {
        return SPEC.isLoaded() ? LOUDSPEAKER_DAYS.get() : 2.0;
    }

    public static int defaultAutoCloseSeconds() {
        return SPEC.isLoaded() ? DEFAULT_AUTO_CLOSE_SECONDS.get() : 0;
    }

    public static float blastDoorNoise() {
        return (float) (SPEC.isLoaded() ? BLAST_DOOR_NOISE.get() : 36.0);
    }

    public static float keyDoorNoise() {
        return (float) (SPEC.isLoaded() ? KEY_DOOR_NOISE.get() : 12.0);
    }

    public static float razorWireDamage() {
        return (float) (SPEC.isLoaded() ? RAZOR_WIRE_DAMAGE.get() : 1.0);
    }

    public static float razorWireInjurySeverity() {
        return (float) (SPEC.isLoaded() ? RAZOR_WIRE_INJURY_SEVERITY.get() : 0.25);
    }

    public static double keyContainerChance() {
        return SPEC.isLoaded() ? KEY_CONTAINER_CHANCE.get() : 0.3;
    }

    public static double keyMobChance() {
        return SPEC.isLoaded() ? KEY_MOB_CHANCE.get() : 0.08;
    }

    public static int keyMobRange() {
        return SPEC.isLoaded() ? KEY_MOB_RANGE.get() : 32;
    }

    public static int safehouseRadius() {
        return SPEC.isLoaded() ? SAFEHOUSE_RADIUS.get() : 32;
    }

    public static int machineGunAmmoMin() {
        return SPEC.isLoaded() ? MACHINE_GUN_AMMO_MIN.get() : 60;
    }

    public static int machineGunAmmoMax() {
        return SPEC.isLoaded() ? MACHINE_GUN_AMMO_MAX.get() : 200;
    }

    public static float machineGunDamage() {
        return (float) (SPEC.isLoaded() ? MACHINE_GUN_DAMAGE.get() : 16.0);
    }

    public static int machineGunTargets() {
        return SPEC.isLoaded() ? MACHINE_GUN_TARGETS.get() : 2;
    }

    public static float machineGunPierce() {
        return (float) (SPEC.isLoaded() ? MACHINE_GUN_PIERCE.get() : 0.7);
    }

    public static float machineGunRate() {
        return (float) (SPEC.isLoaded() ? MACHINE_GUN_RATE.get() : 8.0);
    }

    public static double machineGunRange() {
        return SPEC.isLoaded() ? MACHINE_GUN_RANGE.get() : 96.0;
    }

    public static float machineGunArc() {
        return (float) (SPEC.isLoaded() ? MACHINE_GUN_ARC.get() : 70.0);
    }

    public static float machineGunUp() {
        return (float) (SPEC.isLoaded() ? MACHINE_GUN_UP.get() : 45.0);
    }

    public static float machineGunDown() {
        return (float) (SPEC.isLoaded() ? MACHINE_GUN_DOWN.get() : 25.0);
    }

    public static float machineGunRecoil() {
        return (float) (SPEC.isLoaded() ? MACHINE_GUN_RECOIL.get() : 0.4);
    }

    public static float machineGunNoise() {
        return (float) (SPEC.isLoaded() ? MACHINE_GUN_NOISE.get() : 64.0);
    }

    public static float arkAaTurretDamage() {
        return (float) (SPEC.isLoaded() ? ARK_AA_TURRET_DAMAGE.get() : 14.0);
    }

    public static float arkAaTurretSplashDamage() {
        return (float) (SPEC.isLoaded() ? ARK_AA_TURRET_SPLASH_DAMAGE.get() : 6.0);
    }

    public static float arkAaTurretSplashRadius() {
        return (float) (SPEC.isLoaded() ? ARK_AA_TURRET_SPLASH_RADIUS.get() : 2.5);
    }

    public static float arkAaTurretRate() {
        return (float) (SPEC.isLoaded() ? ARK_AA_TURRET_RATE.get() : 10.0);
    }

    public static double arkAaTurretRange() {
        return SPEC.isLoaded() ? ARK_AA_TURRET_RANGE.get() : 160.0;
    }

    public static float arkAaTurretHeatPerShot() {
        return (float) (SPEC.isLoaded() ? ARK_AA_TURRET_HEAT_PER_SHOT.get() : 2.8);
    }

    public static float arkAaTurretCoolPerSecond() {
        return (float) (SPEC.isLoaded() ? ARK_AA_TURRET_COOL_PER_SECOND.get() : 22.0);
    }

    public static float arkAaTurretOverheatCoolPerSecond() {
        return (float) (SPEC.isLoaded() ? ARK_AA_TURRET_OVERHEAT_COOL_PER_SECOND.get() : 20.0);
    }

    public static float arkAaTurretRecoil() {
        return (float) (SPEC.isLoaded() ? ARK_AA_TURRET_RECOIL.get() : 0.25);
    }

    public static float arkAaTurretNoise() {
        return (float) (SPEC.isLoaded() ? ARK_AA_TURRET_NOISE.get() : 80.0);
    }

    public static int grenadeLauncherAmmoMin() {
        return SPEC.isLoaded() ? GRENADE_LAUNCHER_AMMO_MIN.get() : 16;
    }

    public static int grenadeLauncherAmmoMax() {
        return SPEC.isLoaded() ? GRENADE_LAUNCHER_AMMO_MAX.get() : 36;
    }

    public static float grenadeLauncherDirectDudDamage() {
        return (float) (SPEC.isLoaded() ? GRENADE_LAUNCHER_DIRECT_DUD_DAMAGE.get() : 9.0);
    }

    public static float grenadeLauncherBlastDamage() {
        return (float) (SPEC.isLoaded() ? GRENADE_LAUNCHER_BLAST_DAMAGE.get() : 18.0);
    }

    public static double grenadeLauncherBlastRadius() {
        return SPEC.isLoaded() ? GRENADE_LAUNCHER_BLAST_RADIUS.get() : 4.0;
    }

    public static double grenadeLauncherArmingDistance() {
        return SPEC.isLoaded() ? GRENADE_LAUNCHER_ARMING_DISTANCE.get() : 8.0;
    }

    public static float grenadeLauncherRate() {
        return (float) (SPEC.isLoaded() ? GRENADE_LAUNCHER_RATE.get() : 3.5);
    }

    public static double grenadeLauncherSpeed() {
        return SPEC.isLoaded() ? GRENADE_LAUNCHER_SPEED.get() : 2.1;
    }

    public static float grenadeLauncherArc() {
        return (float) (SPEC.isLoaded() ? GRENADE_LAUNCHER_ARC.get() : 55.0);
    }

    public static float grenadeLauncherUp() {
        return (float) (SPEC.isLoaded() ? GRENADE_LAUNCHER_UP.get() : 35.0);
    }

    public static float grenadeLauncherDown() {
        return (float) (SPEC.isLoaded() ? GRENADE_LAUNCHER_DOWN.get() : 20.0);
    }

    public static float grenadeLauncherRecoil() {
        return (float) (SPEC.isLoaded() ? GRENADE_LAUNCHER_RECOIL.get() : 0.6);
    }

    public static float grenadeLauncherNoise() {
        return (float) (SPEC.isLoaded() ? GRENADE_LAUNCHER_NOISE.get() : 72.0);
    }

    public static int mortarAmmoMin() {
        return SPEC.isLoaded() ? MORTAR_AMMO_MIN.get() : 6;
    }

    public static int mortarAmmoMax() {
        return SPEC.isLoaded() ? MORTAR_AMMO_MAX.get() : 14;
    }

    public static float mortarBlastDamage() {
        return (float) (SPEC.isLoaded() ? MORTAR_BLAST_DAMAGE.get() : 34.0);
    }

    public static double mortarBlastRadius() {
        return SPEC.isLoaded() ? MORTAR_BLAST_RADIUS.get() : 6.5;
    }

    public static double mortarArmingDistance() {
        return SPEC.isLoaded() ? MORTAR_ARMING_DISTANCE.get() : 6.0;
    }

    public static float mortarRate() {
        return (float) (SPEC.isLoaded() ? MORTAR_RATE.get() : 0.5);
    }

    public static double mortarSpeed() {
        return SPEC.isLoaded() ? MORTAR_SPEED.get() : 1.85;
    }

    public static float mortarArc() {
        return (float) (SPEC.isLoaded() ? MORTAR_ARC.get() : 45.0);
    }

    public static float mortarMinElevation() {
        return (float) (SPEC.isLoaded() ? MORTAR_MIN_ELEVATION.get() : 45.0);
    }

    public static float mortarMaxElevation() {
        return (float) (SPEC.isLoaded() ? MORTAR_MAX_ELEVATION.get() : 85.0);
    }

    public static float mortarRecoil() {
        return (float) (SPEC.isLoaded() ? MORTAR_RECOIL.get() : 1.2);
    }

    public static float mortarNoise() {
        return (float) (SPEC.isLoaded() ? MORTAR_NOISE.get() : 96.0);
    }

    public static int recoillessAmmoMin() {
        return SPEC.isLoaded() ? RECOILLESS_AMMO_MIN.get() : 4;
    }

    public static int recoillessAmmoMax() {
        return SPEC.isLoaded() ? RECOILLESS_AMMO_MAX.get() : 8;
    }

    public static float recoillessDirectDamage() {
        return (float) (SPEC.isLoaded() ? RECOILLESS_DIRECT_DAMAGE.get() : 42.0);
    }

    public static float recoillessBlastDamage() {
        return (float) (SPEC.isLoaded() ? RECOILLESS_BLAST_DAMAGE.get() : 20.0);
    }

    public static double recoillessBlastRadius() {
        return SPEC.isLoaded() ? RECOILLESS_BLAST_RADIUS.get() : 3.2;
    }

    public static float recoillessBackblastDamage() {
        return (float) (SPEC.isLoaded() ? RECOILLESS_BACKBLAST_DAMAGE.get() : 14.0);
    }

    public static double recoillessBackblastRange() {
        return SPEC.isLoaded() ? RECOILLESS_BACKBLAST_RANGE.get() : 4.5;
    }

    public static float recoillessRate() {
        return (float) (SPEC.isLoaded() ? RECOILLESS_RATE.get() : 0.35);
    }

    public static double recoillessSpeed() {
        return SPEC.isLoaded() ? RECOILLESS_SPEED.get() : 4.0;
    }

    public static float recoillessArc() {
        return (float) (SPEC.isLoaded() ? RECOILLESS_ARC.get() : 50.0);
    }

    public static float recoillessUp() {
        return (float) (SPEC.isLoaded() ? RECOILLESS_UP.get() : 25.0);
    }

    public static float recoillessDown() {
        return (float) (SPEC.isLoaded() ? RECOILLESS_DOWN.get() : 15.0);
    }

    public static float recoillessRecoil() {
        return (float) (SPEC.isLoaded() ? RECOILLESS_RECOIL.get() : 1.5);
    }

    public static float recoillessNoise() {
        return (float) (SPEC.isLoaded() ? RECOILLESS_NOISE.get() : 110.0);
    }

    public static float springWarmth() {
        return (float) (SPEC.isLoaded() ? SPRING_WARMTH.get() : 50.0);
    }

    public static boolean reactorBlowsUp() {
        return !SPEC.isLoaded() || REACTOR_BLOWS_UP.get();
    }

    public static double reactorChance() {
        return SPEC.isLoaded() ? REACTOR_CHANCE.get() : 0.1;
    }

    public static boolean crossingRings() {
        return !SPEC.isLoaded() || CROSSING_RINGS.get();
    }

    public static double crossingChance() {
        return SPEC.isLoaded() ? CROSSING_CHANCE.get() : 0.33;
    }

    public static int crossingLeastRest() {
        return SPEC.isLoaded() ? CROSSING_LEAST_REST.get() : 10;
    }

    public static int crossingMostRest() {
        return SPEC.isLoaded() ? CROSSING_MOST_REST.get() : 20;
    }

    public static boolean fireBellStrikes() {
        return !SPEC.isLoaded() || FIRE_BELL_STRIKES.get();
    }

    public static double fireBellChance() {
        return SPEC.isLoaded() ? FIRE_BELL_CHANCE.get() : 0.05;
    }

    public static float fenceDamage() {
        return SPEC.isLoaded() ? FENCE_DAMAGE.get().floatValue() : 1;
    }

    public static int repellerRadius() {
        return SPEC.isLoaded() ? REPELLER_RADIUS.get() : 20;
    }

    public static int repellerSeconds() {
        return SPEC.isLoaded() ? REPELLER_SECONDS.get() : 30;
    }

    public static int repelledSeconds() {
        return SPEC.isLoaded() ? REPELLED_SECONDS.get() : 5;
    }

    public static int safehouseGeneratorDurability() {
        return SPEC.isLoaded() ? SAFEHOUSE_GENERATOR_DURABILITY.get() : 200;
    }
}
