package dev.apoc.facility;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server configuration for apoc-facility ({@code serverconfig/apoc_facility-server.toml}). */
public final class FacilityConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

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
        BUILDER.comment("Safehouses: the place round a safehouse generator that is on.").push("safehouse");
    }

    public static final ModConfigSpec.IntValue SAFEHOUSE_RADIUS = BUILDER
            .comment("How far a safehouse reaches round its generator, in blocks (measured flat, at any height).")
            .defineInRange("radius", 32, 1, 256);

    public static final ModConfigSpec.IntValue SAFEHOUSE_GENERATOR_DURABILITY = BUILDER
            .comment("How much damage from mobs a safehouse generator takes before it breaks and the safehouse falls.")
            .defineInRange("generatorDurability", 200, 1, 1_000_000);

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
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private FacilityConfig() {}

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

    public static int safehouseGeneratorDurability() {
        return SPEC.isLoaded() ? SAFEHOUSE_GENERATOR_DURABILITY.get() : 200;
    }
}
