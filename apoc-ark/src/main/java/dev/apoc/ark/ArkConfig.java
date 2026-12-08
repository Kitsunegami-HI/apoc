package dev.apoc.ark;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-ark's server config ({@code serverconfig/apoc_ark-server.toml}; a pack ships its copy in {@code defaultconfigs/}).
 * What the mod does on its own is on by default; the pack's stricter rules are off until the pack turns them on (design
 * doc, "core guardrails").
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.ConfigValue<List<? extends String>> ARK_DIMENSIONS = BUILDER
            .comment("Server: the dimensions that make up the ark. Nothing enters one without a travel permit.",
                    "The ark's own dimensions are not built yet; until they are, list a dimension here to try the gate.")
            .defineListAllowEmpty("arkDimensions", List.of(), () -> "minecraft:the_end", ArkConfig::isDimensionId);

    static {
        BUILDER.push("travelGate");
    }

    private static final ModConfigSpec.BooleanValue PERMIT_ONLY_TRAVEL = BUILDER
            .comment("Server, a pack rule: every change of dimension needs a travel permit, nether and end portals included.",
                    "Off (the default): only entering the ark does.")
            .define("permitOnly", false);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    /** What the guards go by: the config as loaded, or what a GameTest put in its place. */
    public record Rules(Set<ResourceKey<Level>> arkDimensions, boolean permitOnlyTravel) {
        public static final Rules DEFAULT = new Rules(Set.of(), false);

        public boolean isArk(ResourceKey<Level> dimension) {
            return arkDimensions.contains(dimension);
        }
    }

    private static volatile Rules loaded = Rules.DEFAULT;
    private static volatile @Nullable Rules override;

    private ArkConfig() {}

    public static Rules rules() {
        Rules o = override;
        return o != null ? o : loaded;
    }

    /** For GameTests: go by {@code rules} instead of the config until called again with null. */
    public static void override(@Nullable Rules rules) {
        override = rules;
    }

    @SubscribeEvent
    static void onLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == SPEC) reload();
    }

    @SubscribeEvent
    static void onReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == SPEC) reload();
    }

    @SubscribeEvent
    static void onUnload(ModConfigEvent.Unloading event) {
        if (event.getConfig().getSpec() == SPEC) loaded = Rules.DEFAULT;
    }

    private static void reload() {
        Set<ResourceKey<Level>> dimensions = ARK_DIMENSIONS.get().stream()
                .map(id -> ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id)))
                .collect(Collectors.toUnmodifiableSet());
        loaded = new Rules(dimensions, PERMIT_ONLY_TRAVEL.getAsBoolean());
    }

    private static boolean isDimensionId(Object o) {
        return o instanceof String s && ResourceLocation.tryParse(s) != null;
    }
}
