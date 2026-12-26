package dev.apoc.trade.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Costs;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.data.Rewards;
import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.event.SurgeEvent;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.shelf.ShelfLedger;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfTrade;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.value.DisasterPrices;
import dev.apoc.trade.value.DisastersOn;
import dev.apoc.trade.wallet.TradeRewards;
import dev.apoc.ui.Skins;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Shelves: offers from data, limits per restock, conditions, the screen, and that a purchase pays and gives or does
 * neither. The shelf used is {@code data/apoc_trade/apoc_trade/shelf/gametest/rations.json}; its offers are, in order,
 * bread (20 money or an emerald, 2 per hour), a kit (50 money and 2 iron ingots), a buy-back (8 rotten flesh for 4
 * money, 3 per hour) and a diamond only for players who have mined one. A fifth offer pays money with no limit and is
 * left out when the shelf loads.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class ShelfTests {
    private static final String EMPTY = "gametest/empty";
    static final ResourceLocation RATIONS = ApocTrade.id("gametest/rations");
    /** A shelf with a {@code style}: {@code data/apoc_trade/apoc_trade/shelf/gametest/arcane_stall.json}. */
    static final ResourceLocation ARCANE_STALL = ApocTrade.id("gametest/arcane_stall");
    private static final ResourceLocation REASON = ApocTrade.id("gametest");
    private static final int BREAD = 0;
    private static final int KIT = 1;
    private static final int BUYBACK = 2;
    private static final int SECRET = 3;
    private static final int LOCKED = 4;

    private static Shelf rations() {
        return Shelf.LOADER.get(RATIONS).orElseThrow(() -> new IllegalStateException("the GameTest shelf " + RATIONS + " did not load"));
    }

    private static long balance(ServerPlayer player) {
        return Wallet.get().balance(player.getUUID());
    }

    @GameTest(template = EMPTY)
    public static void shelfLoadsFromData(GameTestHelper h) {
        Shelf shelf = rations();
        h.assertTrue(shelf.offers().size() == 5, "expected 5 offers, have " + shelf.offers().size());
        h.assertTrue(shelf.offers().get(BREAD).category().equals(Optional.of("food")), "the bread is filed under food");
        h.assertTrue(shelf.offers().get(SECRET).category().isEmpty(), "an offer without a category has none");
        h.assertTrue(shelf.offers().get(LOCKED).lockedText().map(t -> t.getString().equals("Mine a diamond first")).orElse(false),
                "the locked offer says why");
        h.assertTrue(shelf.restockMinutes() == 60, "the shelf restocks hourly");
        h.assertTrue(shelf.key(BREAD).equals("bread"), "offers keep their id as key");
        h.assertTrue(shelf.offers().get(BREAD).iconStack().is(Items.BREAD), "the icon defaults to the reward's item");
        h.assertTrue(shelf.offers().get(KIT).iconStack().is(Items.IRON_SWORD), "the icon defaults to the first item inside apoc:all");
        h.assertTrue(shelf.offers().get(BUYBACK).iconStack().is(Items.ROTTEN_FLESH), "an icon written in the data wins");
        h.assertTrue(shelf.indexOf("free_money") < 0, "an offer paying money without a limit should be left out");
        h.succeed();
    }

    /** Offers whose reward pays money must have a limit; the others keep their place in the file as key. */
    @GameTest(template = EMPTY)
    public static void moneyRewardNeedsLimit(GameTestHelper h) {
        Reward money = new TradeRewards.Money(5, REASON);
        Reward nested = new Rewards.All(List.of(new Rewards.Give(new ItemStack(Items.STICK)), money));
        Shelf.Offer unlimited = offer(Optional.empty(), List.of(), nested, Optional.empty());
        Shelf.Offer limited = offer(Optional.empty(), List.of(), money, Optional.of(2));
        Shelf.Offer items = offer(Optional.empty(), List.of(), new Rewards.Give(new ItemStack(Items.STICK)), Optional.empty());
        Shelf shelf = Shelf.checked(ApocTrade.id("gametest/money"), new Shelf(Optional.empty(), 60, List.of(unlimited, limited, items)))
                .orElseThrow(() -> new IllegalStateException("two good offers should keep the shelf"));
        h.assertTrue(shelf.offers().size() == 2, "the unlimited money offer should be left out, have " + shelf.offers().size());
        h.assertTrue(shelf.indexOf("#0") < 0 && shelf.indexOf("#1") == 0 && shelf.indexOf("#2") == 1,
                "the kept offers should keep their place in the file as key");
        h.assertTrue(Shelf.checked(ApocTrade.id("gametest/money"), new Shelf(Optional.empty(), 60, List.of(unlimited))).isEmpty(),
                "a shelf with no offer left should be left out");
        h.succeed();
    }

    /** Without a price, half as much again as the goods are worth. Free is only what says so; what nobody knows the worth of is not to be had. */
    @GameTest(template = EMPTY)
    public static void pricesComeFromTheGoods(GameTestHelper h) {
        h.assertTrue(give(h, "", "minecraft:iron_ingot", 3).price().equals(List.of(new Costs.Money(18))), "three ingots at 4: " + give(h, "", "minecraft:iron_ingot", 3).price());
        h.assertTrue(give(h, "", "minecraft:bread", 1).price().equals(List.of(new Costs.Money(2))), "rounded up, bread at 1.26: " + give(h, "", "minecraft:bread", 1).price());
        h.assertTrue(give(h, "\"price\": [],", "minecraft:iron_ingot", 3).price().isEmpty(), "what is free is not");
        ServerPlayer player = TestPlayers.join(h);
        try {
            Shelf shelf = new Shelf(Optional.empty(), 60, List.of(give(h, "", "minecraft:bedrock", 1).withId("bedrock")));
            h.assertTrue(ShelfTrade.buy(player, RATIONS, shelf, 0).outcome() == ShelfTrade.Outcome.UNAVAILABLE, "bedrock for nothing");
            h.assertTrue(ShelfView.build(player, RATIONS, shelf, 1).offers().get(0).status() == ShelfView.Status.UNAVAILABLE, "shown as to be had");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * While a disaster is on (warned of, on, or clearing) what it makes wanted costs more: the GameTest data doubles iron
     * for a storm of its own. Calm again, as before; other disasters and other goods are left alone. A batch of its own:
     * what is on is the server's.
     */
    @GameTest(template = EMPTY, batch = "trade_disaster_prices")
    public static void disastersRaisePrices(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ResourceLocation storm = ApocTrade.id("gametest/storm"), other = ApocTrade.id("gametest/other");
        try {
            NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, other, DisasterEvent.Phase.CALM, DisasterEvent.Phase.WARNING, 1));
            h.assertTrue(give(h, "", "minecraft:iron_ingot", 3).price().equals(List.of(new Costs.Money(18))), "iron dearer for another disaster");
            for (DisasterEvent.Phase phase : List.of(DisasterEvent.Phase.WARNING, DisasterEvent.Phase.ACTIVE, DisasterEvent.Phase.EASING)) {
                NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, storm, DisasterEvent.Phase.CALM, phase, 1));
                h.assertTrue(give(h, "", "minecraft:iron_ingot", 3).price().equals(List.of(new Costs.Money(36))),
                        "three ingots in the storm's " + phase + ": " + give(h, "", "minecraft:iron_ingot", 3).price());
                h.assertTrue(give(h, "", "minecraft:bread", 1).price().equals(List.of(new Costs.Money(2))), "bread dearer in the storm");
            }
            NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, storm, DisasterEvent.Phase.EASING, DisasterEvent.Phase.CALM, 1));
            h.assertTrue(give(h, "", "minecraft:iron_ingot", 3).price().equals(List.of(new Costs.Money(18))), "iron still dear once calm");

            // A shelf drawn before the prices changed is not bought from: the player sees the new ones first.
            ServerPlayer player = TestPlayers.join(h);
            try {
                Wallet.get().deposit(player.getUUID(), 100, REASON);
                ShelfMenu.open(player, RATIONS, Optional.empty(), Optional.empty(), List.of(), p -> true);
                ShelfMenu menu = (ShelfMenu) player.containerMenu;
                menu.refresh();
                int drawn = menu.generation(), epoch = DisasterPrices.epoch();
                NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, storm, DisasterEvent.Phase.CALM, DisasterEvent.Phase.WARNING, 2));
                NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, storm, DisasterEvent.Phase.WARNING, DisasterEvent.Phase.ACTIVE, 2));
                h.assertTrue(DisasterPrices.epoch() == epoch + 1, "the prices changed " + (DisasterPrices.epoch() - epoch) + " times, not once");
                h.assertTrue(menu.buy(drawn, "bread", 1).outcome() == ShelfTrade.Outcome.NO_SUCH_OFFER, "bought from a shelf drawn at the old prices");
                menu.refresh();
                ShelfTrade.Result again = menu.buy(menu.generation(), "bread", 1);
                h.assertTrue(menu.generation() != drawn && again.outcome() == ShelfTrade.Outcome.BOUGHT, "from the shelf drawn again: " + again);
            } finally {
                TestPlayers.leave(player);
            }
        } finally {
            NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, storm, DisasterEvent.Phase.EASING, DisasterEvent.Phase.CALM, 1));
            NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, other, DisasterEvent.Phase.EASING, DisasterEvent.Phase.CALM, 1));
        }
        h.succeed();
    }

    /** What is on outlasts a restart: the server comes back at the prices it went down at, and calm brings them down. */
    @GameTest(template = EMPTY, batch = "trade_disaster_prices")
    public static void disasterPricesOutlastARestart(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ResourceLocation storm = ApocTrade.id("gametest/storm");
        List<Cost> calm = List.of(new Costs.Money(18)), dear = List.of(new Costs.Money(36));
        try {
            NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, storm, DisasterEvent.Phase.CALM, DisasterEvent.Phase.WARNING, 1));
            DisastersOn kept = DisastersOn.load(DisastersOn.get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
            h.assertTrue(kept.on().contains(storm) && DisastersOn.get(server).isDirty(), "kept: " + kept.on());
            DisasterPrices.forget();
            h.assertTrue(give(h, "", "minecraft:iron_ingot", 3).price().equals(calm), "nothing known, yet dear");
            DisasterPrices.restore(server);
            h.assertTrue(give(h, "", "minecraft:iron_ingot", 3).price().equals(dear), "after a restart: " + give(h, "", "minecraft:iron_ingot", 3).price());
        } finally {
            NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, storm, DisasterEvent.Phase.EASING, DisasterEvent.Phase.CALM, 1));
        }
        h.assertTrue(give(h, "", "minecraft:iron_ingot", 3).price().equals(calm) && !DisastersOn.get(server).on().contains(storm), "calm, yet on: " + DisastersOn.get(server).on());
        h.succeed();
    }

    /** The surge has events of its own: on from its warning until it has ebbed. The GameTest data doubles gold for it; what ships makes medicine dearer. */
    @GameTest(template = EMPTY, batch = "trade_disaster_prices")
    public static void theSurgeRaisesPrices(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        List<Cost> calm = give(h, "", "minecraft:gold_ingot", 1).price();
        SurgePhase last = SurgePhase.CALM;
        try {
            for (SurgePhase phase : List.of(SurgePhase.WARNING, SurgePhase.WAVE, SurgePhase.EBB, SurgePhase.AFTERMATH, SurgePhase.CALM)) {
                NeoForge.EVENT_BUS.post(new SurgeEvent.PhaseChanged(server, last, phase, 1));
                last = phase;
                double factor = DisasterPrices.factor(new ItemStack(Items.GOLD_INGOT));
                boolean on = phase != SurgePhase.AFTERMATH && phase != SurgePhase.CALM;
                h.assertTrue(factor == (on ? 2 : 1) && give(h, "", "minecraft:gold_ingot", 1).price().equals(calm) != on, "gold in the " + phase + ": " + factor);
            }
        } finally {
            NeoForge.EVENT_BUS.post(new SurgeEvent.PhaseChanged(server, last, SurgePhase.CALM, 1));
        }
        DisasterPrices.Rise medicine = DisasterPrices.LOADER.get(ApocTrade.id("surge")).orElseThrow();
        h.assertTrue(medicine.disaster().equals(DisasterPrices.SURGE) && medicine.factor() == 1.5, "for medicine: " + medicine);
        h.succeed();
    }

    /** As data: an offer of {@code count} of {@code item}, and {@code more}. */
    private static Shelf.Offer give(GameTestHelper h, String more, String item, int count) {
        return TestPlayers.parse(h, Shelf.Offer.CODEC, "{" + more + "\"reward\": {\"type\": \"apoc:item\", \"item\": {\"id\": \"" + item + "\", \"count\": " + count + "}}}");
    }

    private static Shelf.Offer offer(Optional<String> id, List<Cost> price, Reward reward, Optional<Integer> limit) {
        return new Shelf.Offer(id, Optional.empty(), price, reward, limit, Optional.empty());
    }

    /** Each player buys an offer at most its limit per restock; the next restock starts the count again. */
    @GameTest(template = EMPTY)
    public static void limitPerRestock(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        long[] now = {1_700_000_000_000L};
        TradeClock.override(() -> now[0]);
        try {
            Wallet.get().deposit(player.getUUID(), 100, REASON);
            Shelf shelf = rations();
            h.assertTrue(ShelfTrade.buy(player, RATIONS, shelf, BREAD).outcome() == ShelfTrade.Outcome.BOUGHT, "first bread");
            h.assertTrue(ShelfTrade.buy(player, RATIONS, shelf, BREAD).outcome() == ShelfTrade.Outcome.BOUGHT, "second bread");
            ShelfTrade.Result third = ShelfTrade.buy(player, RATIONS, shelf, BREAD);
            h.assertTrue(third.outcome() == ShelfTrade.Outcome.SOLD_OUT, "a third bread passes the limit of 2: " + third);
            h.assertTrue(balance(player) == 60, "two breads at 20 from 100 leave 60, have " + balance(player));
            h.assertTrue(player.getInventory().countItem(Items.BREAD) == 6, "two purchases of 3 bread");
            h.assertTrue(ShelfTrade.left(player, RATIONS, shelf, BREAD).equals(Optional.of(0)), "none left until the restock");

            ServerPlayer other = TestPlayers.join(h);
            try {
                Wallet.get().deposit(other.getUUID(), 20, REASON);
                h.assertTrue(ShelfTrade.buy(other, RATIONS, shelf, BREAD).outcome() == ShelfTrade.Outcome.BOUGHT, "the limit is per player");
            } finally {
                TestPlayers.leave(other);
            }

            now[0] += 60L * 60 * 1000;
            h.assertTrue(ShelfTrade.buy(player, RATIONS, shelf, BREAD).outcome() == ShelfTrade.Outcome.BOUGHT, "the restock starts the count again");
        } finally {
            TradeClock.override(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A price of money and items is checked whole before anything is taken. */
    @GameTest(template = EMPTY)
    public static void priceCheckedBeforePaying(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 50, REASON);
            player.getInventory().add(new ItemStack(Items.IRON_INGOT, 1));
            ShelfTrade.Result poor = ShelfTrade.buy(player, RATIONS, rations(), KIT);
            h.assertTrue(poor.outcome() == ShelfTrade.Outcome.CANT_AFFORD, "1 ingot does not cover 2: " + poor);
            h.assertTrue(balance(player) == 50, "the money was taken though the ingots fell short");
            h.assertTrue(player.getInventory().countItem(Items.IRON_INGOT) == 1, "an ingot was taken");

            player.getInventory().add(new ItemStack(Items.IRON_INGOT, 2));
            h.assertTrue(ShelfTrade.buy(player, RATIONS, rations(), KIT).outcome() == ShelfTrade.Outcome.BOUGHT, "50 and 3 ingots cover the kit");
            h.assertTrue(balance(player) == 0 && player.getInventory().countItem(Items.IRON_INGOT) == 1, "the whole price should be paid");
            h.assertTrue(player.getInventory().countItem(Items.IRON_SWORD) == 1 && player.totalExperience == 5, "the whole reward should be given");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Two item costs that each fit on their own but not together (2 iron and 2 iron, from 3): both pass canPay, the
     * second refuses once the first has paid, and the first is put back.
     */
    @GameTest(template = EMPTY)
    public static void overlappingItemPricesRollBack(GameTestHelper h) {
        Cost twoIron = new Costs.Items(Ingredient.of(Items.IRON_INGOT), 2);
        Shelf shelf = new Shelf(Optional.empty(), Shelf.DAY_MINUTES, List.of(
                offer(Optional.of("double"), List.of(twoIron, twoIron), new Rewards.Give(new ItemStack(Items.GOLDEN_APPLE)), Optional.empty())));
        ServerPlayer player = TestPlayers.join(h);
        try {
            player.getInventory().add(new ItemStack(Items.IRON_INGOT, 3));
            ShelfTrade.Result r = ShelfTrade.buy(player, ApocTrade.id("gametest/double"), shelf, 0);
            h.assertTrue(r.outcome() == ShelfTrade.Outcome.FAILED, "3 iron cannot pay 2 and 2: " + r);
            h.assertTrue(player.getInventory().countItem(Items.IRON_INGOT) == 3, "the first 2 iron should be put back, have "
                    + player.getInventory().countItem(Items.IRON_INGOT));
            h.assertTrue(player.getInventory().countItem(Items.GOLDEN_APPLE) == 0, "nothing should be given");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A cost that said it could be paid and then refused: what was already paid is put back. */
    @GameTest(template = EMPTY)
    public static void failedPaymentPutsBack(GameTestHelper h) {
        Cost liar = new Cost() {
            @Override
            public MapCodec<? extends Cost> codec() {
                return Costs.Items.CODEC; // never encoded
            }

            @Override
            public boolean canPay(ServerPlayer player) {
                return true;
            }

            @Override
            public boolean pay(ServerPlayer player) {
                return false;
            }

            @Override
            public Component describe() {
                return Component.literal("a cost that lies");
            }
        };
        Shelf shelf = new Shelf(Optional.empty(), Shelf.DAY_MINUTES, List.of(new Shelf.Offer(Optional.of("lie"), Optional.empty(),
                List.of(new Costs.Money(30), new Costs.Items(Ingredient.of(Items.DIAMOND), 1), new Costs.ExperienceLevels(2), liar),
                new Rewards.Give(new ItemStack(Items.GOLDEN_APPLE)), Optional.of(1), Optional.empty())));
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 30, REASON);
            player.getInventory().add(new ItemStack(Items.DIAMOND));
            player.setExperienceLevels(3);
            ShelfTrade.Result r = ShelfTrade.buy(player, ApocTrade.id("gametest/liar"), shelf, 0);
            h.assertTrue(r.outcome() == ShelfTrade.Outcome.FAILED, "the purchase should fail: " + r);
            h.assertTrue(balance(player) == 30, "the money should be put back, have " + balance(player));
            h.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 1, "the diamond should be put back");
            h.assertTrue(player.experienceLevel == 3, "the levels should be put back, have " + player.experienceLevel);
            h.assertTrue(player.getInventory().countItem(Items.GOLDEN_APPLE) == 0, "nothing should be given");
            h.assertTrue(ShelfTrade.left(player, ApocTrade.id("gametest/liar"), shelf, 0).equals(Optional.of(1)), "a failed purchase does not count");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Goods that fail part way (some given, some dropped, then an error): the payment and the goods are both undone. */
    @GameTest(template = EMPTY)
    public static void failedDeliveryPutsBack(GameTestHelper h) {
        Reward breaks = new Reward() {
            @Override
            public MapCodec<? extends Reward> codec() {
                return Rewards.Give.CODEC; // never encoded
            }

            @Override
            public void grant(ServerPlayer player) {
                new Rewards.Give(new ItemStack(Items.EMERALD, 64)).grant(player);
                new Rewards.Give(new ItemStack(Items.EMERALD, 64)).grant(player);
                throw new IllegalStateException("GameTest: a reward that breaks half way");
            }
        };
        Shelf shelf = new Shelf(Optional.empty(), Shelf.DAY_MINUTES, List.of(new Shelf.Offer(Optional.empty(), Optional.empty(),
                List.of(new Costs.Money(10)), breaks, Optional.empty(), Optional.empty())));
        ServerPlayer player = TestPlayers.join(h);
        try {
            // One free slot: the first 64 emeralds go into it, the second 64 are dropped.
            for (int i = 1; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
            Wallet.get().deposit(player.getUUID(), 10, REASON);
            ShelfTrade.Result r = ShelfTrade.buy(player, ApocTrade.id("gametest/breaks"), shelf, 0);
            h.assertTrue(r.outcome() == ShelfTrade.Outcome.FAILED, "the purchase should fail: " + r);
            h.assertTrue(balance(player) == 10, "the money should be put back, have " + balance(player));
            h.assertTrue(player.getInventory().countItem(Items.EMERALD) == 0, "the emeralds given should be taken back");
            List<ItemEntity> dropped = h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4),
                    e -> e.isAlive() && e.getItem().is(Items.EMERALD));
            h.assertTrue(dropped.isEmpty(), "the emeralds dropped should be removed, found " + dropped.size());
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A purchase another mod refuses neither pays nor gives. */
    @GameTest(template = EMPTY)
    public static void refusedPurchaseTakesNothing(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 100, REASON);
            TestRules.refuse(player.getUUID());
            ShelfTrade.Result r = ShelfTrade.buy(player, RATIONS, rations(), BREAD);
            h.assertTrue(r.outcome() == ShelfTrade.Outcome.REFUSED && r.reason().isPresent(), "the rule should refuse: " + r);
            h.assertTrue(balance(player) == 100 && player.getInventory().countItem(Items.BREAD) == 0, "a refused purchase changed something");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** An offer whose condition fails is neither shown nor sold. */
    @GameTest(template = EMPTY)
    public static void conditionHidesOffer(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            h.assertFalse(rations().offers().get(SECRET).shownTo(player), "a new player has not mined diamonds");
            ShelfTrade.Result r = ShelfTrade.buy(player, RATIONS, rations(), SECRET);
            h.assertTrue(r.outcome() == ShelfTrade.Outcome.HIDDEN, "the hidden offer should not sell: " + r);
            h.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 0, "the hidden diamond was given");

            // Asking for two says no more about it, even of one sold one at a time.
            Shelf shelf = new Shelf(Optional.empty(), 60, List.of(new Shelf.Offer(Optional.of("function"), Optional.empty(), List.of(),
                    new Rewards.RunFunction(ApocTrade.id("gametest/nothing")), Optional.empty(), rations().offers().get(SECRET).condition())));
            h.assertTrue(shelf.offers().get(0).oneAtATime(), "a function goes one at a time");
            r = ShelfTrade.buy(player, ApocTrade.id("gametest/hidden"), shelf, 0, 2);
            h.assertTrue(r.outcome() == ShelfTrade.Outcome.HIDDEN, "two of a hidden offer should be hidden too: " + r);
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A shelf can buy too: items as the price, money as the goods. */
    @GameTest(template = EMPTY)
    public static void buyBackPaysMoney(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            player.getInventory().add(new ItemStack(Items.ROTTEN_FLESH, 10));
            h.assertTrue(ShelfTrade.buy(player, RATIONS, rations(), BUYBACK).outcome() == ShelfTrade.Outcome.BOUGHT, "8 flesh should sell");
            h.assertTrue(balance(player) == 4 && player.getInventory().countItem(Items.ROTTEN_FLESH) == 2, "8 flesh for 4 money");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Where the pack confines the account, money prices cannot be paid elsewhere and nothing is taken. */
    @GameTest(template = EMPTY)
    public static void moneyOnlyWhereAccountWorks(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        TradeConfig.override(TradeConfig.Rules.DEFAULT.withAccountDimensions(Set.of(Level.NETHER)));
        try {
            Wallet.get().deposit(player.getUUID(), 100, REASON);
            player.getInventory().add(new ItemStack(Items.EMERALD, 1));
            ShelfTrade.Result r = ShelfTrade.buy(player, RATIONS, rations(), BREAD);
            h.assertTrue(r.outcome() == ShelfTrade.Outcome.CANT_AFFORD, "the money price cannot be paid away from the account: " + r);
            h.assertTrue(player.getInventory().countItem(Items.EMERALD) == 1, "the fallback item price is not used while the wallet exists");
            ShelfView.OfferView bread = offer(ShelfView.build(player, RATIONS, rations(), 1), "bread");
            h.assertTrue(bread != null && bread.status() == ShelfView.Status.UNAVAILABLE && bread.dimmed(),
                    "the view should grey the bread out away from the account: " + bread);
        } finally {
            TradeConfig.override(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * An operator places the shelf; using its block opens its menu with the view: the offers the player may see (the
     * locked one greyed with its reason, the secret one not at all), what each costs and what the player has. A purchase
     * through the payload buys; clicks on the menu's slots move nothing.
     */
    @GameTest(template = EMPTY)
    public static void buysThroughTheMenu(GameTestHelper h) {
        BlockPos rel = new BlockPos(1, 1, 1);
        h.setBlock(rel, Blocks.CHEST);
        BlockPos pos = h.absolutePos(rel);
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), pos);
        ServerPlayer player = TestPlayers.join(h);
        try {
            TestPlayers.run(h, "apoc_trade shelf place " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + RATIONS);
            h.assertTrue(TradePoints.get(player.server).at(at).isPresent(), "the command did not place the shelf");
            Wallet.get().deposit(player.getUUID(), 30, REASON);

            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
            player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            h.assertTrue(player.containerMenu instanceof ShelfMenu, "using the block should open the shelf, not " + player.containerMenu);
            ShelfMenu menu = (ShelfMenu) player.containerMenu;
            ShelfView view = menu.view();
            h.assertTrue(offer(view, "secret") == null, "the hidden offer should not be in the view");
            ShelfView.OfferView bread = offer(view, "bread");
            h.assertTrue(bread != null && bread.status() == ShelfView.Status.OK && bread.maxCount() == 1,
                    "30 buys one bread at 20: " + bread);
            ShelfView.OfferView locked = offer(view, "locked");
            h.assertTrue(locked != null && locked.status() == ShelfView.Status.LOCKED && locked.dimmed()
                    && locked.reason().map(r -> r.getString().equals("Mine a diamond first")).orElse(false), "the locked offer: " + locked);
            h.assertTrue(view.balance() == 30, "the view shows the balance");

            player.getInventory().setItem(0, new ItemStack(Items.STICK, 5));
            menu.clicked(0, 0, ClickType.PICKUP, player);
            menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(menu.getCarried().isEmpty() && player.getInventory().getItem(0).getCount() == 5, "a click moved an item");

            TradePayloads.handle(player, new TradePayloads.Buy(menu.containerId, view.generation(), "bread", 1));
            h.assertTrue(balance(player) == 10, "one bread at 20 from 30 leaves 10, have " + balance(player));
            h.assertTrue(player.getInventory().countItem(Items.BREAD) == 3, "the bread should be in the inventory");

            TradePayloads.handle(player, new TradePayloads.Buy(menu.containerId, view.generation(), "locked", 1));
            h.assertTrue(balance(player) == 10 && player.getInventory().countItem(Items.GOLDEN_APPLE) == 0, "a locked offer sold");
            TradePayloads.handle(player, new TradePayloads.Buy(menu.containerId + 1, view.generation(), "bread", 1));
            h.assertTrue(balance(player) == 10, "a purchase for another menu went through");

            menu.refresh();
            ShelfView.OfferView after = offer(menu.view(), "bread");
            h.assertTrue(after != null && after.left() == 1 && after.status() == ShelfView.Status.SHORT && after.maxCount() == 0,
                    "after one bread: one left, but 10 does not buy it: " + after);
        } finally {
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Several of one offer are bought at once, within the limit; asking for more than is left buys none. */
    @GameTest(template = EMPTY)
    public static void buysSeveralAtOnce(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 100, REASON);
            ShelfTrade.Result tooMany = ShelfTrade.buy(player, RATIONS, rations(), BREAD, 3);
            h.assertTrue(tooMany.outcome() == ShelfTrade.Outcome.SOLD_OUT, "3 bread passes the limit of 2: " + tooMany);
            h.assertTrue(balance(player) == 100 && player.getInventory().countItem(Items.BREAD) == 0, "asking for too many bought some");
            ShelfTrade.Result two = ShelfTrade.buy(player, RATIONS, rations(), BREAD, 2);
            h.assertTrue(two.outcome() == ShelfTrade.Outcome.BOUGHT && two.count() == 2, "two bread at once: " + two);
            h.assertTrue(balance(player) == 60 && player.getInventory().countItem(Items.BREAD) == 6, "two bread cost 40 and give 6");
            h.assertTrue(ShelfTrade.left(player, RATIONS, rations(), BREAD).equals(Optional.of(0)), "both count toward the limit");
            h.assertTrue(ShelfTrade.buy(player, RATIONS, rations(), BREAD, 0).outcome() == ShelfTrade.Outcome.NO_SUCH_OFFER, "0 is no count");
            h.assertTrue(ShelfTrade.buy(player, RATIONS, rations(), BREAD, ShelfTrade.MAX_COUNT + 1).outcome() == ShelfTrade.Outcome.NO_SUCH_OFFER,
                    "more than 64 at once is refused");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Enough for one but not for two: buying two buys nothing, and what the first would have paid stays. */
    @GameTest(template = EMPTY)
    public static void severalAreAllOrNothing(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 100, REASON);
            player.getInventory().add(new ItemStack(Items.IRON_INGOT, 3));
            ShelfTrade.Result r = ShelfTrade.buy(player, RATIONS, rations(), KIT, 2);
            h.assertTrue(r.outcome() == ShelfTrade.Outcome.CANT_AFFORD, "3 ingots pay for one kit, not two: " + r);
            h.assertTrue(balance(player) == 100, "the money for the first kit should be put back, have " + balance(player));
            h.assertTrue(player.getInventory().countItem(Items.IRON_INGOT) == 3, "the ingots should be put back");
            h.assertTrue(player.getInventory().countItem(Items.IRON_SWORD) == 0 && player.totalExperience == 0, "the first kit was given");

            ShelfView.OfferView kit = offer(ShelfView.build(player, RATIONS, rations(), 1), "kit");
            h.assertTrue(kit != null && kit.maxCount() == 1, "the view should allow one kit, the ingots for one: " + kit);
            ShelfView.CostLine iron = kit.costs().stream().filter(c -> c.kind() == ShelfView.CostKind.ITEMS).findFirst().orElse(null);
            h.assertTrue(iron != null && iron.amount() == 2 && iron.have() == 3, "the iron line: 2 each, 3 had: " + iron);
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * A reward a transaction cannot undo ({@code apoc:function}, another mod's type) is bought one at a time: asked for
     * two with money for one, nothing is paid and nothing is given (the second payment failing would have left the
     * first reward done and unpaid). One at a time still works, and the view offers no more than one.
     */
    @GameTest(template = EMPTY)
    public static void undoableRewardsSellOneAtATime(GameTestHelper h) {
        int[] granted = {0};
        Reward counted = new Reward() {
            @Override
            public MapCodec<? extends Reward> codec() {
                return Rewards.Give.CODEC; // never encoded
            }

            @Override
            public void grant(ServerPlayer player) {
                granted[0]++;
            }
        };
        ResourceLocation id = ApocTrade.id("gametest/functions");
        Shelf shelf = new Shelf(Optional.empty(), 60, List.of(
                offer(Optional.of("function"), List.of(new Costs.Money(10)), new Rewards.RunFunction(ApocTrade.id("gametest/nothing")), Optional.empty()),
                offer(Optional.of("counted"), List.of(new Costs.Money(10)), counted, Optional.empty()),
                offer(Optional.of("bread"), List.of(new Costs.Money(10)), new Rewards.Give(new ItemStack(Items.BREAD)), Optional.empty())));
        h.assertTrue(shelf.offers().get(0).oneAtATime() && shelf.offers().get(1).oneAtATime(), "a function and another mod's reward go one at a time");
        h.assertFalse(shelf.offers().get(2).oneAtATime(), "bread for money can be undone, so several at once are fine");
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 15, REASON);
            for (int index : new int[] {0, 1}) {
                ShelfTrade.Result two = ShelfTrade.buy(player, id, shelf, index, 2);
                h.assertTrue(two.outcome() == ShelfTrade.Outcome.ONE_AT_A_TIME, "two at once should be refused: " + two);
            }
            h.assertTrue(balance(player) == 15 && granted[0] == 0, "a refused purchase paid or gave something: " + balance(player) + ", " + granted[0]);
            h.assertTrue(ShelfLedger.get(player.server).bought(id, TradeClock.period(shelf.restockMillis()), "counted", player.getUUID()) == 0,
                    "a refused purchase counted");
            ShelfTrade.Result one = ShelfTrade.buy(player, id, shelf, 1, 1);
            h.assertTrue(one.outcome() == ShelfTrade.Outcome.BOUGHT && granted[0] == 1 && balance(player) == 5, "one at a time should work: " + one);

            Wallet.get().deposit(player.getUUID(), 95, REASON);
            ShelfView view = ShelfView.build(player, id, shelf, 1);
            h.assertTrue(offer(view, "counted").maxCount() == 1, "the view should offer one at a time: " + offer(view, "counted"));
            h.assertTrue(offer(view, "bread").maxCount() == 10, "100 buys ten bread at 10: " + offer(view, "bread"));
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Two offers with one key: the later is left out, so a purchase of that key is always the first offer. A written id
     * such as "#2" that is another offer's place counts too.
     */
    @GameTest(template = EMPTY)
    public static void duplicateKeysAreLeftOut(GameTestHelper h) {
        Reward stick = new Rewards.Give(new ItemStack(Items.STICK));
        Reward diamond = new Rewards.Give(new ItemStack(Items.DIAMOND));
        Shelf shelf = Shelf.checked(ApocTrade.id("gametest/twins"), new Shelf(Optional.empty(), 60, List.of(
                offer(Optional.of("a"), List.of(), stick, Optional.of(1)),
                offer(Optional.of("a"), List.of(), diamond, Optional.of(1)),
                offer(Optional.empty(), List.of(), stick, Optional.of(1)),
                offer(Optional.of("#2"), List.of(), diamond, Optional.of(1))))).orElseThrow();
        h.assertTrue(shelf.offers().size() == 2, "the two repeated keys should be left out, have " + shelf.offers().size());
        h.assertTrue(shelf.indexOf("a") == 0 && shelf.indexOf("#2") == 1, "the first offer of each key stays");
        h.assertTrue(shelf.offers().stream().noneMatch(o -> o.reward() == diamond), "a later offer with a taken key was kept");
        h.succeed();
    }

    /** A client sending many actions in one tick gets one done; the next tick it may act again. */
    @GameTest(template = EMPTY)
    public static void oneActionPerTick(GameTestHelper h) {
        BlockPos rel = new BlockPos(1, 1, 1);
        h.setBlock(rel, Blocks.STONE);
        BlockPos pos = h.absolutePos(rel);
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), pos);
        ServerPlayer player = TestPlayers.join(h);
        TradePoints.get(player.server).set(at, new TradePoints.Point(TradePoints.Kind.SHELF, RATIONS));
        Wallet.get().deposit(player.getUUID(), 100, REASON);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        ShelfMenu menu = (ShelfMenu) player.containerMenu;
        TradePayloads.Buy bread = new TradePayloads.Buy(menu.containerId, menu.view().generation(), "bread", 1);
        for (int i = 0; i < 5; i++) TradePayloads.receive(player, bread);
        try {
            h.assertTrue(balance(player) == 80 && player.getInventory().countItem(Items.BREAD) == 3, "five purchases in one tick bought "
                    + player.getInventory().countItem(Items.BREAD) / 3);
        } catch (RuntimeException e) {
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
            throw e;
        }
        h.runAfterDelay(1, () -> {
            try {
                // From the view as it is now: a disaster's phase changing meanwhile (the lib's GameTest posts one, maybe in this
                // batch) redraws the shelf, and the old view's purchase would be refused for that, not for the tick.
                menu.refresh();
                TradePayloads.receive(player, new TradePayloads.Buy(menu.containerId, menu.view().generation(), "bread", 1));
                h.assertTrue(balance(player) == 60 && player.getInventory().countItem(Items.BREAD) == 6, "the next tick should buy again");
            } finally {
                TradePoints.get(player.server).remove(at);
                TestPlayers.leave(player);
            }
            h.succeed();
        });
    }

    /** The view travels whole: what is read back writes the same bytes. */
    @GameTest(template = EMPTY)
    public static void viewSurvivesTheWire(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 70, REASON);
            ShelfView view = ShelfView.build(player, RATIONS, rations(), 3);
            byte[] once = encode(h, view);
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(once), h.getLevel().registryAccess());
            ShelfView back = ShelfView.STREAM_CODEC.decode(buf);
            h.assertTrue(java.util.Arrays.equals(once, encode(h, back)), "the view changed on the wire");
            h.assertTrue(back.offers().size() == view.offers().size() && back.generation() == 3, "offers or generation lost");
            h.assertTrue(offer(back, "buyback").category().equals(Optional.of("buyback")), "the category was lost");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * A shelf that names a skin ({@code style}) and one that does not both load, and the view takes the style to the
     * client; a skin no pack has is still a style (the client draws it in the default skin), and so is no style at all.
     */
    @GameTest(template = EMPTY)
    public static void styledAndPlainShelvesBothLoad(GameTestHelper h) {
        Shelf stall = Shelf.LOADER.get(ARCANE_STALL).orElse(null);
        h.assertTrue(stall != null, "the shelf with a style did not load");
        h.assertTrue(stall.style().equals(Optional.of(Skins.ARCANE)), "its style is " + stall.style());
        h.assertTrue(rations().style().isEmpty(), "the shelf without a style has one: " + rations().style());

        Shelf unknown = Shelf.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"style": "somepack:no_such_skin", "offers": [{"reward": {"type": "apoc:item", "item": {"id": "minecraft:stick"}}}]}"""))
                .getOrThrow(e -> new AssertionError("a shelf naming an unknown skin did not load: " + e));
        h.assertTrue(unknown.style().equals(Optional.of(ResourceLocation.fromNamespaceAndPath("somepack", "no_such_skin"))), "unknown style lost");
        h.assertTrue(Shelf.checked(ApocTrade.id("gametest/unknown_style"), unknown).flatMap(Shelf::style).equals(unknown.style()),
                "checking the shelf dropped its style");

        ServerPlayer player = TestPlayers.join(h);
        try {
            for (Shelf shelf : List.of(stall, rations())) {
                ShelfView view = ShelfView.build(player, ARCANE_STALL, shelf, 1);
                h.assertTrue(view.style().equals(shelf.style()), "the view's style is " + view.style());
                RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(encode(h, view)), h.getLevel().registryAccess());
                h.assertTrue(ShelfView.STREAM_CODEC.decode(buf).style().equals(shelf.style()), "the style changed on the wire");
            }
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** An offer of another mod's goods is left out when that mod is not there, and the rest of the shelf stays. */
    @GameTest(template = EMPTY)
    public static void offersMayBeConditional(GameTestHelper h) {
        Shelf shelf = Shelf.LOADER.get(ApocTrade.id("gametest/conditional")).orElse(null);
        h.assertTrue(shelf != null && shelf.offers().size() == 1 && shelf.key(0).equals("here"), "only the first offer should load: " + shelf);
        h.succeed();
    }

    private static byte[] encode(GameTestHelper h, ShelfView view) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        ShelfView.STREAM_CODEC.encode(buf, view);
        byte[] out = new byte[buf.readableBytes()];
        buf.readBytes(out);
        return out;
    }

    @javax.annotation.Nullable
    private static ShelfView.OfferView offer(ShelfView view, String key) {
        for (ShelfView.OfferView o : view.offers()) if (o.key().equals(key)) return o;
        return null;
    }

    /**
     * A /reload while the screen is open: a purchase from the old view buys nothing (not the offer now under that key,
     * nor one that is gone), and the view is redrawn from the new shelf with a new generation.
     */
    @GameTest(template = EMPTY)
    public static void staleViewBuysNothing(GameTestHelper h) {
        BlockPos rel = new BlockPos(1, 1, 1);
        h.setBlock(rel, Blocks.STONE);
        BlockPos pos = h.absolutePos(rel);
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), pos);
        ServerPlayer player = TestPlayers.join(h);
        try {
            TradePoints.get(player.server).set(at, new TradePoints.Point(TradePoints.Kind.SHELF, RATIONS));
            Wallet.get().deposit(player.getUUID(), 100, REASON);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
            player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            ShelfMenu menu = (ShelfMenu) player.containerMenu;
            int first = menu.view().generation();

            Shelf.Offer gem = offer(Optional.of("bread"), List.of(new Costs.Money(1)), new Rewards.Give(new ItemStack(Items.DIAMOND)), Optional.empty());
            // Reloaded: "bread" is now a diamond for 1.
            Shelf.LOADER.replace(RATIONS, new Shelf(Optional.empty(), 60, List.of(gem)));
            TradePayloads.handle(player, new TradePayloads.Buy(menu.containerId, first, "bread", 1));
            h.assertTrue(balance(player) == 100 && player.getInventory().countItem(Items.DIAMOND) == 0
                    && player.getInventory().countItem(Items.BREAD) == 0, "a purchase from a stale view bought something");
            menu.refresh();
            int second = menu.view().generation();
            h.assertTrue(second != first, "the view should be redrawn from the new shelf");

            // Reloaded again without it: the offer is gone.
            Shelf.Offer bread = offer(Optional.of("loaf"), List.of(new Costs.Money(20)), new Rewards.Give(new ItemStack(Items.BREAD, 3)), Optional.empty());
            Shelf.LOADER.replace(RATIONS, new Shelf(Optional.empty(), 60, List.of(bread)));
            menu.refresh();
            TradePayloads.handle(player, new TradePayloads.Buy(menu.containerId, menu.view().generation(), "bread", 1));
            h.assertTrue(balance(player) == 100 && player.getInventory().countItem(Items.DIAMOND) == 0, "an offer no longer on the shelf was sold");

            TradePayloads.handle(player, new TradePayloads.Buy(menu.containerId, menu.view().generation(), "loaf", 1));
            h.assertTrue(balance(player) == 80 && player.getInventory().countItem(Items.BREAD) == 3, "the redrawn loaf should sell at 20");
            h.assertTrue(ShelfTrade.buy(player, RATIONS, Shelf.LOADER.get(RATIONS).orElseThrow(), 99).outcome() == ShelfTrade.Outcome.NO_SUCH_OFFER,
                    "an index past the end should be refused, not throw");
        } finally {
            Shelf.LOADER.replace(RATIONS, null);
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Purchase counts survive a save and a load. */
    @GameTest(template = EMPTY)
    public static void ledgerSurvivesSave(GameTestHelper h) {
        ShelfLedger ledger = new ShelfLedger();
        UUID id = UUID.randomUUID();
        ledger.add(RATIONS, 42, "bread", id, 2);
        CompoundTag saved = ledger.save(new CompoundTag(), h.getLevel().registryAccess());
        ShelfLedger loaded = ShelfLedger.load(saved, h.getLevel().registryAccess());
        h.assertTrue(loaded.bought(RATIONS, 42, "bread", id) == 2, "the count was lost");
        h.assertTrue(loaded.bought(RATIONS, 43, "bread", id) == 0, "a count from another period should read 0");
        h.succeed();
    }
}
