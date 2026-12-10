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

    public static int safehouseGeneratorDurability() {
        return SPEC.isLoaded() ? SAFEHOUSE_GENERATOR_DURABILITY.get() : 200;
    }
}
