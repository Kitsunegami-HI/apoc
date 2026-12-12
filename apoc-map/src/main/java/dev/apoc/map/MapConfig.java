package dev.apoc.map;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/** apoc-map's server config ({@code serverconfig/apoc_map-server.toml}). */
public final class MapConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static final ModConfigSpec.ConfigValue<List<? extends String>> DIMENSIONS = BUILDER
            .comment("The dimensions whose surface is summarised (heights and map colours) for maps and distant views.",
                    "Players can ask for the summary of these dimensions only. Mods using apoc-map may add theirs in code.")
            .defineListAllowEmpty("dimensions", List.of("minecraft:overworld"), () -> "minecraft:overworld",
                    o -> o instanceof String s && ResourceLocation.tryParse(s) != null);

    static final ModConfigSpec.BooleanValue PASSIVE = BUILDER
            .comment("Survey chunks of those dimensions as they finish loading and whenever they are saved, so the summary",
                    "follows what exists (pre-generation fills it in) and how it changes. Chunks are never generated for it.")
            .define("passive", true);

    static final ModConfigSpec.IntValue SURVEY_BUDGET_MICROS = BUILDER
            .comment("Main-thread time the survey may take per server tick, in microseconds. Loaded chunks are read within it;",
                    "chunks that are only on disk are read and decoded on a background thread.")
            .defineInRange("surveyBudgetMicros", 2000, 100, 50_000);

    static final ModConfigSpec.IntValue SEND_BUDGET_KB = BUILDER
            .comment("Terrain summary sent to one player per server tick, in kilobytes (one finest shard is about 10-30 KB).")
            .defineInRange("sendBudgetKilobytes", 32, 1, 1024);

    static final ModConfigSpec.IntValue ESTIMATE_BUDGET_MICROS = BUILDER
            .comment("Time per server tick (50 ms), in microseconds, that one background thread may spend estimating the terrain of",
                    "land nobody has surveyed from the world generator's noise (no chunk is made), so the terrain seen far below the",
                    "ark goes on to the horizon. 25000 is half a core. 0: no estimates, only surveyed terrain is drawn.")
            .defineInRange("estimateBudgetMicros", 25_000, 0, 50_000);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private MapConfig() {}

    /** The config's dimensions (ids), the default list until a world's config has loaded. */
    public static List<? extends String> dimensions() {
        return SPEC.isLoaded() ? DIMENSIONS.get() : DIMENSIONS.getDefault();
    }

    static boolean passive() {
        return SPEC.isLoaded() ? PASSIVE.getAsBoolean() : PASSIVE.getDefault();
    }

    static long surveyBudgetNanos() {
        return 1000L * (SPEC.isLoaded() ? SURVEY_BUDGET_MICROS.getAsInt() : SURVEY_BUDGET_MICROS.getDefault());
    }

    static long estimateBudgetNanos() {
        return 1000L * (SPEC.isLoaded() ? ESTIMATE_BUDGET_MICROS.getAsInt() : ESTIMATE_BUDGET_MICROS.getDefault());
    }

    static int sendBudgetBytes() {
        return 1024 * (SPEC.isLoaded() ? SEND_BUDGET_KB.getAsInt() : SEND_BUDGET_KB.getDefault());
    }
}
