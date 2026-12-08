package dev.apoc.raid;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/** apoc-raid's server config ({@code serverconfig/apoc_raid-server.toml}). */
public final class RaidConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.comment("The spawn gate: every mob let into a level is marked with where it came from (apoc:spawn_origin).",
                "The counts are kept in the lib's violation log under apoc_raid:spawn_gate/admitted/<origin>/<mod>;",
                "turn on violationLog in apoc-server.toml to log each one.").push("spawnGate");
    }

    static final ModConfigSpec.ConfigValue<List<? extends String>> EXCLUSIVE_DIMENSIONS = BUILDER
            .comment("Pack rule: dimensions where the director alone spawns monsters (such as \"minecraft:overworld\").",
                    "There the gate would turn away vanilla natural spawns, patrols, raids and structure mobs, and charge summons and",
                    "conversions to the monster they came from. Not enforced yet: this version only marks and records. Empty = off.")
            .defineListAllowEmpty("exclusiveDimensions", List.of(), () -> "minecraft:overworld",
                    o -> o instanceof String s && ResourceLocation.tryParse(s) != null);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private RaidConfig() {}

    /** The dimensions the pack rule names; empty until the config has loaded. */
    public static List<? extends String> exclusiveDimensions() {
        return SPEC.isLoaded() ? EXCLUSIVE_DIMENSIONS.get() : List.of();
    }
}
