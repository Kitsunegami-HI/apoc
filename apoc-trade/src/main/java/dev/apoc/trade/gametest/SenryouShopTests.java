package dev.apoc.trade.gametest;

import dev.apoc.lib.data.Costs;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.buyback.Buyback;
import dev.apoc.trade.buyback.BuybackView;
import dev.apoc.trade.buyback.Market;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.merchant.MerchantProfile;
import dev.apoc.trade.recycler.Recycling;
import dev.apoc.trade.senryou.SenryouShop;
import dev.apoc.trade.shelf.Restock;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfTrade;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.trust.Faction;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.trust.TrustCondition;
import dev.apoc.trade.wallet.Accounts;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 千両屋's shop (design doc: the trader 千两, the ark's stall): her four tiers are her faction's trust, which only what is
 * spent at her shop earns; each line asks what its goods are worth times its own multiplier; her stock goes with the stall
 * and not with time; her rare lines are there at some restocks only, by lot; she buys at the scavengers' prices, in their
 * market; her prices are in money, which the account pays only where the pack lets it. Her shelf is mostly other mods'
 * goods, so most tests sell her GameTest shelf ({@code apoc_trade:gametest/senryou}: iron, gold, emerald and diamond for
 * tiers 1 to 4, and a rare emerald) in its place; those that read the shelf in the jar look at the two lines of it that
 * need no other mod. Each test does all it does within one tick, so the shelf, clock, lots and rules it puts in place for
 * itself are back as they were before any other test runs.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class SenryouShopTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation SHELF = ApocTrade.id("senryou");
    private static final ResourceLocation TEST_SHELF = ApocTrade.id("gametest/senryou");
    private static final ResourceLocation FACTION = ApocTrade.id("senryou");
    private static final ResourceLocation SCAVENGERS = ApocTrade.id("scavengers");
    private static final long DAY = 24 * 3_600_000L;

    private SenryouShopTests() {}

    /** Runs {@code test} for a new player with money, her GameTest shelf in place of hers, and the clock stopped. */
    private static void shopping(GameTestHelper h, Consumer<ServerPlayer> test) {
        ServerPlayer player = TestPlayers.join(h);
        Shelf.LOADER.replace(SHELF, Shelf.LOADER.get(TEST_SHELF).orElseThrow());
        long now = 200L * 365 * DAY;
        TradeClock.override(() -> now);
        try {
            Wallet.get().deposit(player.getUUID(), 100_000, ApocTrade.id("gametest"));
            test.accept(player);
        } finally {
            TradeClock.override(null);
            Shelf.LOADER.replace(SHELF, null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Her shop, as apoc-companion opens it when the player asks her to trade, where she keeps shop at {@code post}. */
    private static ShelfMenu fromHer(ServerPlayer player, BlockPos post) {
        if (!SenryouShop.open(player, Component.literal("Senryō"), post, p -> true)) throw new AssertionError("her shop did not open");
        if (!(player.containerMenu instanceof ShelfMenu menu)) throw new AssertionError("not a shelf: " + player.containerMenu);
        return menu;
    }

    private static ShelfView.OfferView offer(ShelfMenu menu, String key) {
        return menu.view().offers().stream().filter(o -> o.key().equals(key)).findFirst()
                .orElseThrow(() -> new AssertionError("no " + key + " in " + menu.view().offers()));
    }

    private static ShelfTrade.Outcome buy(ShelfMenu menu, String key, int count) {
        return menu.buy(menu.generation(), key, count).outcome();
    }

    private static long balance(ServerPlayer player) {
        return Accounts.get(player.server).total(player.getUUID());
    }

    /**
     * Her tiers are her trust: three steps of it for tiers 2, 3 and 4, earned by spending; a line of a tier she does not
     * trust the player to yet is shown greyed with the level it takes, and does not sell; at each step one more tier
     * sells. Her shop takes on no commissions (her faction has none of its own), not even the day's orders.
     */
    @GameTest(template = EMPTY)
    public static void herTiersAreHerTrust(GameTestHelper h) {
        shopping(h, player -> {
            Faction faction = Faction.LOADER.get(FACTION).orElseThrow(() -> new AssertionError("no faction " + FACTION));
            h.assertTrue(faction.trust().size() == 3 && faction.spendingOnly(), "her trust is not four tiers earned by spending: " + faction);
            ShelfMenu menu = fromHer(player, BlockPos.containing(h.absoluteVec(new Vec3(1, 1, 1))));
            h.assertTrue(menu.view().trust().isPresent(), "her shop does not say how far she trusts the player");
            String[] tiers = {"iron", "gold", "emerald", "diamond"};
            for (int level = 1; level <= 4; level++) {
                if (level > 1) {
                    Trust.get(player.server).add(player.getUUID(), FACTION, faction.trust().get(level - 2) - Trust.get(player.server).traded(player.getUUID(), FACTION));
                    menu.refresh();
                }
                h.assertTrue(Trust.level(player, FACTION) == level, "not level " + level + ": " + Trust.level(player, FACTION));
                for (int tier = 1; tier <= 4; tier++) {
                    ShelfView.OfferView o = offer(menu, tiers[tier - 1]);
                    if (tier <= level) {
                        h.assertTrue(o.status() == ShelfView.Status.OK, "at level " + level + ", tier " + tier + " does not sell: " + o);
                    } else {
                        h.assertTrue(o.status() == ShelfView.Status.LOCKED && o.reason().equals(Optional.of(new TrustCondition(FACTION, tier).wanting())),
                                "at level " + level + ", tier " + tier + " is not greyed with what it takes: " + o);
                    }
                }
                if (level < 4) h.assertTrue(buy(menu, tiers[level], 1) == ShelfTrade.Outcome.LOCKED, "tier " + (level + 1) + " sold at level " + level);
            }
            h.assertTrue(buy(menu, "diamond", 1) == ShelfTrade.Outcome.BOUGHT, "at level 4 the diamond did not sell");

            h.assertTrue(!menu.view().takesCommissions() && menu.view().commissions().isEmpty(), "her shop takes commissions");
            ResourceLocation order = CommissionTests.orders(player).getFirst();
            menu.commission(order, false);
            h.assertTrue(!Commissions.accepted(player, order), "a day's order was taken on at her shop");
        });
    }

    /**
     * What spending at her shop earns her trust, all of it; what she pays for what the player sells her earns none (her
     * faction trusts spending only), as it would a faction merchant's.
     */
    @GameTest(template = EMPTY)
    public static void spendingEarnsHerTrustSellingDoesNot(GameTestHelper h) {
        shopping(h, player -> {
            Market.get(player.server).clear();
            ShelfMenu menu = fromHer(player, BlockPos.containing(h.absoluteVec(new Vec3(1, 1, 1))));
            h.assertTrue(buy(menu, "iron", 2) == ShelfTrade.Outcome.BOUGHT, "the iron did not sell");
            Trust trust = Trust.get(player.server);
            h.assertTrue(trust.traded(player.getUUID(), FACTION) == 54, "2 x 27 spent is 54 of her trust, not " + trust.traded(player.getUUID(), FACTION));
            player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 2));
            menu.refresh();
            long quote = menu.view().buyback().orElseThrow().sale(List.of(0), s -> player.getInventory().getItem(s).getCount()).money();
            long before = balance(player);
            Recycling.Result sold = menu.sell(List.of(0), quote);
            h.assertTrue(sold.outcome() == Recycling.Outcome.SOLD && quote > 0 && balance(player) == before + quote, "the diamonds did not sell: " + sold);
            h.assertTrue(trust.traded(player.getUUID(), FACTION) == 54, "selling to her earned her trust: " + trust.traded(player.getUUID(), FACTION));
        });
    }

    /**
     * A line without a price asks what its goods are worth times its multiplier, rounded up (3 iron at 4, times 2.2: 27);
     * without one, times the shelves' 1.5 (6); with a price, that price, whatever its multiplier. Her shelf in the jar asks
     * the same way: research notes, worth 40, at 2.5 are 100; a blueprint fragment, worth 120, at 3 is 360.
     */
    @GameTest(template = EMPTY)
    public static void herLinesAskWorthTimesTheirMultiplier(GameTestHelper h) {
        Shelf shipped = Shelf.LOADER.get(SHELF).orElseThrow(() -> new AssertionError("her shelf did not load"));
        h.assertTrue(money(shipped, "research_notes") == 100 && money(shipped, "blueprint_fragment") == 360,
                "her notes and fragment ask " + money(shipped, "research_notes") + " and " + money(shipped, "blueprint_fragment"));
        h.assertTrue(shipped.offers().get(shipped.indexOf("research_notes")).condition().equals(Optional.of(new TrustCondition(FACTION, 2)))
                && shipped.offers().get(shipped.indexOf("blueprint_fragment")).condition().equals(Optional.of(new TrustCondition(FACTION, 3))),
                "her notes are not tier 2 or her fragment tier 3");
        shopping(h, player -> {
            ShelfMenu menu = fromHer(player, BlockPos.containing(h.absoluteVec(new Vec3(1, 1, 1))));
            long[] asked = {offer(menu, "iron").moneyPrice(), offer(menu, "plain_iron").moneyPrice(), offer(menu, "priced").moneyPrice(),
                    offer(menu, "gold").moneyPrice(), offer(menu, "emerald").moneyPrice(), offer(menu, "diamond").moneyPrice()};
            h.assertTrue(java.util.Arrays.equals(asked, new long[] {27, 6, 5, 11, 25, 75}), "the lines ask " + java.util.Arrays.toString(asked));
            long before = balance(player);
            h.assertTrue(buy(menu, "iron", 1) == ShelfTrade.Outcome.BOUGHT && balance(player) == before - 27, "27 was not what 3 iron cost");
        });
    }

    private static long money(Shelf shelf, String key) {
        int index = shelf.indexOf(key);
        if (index < 0) throw new AssertionError("no " + key + " on her shelf");
        return shelf.offers().get(index).price().stream().mapToLong(c -> c instanceof Costs.Money m ? m.amount() : 0).sum();
    }

    /**
     * She buys what the scavengers buy, at what they pay, in their market: the same quote as theirs, paid as quoted, and
     * what she took fills the scavengers' group, so their price falls with it.
     */
    @GameTest(template = EMPTY)
    public static void sheBuysAtTheScavengersPrices(GameTestHelper h) {
        h.assertTrue(MerchantProfile.LOADER.get(SenryouShop.PROFILE).flatMap(MerchantProfile::buyback).equals(Optional.of(SCAVENGERS)),
                "she does not buy by the scavengers' list");
        shopping(h, player -> {
            Market.get(player.server).clear();
            player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 3));
            ShelfMenu menu = fromHer(player, BlockPos.containing(h.absoluteVec(new Vec3(1, 1, 1))));
            BuybackView hers = menu.view().buyback().orElseThrow(() -> new AssertionError("she buys nothing"));
            BuybackView theirs = Buyback.view(player, SCAVENGERS).orElseThrow();
            long herQuote = hers.sale(List.of(0), s -> 3).money(), theirQuote = theirs.sale(List.of(0), s -> 3).money();
            h.assertTrue(herQuote > 0 && herQuote == theirQuote, "she quotes " + herQuote + " for three diamonds, the scavengers " + theirQuote);
            long before = balance(player);
            h.assertTrue(menu.sell(List.of(0), herQuote).outcome() == Recycling.Outcome.SOLD && balance(player) == before + herQuote,
                    "the diamonds did not sell for " + herQuote);
            int filled = Buyback.view(player, SCAVENGERS).orElseThrow().groups().stream().mapToInt(BuybackView.Group::fill).sum();
            h.assertTrue(filled > 0, "what she bought did not fill the scavengers' market");
            player.getInventory().setItem(1, new ItemStack(Items.DIAMOND, 3));
            long after = Buyback.view(player, SCAVENGERS).orElseThrow().sale(List.of(1), s -> 3).money();
            h.assertTrue(after < theirQuote, "the scavengers still pay " + after + " after she bought: " + theirQuote + " before");
        });
    }

    /**
     * Her stock goes with the stall: bought up to a line's limit, it stays sold out however long passes (the shop says it
     * restocks when the stall moves); she keeping shop at another place (the stall moved on), it is full again, and so it
     * is back at the first.
     */
    @GameTest(template = EMPTY)
    public static void herStockGoesWithTheStall(GameTestHelper h) {
        BlockPos here = h.absolutePos(new BlockPos(1, 1, 1)), there = here.offset(300, 0, -200);
        shopping(h, player -> {
            ShelfMenu menu = fromHer(player, here);
            h.assertTrue(menu.view().restockAt() == Restock.NOT_TIMED, "her shop restocks with time: " + menu.view().restockAt());
            h.assertTrue(buy(menu, "iron", 2) == ShelfTrade.Outcome.BOUGHT && buy(menu, "iron", 1) == ShelfTrade.Outcome.SOLD_OUT,
                    "two of the iron, then no more");
            long later = TradeClock.millis() + 3 * DAY;
            TradeClock.override(() -> later);
            menu = fromHer(player, here);
            h.assertTrue(offer(menu, "iron").left() == 0 && buy(menu, "iron", 1) == ShelfTrade.Outcome.SOLD_OUT, "three days on, the iron restocked");
            menu = fromHer(player, there);
            h.assertTrue(offer(menu, "iron").left() == 2 && buy(menu, "iron", 1) == ShelfTrade.Outcome.BOUGHT,
                    "the stall moved on, yet the iron is " + offer(menu, "iron").left());
            h.assertTrue(offer(fromHer(player, here), "iron").left() == 2, "back where it stood, the stall is not stocked afresh");
        });
    }

    /**
     * A rare line is there at a restock only if its lot falls under its chance: not there, it is not shown and does not
     * sell; there, it sells up to its limit of one. Drawn by the shelf, the line and the restock, the lot is the same each
     * time it is asked, and over many restocks the line is there about as often as its chance says (one in ten).
     */
    @GameTest(template = EMPTY)
    public static void rareLinesAreThereByLot(GameTestHelper h) {
        BlockPos post = h.absolutePos(new BlockPos(1, 1, 1));
        shopping(h, player -> {
            try {
                Shelf.drawLots((shelf, key, period) -> 0.5);
                ShelfMenu menu = fromHer(player, post);
                h.assertTrue(menu.view().offers().stream().noneMatch(o -> o.key().equals("rare")), "the rare line is there on a lot of 0.5");
                h.assertTrue(buy(menu, "rare", 1) == ShelfTrade.Outcome.NO_SUCH_OFFER, "the rare line sold on a lot of 0.5");
                Shelf.drawLots((shelf, key, period) -> 0.05);
                menu = fromHer(player, post);
                h.assertTrue(offer(menu, "rare").limit() == 1 && offer(menu, "rare").status() == ShelfView.Status.OK, "on a lot of 0.05 the rare line is " + offer(menu, "rare"));
                long before = balance(player);
                h.assertTrue(buy(menu, "rare", 1) == ShelfTrade.Outcome.BOUGHT && balance(player) == before - 20, "the rare emerald did not sell for 20");
                h.assertTrue(buy(menu, "rare", 1) == ShelfTrade.Outcome.SOLD_OUT, "a second rare emerald sold");
            } finally {
                Shelf.drawLots(null);
            }
            Shelf shelf = Shelf.LOADER.get(SHELF).orElseThrow();
            int rare = shelf.indexOf("rare"), there = 0, stalls = 4000;
            for (int n = 0; n < stalls; n++) {
                long period = Restock.stall(GlobalPos.of(h.getLevel().dimension(), post.offset(n * 37, 0, -n * 11))).period(shelf);
                boolean stocked = shelf.stocked(SHELF, rare, period);
                h.assertTrue(stocked == shelf.stocked(SHELF, rare, period), "the lot for one restock changed");
                if (stocked) there++;
            }
            h.assertTrue(there > stalls * 0.07 && there < stalls * 0.13, "the rare line was there at " + there + " of " + stalls + " restocks");
        });
    }

    /**
     * Her prices are in money, which the account pays only where the pack lets it ({@code [account] usableIn}): elsewhere
     * a line cannot be had there, says so, and buying it takes nothing; where it may, it sells.
     */
    @GameTest(template = EMPTY)
    public static void herPricesArePaidOnlyWhereTheAccountWorks(GameTestHelper h) {
        shopping(h, player -> {
            try {
                TradeConfig.override(TradeConfig.Rules.DEFAULT.withAccountDimensions(Set.of(Level.NETHER)));
                ShelfMenu menu = fromHer(player, BlockPos.containing(h.absoluteVec(new Vec3(1, 1, 1))));
                ShelfView.OfferView iron = offer(menu, "iron");
                h.assertTrue(iron.status() == ShelfView.Status.UNAVAILABLE && iron.reason().equals(Optional.of(Component.translatable("apoc_trade.shelf.account_elsewhere"))),
                        "away from the ark, the iron is " + iron);
                long before = balance(player);
                h.assertTrue(buy(menu, "iron", 1) != ShelfTrade.Outcome.BOUGHT && balance(player) == before
                        && player.getInventory().countItem(Items.IRON_INGOT) == 0, "the account paid away from the ark");
                TradeConfig.override(TradeConfig.Rules.DEFAULT.withAccountDimensions(Set.of(Level.NETHER, h.getLevel().dimension())));
                menu.refresh();
                h.assertTrue(buy(menu, "iron", 1) == ShelfTrade.Outcome.BOUGHT && balance(player) == before - 27, "where the account works, the iron did not sell");
            } finally {
                TradeConfig.override(null);
            }
        });
    }
}
