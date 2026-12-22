package dev.apoc.trade;

import dev.apoc.trade.insurance.Insurance;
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
        BUILDER.push("buyback");
    }

    private static final ModConfigSpec.DoubleValue RECOVER_HOURS = BUILDER
            .comment("Server: the real hours a group of things merchants buy takes from full to empty, its prices rising again.")
            .defineInRange("recoverHours", 24.0, 0.1, 10_000.0);
    private static final ModConfigSpec.DoubleValue LOWEST_PRICE = BUILDER
            .comment("Server: the share of its price a thing still fetches just before its group is full.")
            .defineInRange("lowestPrice", 0.4, 0.0, 1.0);
    private static final ModConfigSpec.IntValue URGENT = BUILDER
            .comment("Server: how many things merchants want urgently each day, and at how many times the price.")
            .defineInRange("urgent", 3, 0, 1000);
    private static final ModConfigSpec.DoubleValue URGENT_PRICE = BUILDER.defineInRange("urgentPrice", 1.5, 1.0, 100.0);

    static {
        BUILDER.pop();
        BUILDER.push("services");
    }

    private static final ModConfigSpec.DoubleValue REPAIR_SHARE = BUILDER
            .comment("Server: what mending a thing that is all worn out costs, as a share of what it is worth; what nobody knows the worth of,",
                    "for each point of durability (repairPoint). And by what share of that it gets dearer each time the same thing is mended.")
            .defineInRange("repairShare", 0.4, 0.0, 1000.0);
    private static final ModConfigSpec.DoubleValue REPAIR_POINT = BUILDER.defineInRange("repairPoint", 0.05, 0.0, 1_000_000.0);
    private static final ModConfigSpec.DoubleValue REPAIR_MORE = BUILDER.defineInRange("repairMore", 0.5, 0.0, 1_000_000.0);
    private static final ModConfigSpec.DoubleValue ANVIL_PRICE = BUILDER
            .comment("Server: what clearing a thing's anvil penalty costs for each level of it (1, 3, 7, 15, 31...).")
            .defineInRange("anvilPrice", 3.0, 0.0, 1_000_000.0);
    private static final ModConfigSpec.DoubleValue DISENCHANT_PRICE = BUILDER
            .comment("Server: what taking a thing's enchantments off into a book costs for each level of them.")
            .defineInRange("disenchantPrice", 10.0, 0.0, 1_000_000.0);
    private static final ModConfigSpec.DoubleValue UNCURSE_PRICE = BUILDER
            .comment("Server: what lifting a thing's curses costs for each.")
            .defineInRange("uncursePrice", 60.0, 0.0, 1_000_000.0);
    private static final ModConfigSpec.DoubleValue TREAT_POINT = BUILDER
            .comment("Server: what treatment (the wounds to the body mended at once, by the nun) costs: for each point of health the parts are",
                    "short of (treatPoint), each injury on them: bleeding, a fracture, a burn, pain (treatWound), each part at zero (treatDisabled),",
                    "and a lethal wound (treatLethal). Illnesses and what is inside the body are not treated.")
            .defineInRange("treatPoint", 3.0, 0.0, 1_000_000.0);
    private static final ModConfigSpec.DoubleValue TREAT_WOUND = BUILDER.defineInRange("treatWound", 15.0, 0.0, 1_000_000.0);
    private static final ModConfigSpec.DoubleValue TREAT_DISABLED = BUILDER.defineInRange("treatDisabled", 100.0, 0.0, 1_000_000.0);
    private static final ModConfigSpec.DoubleValue TREAT_LETHAL = BUILDER.defineInRange("treatLethal", 300.0, 0.0, 1_000_000.0);
    private static final ModConfigSpec.DoubleValue TREAT_ROUND = BUILDER
            .comment("Server: what bringing round one of his companions who is down or waiting to be rescued costs, on top of her treatment.")
            .defineInRange("treatRound", 500.0, 0.0, 1_000_000.0);
    private static final ModConfigSpec.DoubleValue TREAT_REDUCED = BUILDER
            .comment("Server: what treatment costs for each part whose max health surgery off a surgery bed lowered, given back whole.")
            .defineInRange("treatReduced", 100.0, 0.0, 1_000_000.0);

    static {
        BUILDER.pop();
        BUILDER.push("value");
    }

    private static final ModConfigSpec.DoubleValue STEP = BUILDER
            .comment("Server: how much more than what it is made of a crafted thing is worth, as a share of that.")
            .defineInRange("step", 0.05, 0.0, 100.0);
    private static final ModConfigSpec.DoubleValue WAGE = BUILDER
            .comment("Server: how much more than what it is made of a thing is worth that is cooked or brewed, for each ten seconds that takes.")
            .defineInRange("wage", 0.1, 0.0, 1_000_000.0);
    private static final ModConfigSpec.DoubleValue SHELF = BUILDER
            .comment("Server: what shelves ask, what merchants pay and what recyclers pay, as shares of what a thing is worth,",
                    "where the data gives no price of its own.")
            .defineInRange("shelf", 1.5, 0.0, 1000.0);
    private static final ModConfigSpec.DoubleValue BUYBACK = BUILDER.defineInRange("buyback", 0.5, 0.0, 1000.0);
    private static final ModConfigSpec.DoubleValue RECYCLER = BUILDER.defineInRange("recycler", 0.2, 0.0, 1000.0);

    static {
        BUILDER.pop();
        BUILDER.push("crafting");
    }

    private static final ModConfigSpec.BooleanValue GUNS_BY_BLUEPRINT = BUILDER
            .comment("Server: whether guns (the item tag apoc_trade:guns) cannot be made, but for those some unlock in the data packs has the recipe of.",
                    "With it on, TaCZ's benches go by unlocks too, as crafting tables always do.")
            .define("gunsByBlueprint", false);

    static {
        BUILDER.pop();
        BUILDER.push("revival");
    }

    private static final ModConfigSpec.ConfigValue<String> REVIVAL_FACTION = BUILDER
            .comment("Server: whose trust sets the revival fee (design doc: trade, the revival fee): a faction's id, the infirmary's people.")
            .define("faction", "apoc_trade:clinic", o -> o instanceof String s && ResourceLocation.tryParse(s) != null);
    private static final ModConfigSpec.ConfigValue<List<? extends Number>> REVIVAL_FEES = BUILDER
            .comment("Server: the revival fee at each level of that trust, from level 1 up; the last stands for every level past it.",
                    "Paid aboard for a companion who counted as dead (her owner pays, on his integrated screen). Empty: no fee.")
            .defineListAllowEmpty("fees", List.<Number>of(3000L, 2400L, 1800L, 1200L), () -> 0L, o -> o instanceof Number n && n.longValue() >= 0);
    private static final ModConfigSpec.BooleanValue REVIVAL_PLAYERS = BUILDER
            .comment("Server: whether players pay the revival fee too, when they die for good; what they have not got they owe.")
            .define("players", false);
    private static final ModConfigSpec.IntValue REVIVAL_FREE = BUILDER
            .comment("Server: how many of a player's deaths are free before that.")
            .defineInRange("freeDeaths", 3, 0, Integer.MAX_VALUE);
    private static final ModConfigSpec.DoubleValue DEBT_SHARE = BUILDER
            .comment("Server: the share of everything a player is paid that goes to what he owes, until he owes nothing.")
            .defineInRange("debtShare", 0.5, 0.0, 1.0);

    static {
        BUILDER.pop();
        BUILDER.push("insurance");
    }

    private static final ModConfigSpec.DoubleValue PREMIUM = BUILDER
            .comment("Server: insurance, at the merchants who do it (\"insure\" among their services): what insuring a thing costs, as a share of what it is worth.",
                    "It holds until the player extracts or dies. Insured things still on his corpse when that is gone may come back.")
            .defineInRange("premium", 0.1, 0.0, 1000.0);
    private static final ModConfigSpec.ConfigValue<List<? extends Integer>> INSURED_MOST = BUILDER
            .comment("Server: how many things a player can have insured at once, and how likely each comes back (0 to 1), at each level of the",
                    "merchant's faction's trust from level 1 up; the last stands for every level past it.")
            .defineListAllowEmpty("most", List.of(3, 5, 8, 12), () -> 0, o -> o instanceof Integer n && n >= 0);
    private static final ModConfigSpec.ConfigValue<List<? extends Number>> INSURED_CHANCES = BUILDER
            .defineListAllowEmpty("chances", List.<Number>of(0.5, 0.6, 0.7, 0.8), () -> 0.0, o -> o instanceof Number n && n.doubleValue() >= 0 && n.doubleValue() <= 1);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    /** {@code [revival] faction}: whose trust sets the revival fee; null for one that is not an id. */
    public static @Nullable ResourceLocation revivalFaction() {
        return ResourceLocation.tryParse(SPEC.isLoaded() ? REVIVAL_FACTION.get() : REVIVAL_FACTION.getDefault());
    }

    /** {@code [revival] fees}: the revival fee at each level of trust from 1 up. */
    public static List<Long> revivalFees() {
        return (SPEC.isLoaded() ? REVIVAL_FEES.get() : REVIVAL_FEES.getDefault()).stream().map(Number::longValue).toList();
    }

    /** {@code [revival] players}: whether players pay the fee for themselves. */
    public static boolean revivalPlayers() {
        return SPEC.isLoaded() ? REVIVAL_PLAYERS.get() : REVIVAL_PLAYERS.getDefault();
    }

    /** {@code [revival] freeDeaths}: how many of a player's deaths are free first. */
    public static int revivalFree() {
        return SPEC.isLoaded() ? REVIVAL_FREE.get() : REVIVAL_FREE.getDefault();
    }

    /** {@code [revival] debtShare}: how much of what a player is paid goes to what he owes. */
    public static double debtShare() {
        return SPEC.isLoaded() ? DEBT_SHARE.get() : DEBT_SHARE.getDefault();
    }

    /** {@code [insurance]}. */
    public static Insurance.Terms insurance() {
        boolean loaded = SPEC.isLoaded();
        return new Insurance.Terms(loaded ? PREMIUM.get() : PREMIUM.getDefault(), List.copyOf(loaded ? INSURED_MOST.get() : INSURED_MOST.getDefault()),
                (loaded ? INSURED_CHANCES.get() : INSURED_CHANCES.getDefault()).stream().map(Number::doubleValue).toList());
    }

    /** What apoc-trade goes by: the config as loaded, or what a GameTest put in its place. */
    public record Rules(Set<ResourceKey<Level>> accountDimensions, long recyclerDailyCap, MarketRules market, ServiceRules services, ValueRules values,
                        boolean gunsByBlueprint) {
        public static final Rules DEFAULT = new Rules(Set.of(), 500L, new MarketRules(24, 0.4, 3, 1.5), new ServiceRules(0.4, 0.05, 0.5, 3, 10, 60, 3, 15, 100, 300, 500, 100), new ValueRules(0.05, 0.1, 1.5, 0.5, 0.2), false);

        /** Whether a player standing in {@code dimension} can spend from their account. */
        public boolean accountUsableIn(ResourceKey<Level> dimension) {
            return accountDimensions.isEmpty() || accountDimensions.contains(dimension);
        }

        public Rules withAccountDimensions(Set<ResourceKey<Level>> dimensions) {
            return new Rules(Set.copyOf(dimensions), recyclerDailyCap, market, services, values, gunsByBlueprint);
        }

        public Rules withRecyclerDailyCap(long cap) {
            return new Rules(accountDimensions, cap, market, services, values, gunsByBlueprint);
        }

        public Rules withMarket(MarketRules market) {
            return new Rules(accountDimensions, recyclerDailyCap, market, services, values, gunsByBlueprint);
        }

        public Rules withGunsByBlueprint() {
            return new Rules(accountDimensions, recyclerDailyCap, market, services, values, true);
        }
    }

    /** How what merchants buy is priced: see the config's {@code [buyback]}. */
    public record MarketRules(double recoverHours, double lowest, int urgent, double urgentPrice) {}

    /** What services cost: see the config's {@code [services]}. */
    public record ServiceRules(double repairShare, double repairPoint, double repairMore, double anvil, double disenchant, double uncurse,
                               double treatPoint, double treatWound, double treatDisabled, double treatLethal, double treatRound,
                               double treatReduced) {}

    /** How what things are made of makes their value, and that their prices: see the config's {@code [value]}. */
    public record ValueRules(double step, double wage, double shelf, double buyback, double recycler) {}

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
        loaded = new Rules(dimensions, RECYCLER_DAILY_CAP.getAsLong(),
                new MarketRules(RECOVER_HOURS.get(), LOWEST_PRICE.get(), URGENT.get(), URGENT_PRICE.get()),
                new ServiceRules(REPAIR_SHARE.get(), REPAIR_POINT.get(), REPAIR_MORE.get(), ANVIL_PRICE.get(), DISENCHANT_PRICE.get(), UNCURSE_PRICE.get(),
                        TREAT_POINT.get(), TREAT_WOUND.get(), TREAT_DISABLED.get(), TREAT_LETHAL.get(), TREAT_ROUND.get(), TREAT_REDUCED.get()),
                new ValueRules(STEP.get(), WAGE.get(), SHELF.get(), BUYBACK.get(), RECYCLER.get()), GUNS_BY_BLUEPRINT.get());
    }

    private static boolean isDimensionId(Object o) {
        return o instanceof String s && ResourceLocation.tryParse(s) != null;
    }
}
