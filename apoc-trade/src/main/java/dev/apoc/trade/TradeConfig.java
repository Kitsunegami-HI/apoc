package dev.apoc.trade;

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
 * apoc-trade's server config ({@code serverconfig/apoc_trade-server.toml}; a pack ships its copy in
 * {@code defaultconfigs/}). The defaults suit a plain survival world; the pack's rules (money only aboard the ark) are
 * off until the pack turns them on.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class TradeConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.push("account");
    }

    private static final ModConfigSpec.ConfigValue<List<? extends String>> ACCOUNT_DIMENSIONS = BUILDER
            .comment("Server: the dimensions where players can spend from their account: shelves, services, any price in money.",
                    "Empty (the default): everywhere. A pack that keeps money aboard the ark lists the ark's dimensions here.",
                    "Elsewhere a price in money cannot be paid, and other mods read the player's balance as 0.",
                    "Money still comes in anywhere, and what is paid into or out of an offline player's account is not tied to a place.")
            .defineListAllowEmpty("usableIn", List.of(), () -> "minecraft:overworld", TradeConfig::isDimensionId);

    static {
        BUILDER.pop();
        BUILDER.push("recycler");
    }

    private static final ModConfigSpec.LongValue RECYCLER_DAILY_CAP = BUILDER
            .comment("Server: the most money one player gets from recyclers in a day, all recyclers together.",
                    "A day is a calendar day in the server's time zone. 0: recyclers buy nothing.")
            .defineInRange("dailyCap", 500L, 0L, Long.MAX_VALUE);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    /** What apoc-trade goes by: the config as loaded, or what a GameTest put in its place. */
    public record Rules(Set<ResourceKey<Level>> accountDimensions, long recyclerDailyCap) {
        public static final Rules DEFAULT = new Rules(Set.of(), 500L);

        /** Whether a player standing in {@code dimension} can spend from their account. */
        public boolean accountUsableIn(ResourceKey<Level> dimension) {
            return accountDimensions.isEmpty() || accountDimensions.contains(dimension);
        }

        public Rules withAccountDimensions(Set<ResourceKey<Level>> dimensions) {
            return new Rules(Set.copyOf(dimensions), recyclerDailyCap);
        }

        public Rules withRecyclerDailyCap(long cap) {
            return new Rules(accountDimensions, cap);
        }
    }

    private static volatile Rules loaded = Rules.DEFAULT;
    private static volatile @Nullable Rules override;

    private TradeConfig() {}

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
        Set<ResourceKey<Level>> dimensions = ACCOUNT_DIMENSIONS.get().stream()
                .map(id -> ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id)))
                .collect(Collectors.toUnmodifiableSet());
        loaded = new Rules(dimensions, RECYCLER_DAILY_CAP.getAsLong());
    }

    private static boolean isDimensionId(Object o) {
        return o instanceof String s && ResourceLocation.tryParse(s) != null;
    }
}
