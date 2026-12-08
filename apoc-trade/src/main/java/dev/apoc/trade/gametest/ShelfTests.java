package dev.apoc.trade.gametest;

import com.mojang.serialization.MapCodec;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Costs;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.data.Rewards;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.shelf.ShelfLedger;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfTrade;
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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Shelves: offers from data, limits per restock, conditions, the screen, and that a purchase pays and gives or does
 * neither. The shelf used is {@code data/apoc_trade/apoc_trade/shelf/gametest/rations.json}; its offers are, in order,
 * bread (20 money or an emerald, 2 per hour), a kit (50 money and 2 iron ingots), a buy-back (8 rotten flesh for 4
 * money) and a diamond only for players who have mined one.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class ShelfTests {
    private static final String EMPTY = "gametest/empty";
    static final ResourceLocation RATIONS = ApocTrade.id("gametest/rations");
    private static final ResourceLocation REASON = ApocTrade.id("gametest");
    private static final int BREAD = 0;
    private static final int KIT = 1;
    private static final int BUYBACK = 2;
    private static final int SECRET = 3;

    private static Shelf rations() {
        return Shelf.LOADER.get(RATIONS).orElseThrow(() -> new IllegalStateException("the GameTest shelf " + RATIONS + " did not load"));
    }

    private static long balance(ServerPlayer player) {
        return Wallet.get().balance(player.getUUID());
    }

    @GameTest(template = EMPTY)
    public static void shelfLoadsFromData(GameTestHelper h) {
        Shelf shelf = rations();
        h.assertTrue(shelf.offers().size() == 4, "expected 4 offers, have " + shelf.offers().size());
        h.assertTrue(shelf.restockMinutes() == 60, "the shelf restocks hourly");
        h.assertTrue(shelf.key(BREAD).equals("bread"), "offers keep their id as key");
        h.assertTrue(shelf.offers().get(BREAD).iconStack().is(Items.BREAD), "the icon defaults to the reward's item");
        h.assertTrue(shelf.offers().get(KIT).iconStack().is(Items.IRON_SWORD), "the icon defaults to the first item inside apoc:all");
        h.assertTrue(shelf.offers().get(BUYBACK).iconStack().is(Items.ROTTEN_FLESH), "an icon written in the data wins");
        h.succeed();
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

    /** A price of money and items is paid whole or not at all. */
    @GameTest(template = EMPTY)
    public static void compositePriceAllOrNothing(GameTestHelper h) {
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
        } finally {
            TradeConfig.override(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** An operator places the shelf; using its block opens it; a click on an offer buys one; icons stay put. */
    @GameTest(template = EMPTY)
    public static void buysThroughTheScreen(GameTestHelper h) {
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
            h.assertTrue(menu.slotOf(SECRET) < 0, "the hidden offer should not be on the screen");
            int bread = menu.slotOf(BREAD);
            h.assertTrue(bread >= 0, "the bread should be on the screen");

            menu.clicked(bread, 0, ClickType.PICKUP, player);
            h.assertTrue(balance(player) == 10, "one bread at 20 from 30 leaves 10, have " + balance(player));
            h.assertTrue(player.getInventory().countItem(Items.BREAD) == 3, "the bread should be in the inventory");
            h.assertTrue(menu.getCarried().isEmpty(), "clicking the offer picked its icon up");
            h.assertTrue(menu.getSlot(bread).hasItem(), "the offer's icon left its slot");

            menu.clicked(bread, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(balance(player) == 10, "10 should not buy a second bread at 20");
        } finally {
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
