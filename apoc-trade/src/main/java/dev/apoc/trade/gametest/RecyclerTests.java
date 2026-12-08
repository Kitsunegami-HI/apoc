package dev.apoc.trade.gametest;

import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.recycler.RecycleLedger;
import dev.apoc.trade.recycler.RecyclerMenu;
import dev.apoc.trade.recycler.RecyclerProfile;
import dev.apoc.trade.recycler.Recycling;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The recycler: scrap prices from data, the screen, the daily cap, and that a sale either pays and takes or does
 * neither. The profile used is {@code data/apoc_trade/apoc_trade/recycler/gametest/scrap.json}.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class RecyclerTests {
    private static final String EMPTY = "gametest/empty";
    static final ResourceLocation SCRAP = ApocTrade.id("gametest/scrap");

    private static RecyclerProfile scrap(GameTestHelper h) {
        return RecyclerProfile.LOADER.get(SCRAP).orElseThrow(() -> new IllegalStateException("the GameTest profile " + SCRAP + " did not load"));
    }

    /** Listed prices, the default, refusals, durability, and items that hold items. */
    @GameTest(template = EMPTY)
    public static void scrapPricesFollowProfile(GameTestHelper h) {
        RecyclerProfile p = scrap(h);
        h.assertTrue(p.unitPrice(new ItemStack(Items.IRON_INGOT)) == 5, "an iron ingot is listed at 5");
        h.assertTrue(p.unitPrice(new ItemStack(Items.STONE)) == 1, "stone is not listed and should fetch the default 1");
        h.assertTrue(p.unitPrice(new ItemStack(Items.DIRT)) == 0, "dirt is listed at 0, refused");

        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(sword.getMaxDamage() / 2);
        h.assertTrue(p.unitPrice(sword) == 5, "a half-worn sword listed at 10 should fetch 5, got " + p.unitPrice(sword));

        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        h.assertTrue(p.unitPrice(box) == 1, "an empty shulker box is scrap like any other");
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(NonNullList.of(ItemStack.EMPTY, new ItemStack(Items.DIAMOND))));
        h.assertTrue(p.unitPrice(box) == 0, "a shulker box holding a diamond should be refused");

        RecyclerProfile shipped = RecyclerProfile.LOADER.get(RecyclerProfile.DEFAULT).orElse(null);
        h.assertTrue(shipped != null && shipped.unitPrice(new ItemStack(Items.STONE)) == 1, "apoc-trade ships the default profile at 1 an item");
        h.succeed();
    }

    /**
     * An operator places a recycler; using its block opens the screen; the sell button pays for what has a scrap value
     * and leaves the rest, which goes back to the player when the screen closes. The icons cannot be taken.
     */
    @GameTest(template = EMPTY)
    public static void sellsThroughTheScreen(GameTestHelper h) {
        BlockPos rel = new BlockPos(1, 1, 1);
        h.setBlock(rel, Blocks.BARREL);
        BlockPos pos = h.absolutePos(rel);
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), pos);
        ServerPlayer player = TestPlayers.join(h);
        try {
            TestPlayers.run(h, "apoc_trade recycler place " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + SCRAP);
            h.assertTrue(TradePoints.get(player.server).at(at).isPresent(), "the command did not place the recycler");

            // Holding a block, using the barrel's top: the recycler opens, nothing is placed and the barrel stays shut.
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COBBLESTONE, 2));
            useBlock(player, h, pos);
            h.assertTrue(player.containerMenu instanceof RecyclerMenu, "using the block should open the recycler, not " + player.containerMenu);
            h.assertTrue(h.getLevel().getBlockState(pos.above()).isAir(), "the block in hand was placed on the recycler");
            h.assertTrue(player.getMainHandItem().getCount() == 2, "the block in hand was used up");
            RecyclerMenu menu = (RecyclerMenu) player.containerMenu;

            menu.input().setItem(0, new ItemStack(Items.IRON_INGOT, 3));
            menu.input().setItem(1, new ItemStack(Items.DIRT, 4));
            ItemStack button = menu.getSlot(RecyclerMenu.SELL).getItem().copy();
            for (ClickType type : List.of(ClickType.SWAP, ClickType.THROW, ClickType.CLONE, ClickType.PICKUP_ALL)) {
                menu.clicked(RecyclerMenu.BALANCE, 0, type, player);
            }
            h.assertTrue(menu.getCarried().isEmpty(), "an icon was picked up");
            h.assertTrue(menu.getSlot(RecyclerMenu.BALANCE).hasItem(), "an icon was taken out of its slot");

            menu.clicked(RecyclerMenu.SELL, 0, ClickType.PICKUP, player);
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 15, "3 iron ingots at 5 should pay 15, have " + Wallet.get().balance(player.getUUID()));
            h.assertTrue(menu.input().getItem(0).isEmpty(), "the sold ingots should be gone");
            h.assertTrue(menu.input().getItem(1).getCount() == 4, "the refused dirt should stay");
            h.assertTrue(menu.getCarried().isEmpty(), "pressing the button picked it up");
            h.assertFalse(ItemStack.matches(button, menu.getSlot(RecyclerMenu.SELL).getItem()), "the button should be redrawn after the sale");

            player.closeContainer();
            h.assertTrue(player.getInventory().countItem(Items.DIRT) == 4, "the dirt should be back in the inventory when the screen closes");
            h.assertTrue(player.getInventory().countItem(Items.IRON_INGOT) == 0, "the sold ingots came back");
        } finally {
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The screen closes when the operator removes the point, and what was put in goes back to the player. */
    @GameTest(template = EMPTY)
    public static void screenClosesWithThePoint(GameTestHelper h) {
        BlockPos pos = h.absolutePos(new BlockPos(1, 1, 1));
        h.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), pos);
        ServerPlayer player = TestPlayers.join(h);
        try {
            TradePoints.get(player.server).set(at, new TradePoints.Point(TradePoints.Kind.RECYCLER, SCRAP));
            useBlock(player, h, pos);
            h.assertTrue(player.containerMenu instanceof RecyclerMenu, "the recycler did not open");
            ((RecyclerMenu) player.containerMenu).input().setItem(0, new ItemStack(Items.DIRT, 5));
            h.assertTrue(player.containerMenu.stillValid(player), "the screen should stay open beside the point");
            TestPlayers.run(h, "apoc_trade points remove " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
            h.assertTrue(TradePoints.get(player.server).at(at).isEmpty(), "the command did not remove the point");
            h.assertFalse(player.containerMenu.stillValid(player), "the screen should close once the point is gone");
        } catch (RuntimeException e) {
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
            throw e;
        }
        // The player's own tick closes the screen.
        h.runAfterDelay(2, () -> {
            try {
                h.assertTrue(player.containerMenu == player.inventoryMenu, "the screen is still open: " + player.containerMenu);
                h.assertTrue(player.getInventory().countItem(Items.DIRT) == 5, "the dirt put in should be back in the inventory");
            } finally {
                TestPlayers.leave(player);
            }
            h.succeed();
        });
    }

    /** All recyclers together pay one player at most the daily cap; it starts again at the server's midnight. */
    @GameTest(template = EMPTY)
    public static void dailyCapLimitsScrap(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        ZoneId zone = ZoneId.systemDefault();
        long[] now = {LocalDate.of(2026, 12, 8).atTime(23, 30).atZone(zone).toInstant().toEpochMilli()};
        TradeClock.override(() -> now[0]);
        TradeConfig.override(TradeConfig.Rules.DEFAULT.withRecyclerDailyCap(12));
        try {
            SimpleContainer items = new SimpleContainer(new ItemStack(Items.IRON_INGOT, 3));
            Recycling.Result first = Recycling.sell(player, scrap(h), items);
            h.assertTrue(first.outcome() == Recycling.Outcome.SOLD && first.paid() == 10, "under a cap of 12 two ingots (10) should sell: " + first);
            h.assertTrue(items.getItem(0).getCount() == 1, "one ingot should be left over the cap");

            now[0] += 20L * 60 * 1000; // 23:50, the same day
            Recycling.Result second = Recycling.sell(player, scrap(h), items);
            h.assertTrue(second.outcome() == Recycling.Outcome.CAP_REACHED, "2 left under the cap cannot buy a 5 ingot: " + second);
            h.assertTrue(items.getItem(0).getCount() == 1, "nothing should be taken over the cap");

            now[0] += 20L * 60 * 1000; // 00:10, past the server's midnight
            Recycling.Result nextDay = Recycling.sell(player, scrap(h), items);
            h.assertTrue(nextDay.outcome() == Recycling.Outcome.SOLD && nextDay.paid() == 5, "the cap starts again after midnight: " + nextDay);
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 15, "expected 15 in all, have " + Wallet.get().balance(player.getUUID()));
        } finally {
            TradeConfig.override(null);
            TradeClock.override(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A sale goes through only at the total the button showed; if the offer changed meanwhile it is redrawn instead. */
    @GameTest(template = EMPTY)
    public static void sellsOnlyAtTheShownTotal(GameTestHelper h) {
        BlockPos pos = h.absolutePos(new BlockPos(1, 1, 1));
        h.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), pos);
        ServerPlayer player = TestPlayers.join(h);
        try {
            TradePoints.get(player.server).set(at, new TradePoints.Point(TradePoints.Kind.RECYCLER, SCRAP));
            useBlock(player, h, pos);
            RecyclerMenu menu = (RecyclerMenu) player.containerMenu;
            menu.input().setItem(0, new ItemStack(Items.IRON_INGOT, 3));
            // The button now offers 15; then the cap drops to 10 before the click.
            TradeConfig.override(TradeConfig.Rules.DEFAULT.withRecyclerDailyCap(10));
            menu.clicked(RecyclerMenu.SELL, 0, ClickType.PICKUP, player);
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 0, "a sale went through at a total the button never showed");
            h.assertTrue(menu.input().getItem(0).getCount() == 3, "nothing should be taken when the offer changed");

            menu.clicked(RecyclerMenu.SELL, 0, ClickType.PICKUP, player);
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 10, "the redrawn offer (10) should sell, have " + Wallet.get().balance(player.getUUID()));
            h.assertTrue(menu.input().getItem(0).getCount() == 1, "two ingots should be sold");
        } finally {
            TradeConfig.override(null);
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Using a trade point's block with a throwable in hand opens the screen and throws nothing. */
    @GameTest(template = EMPTY)
    public static void heldItemNotUsedAtPoint(GameTestHelper h) {
        BlockPos pos = h.absolutePos(new BlockPos(1, 1, 1));
        h.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), pos);
        ServerPlayer player = TestPlayers.join(h);
        try {
            TradePoints.get(player.server).set(at, new TradePoints.Point(TradePoints.Kind.RECYCLER, SCRAP));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SNOWBALL, 4));
            useBlock(player, h, pos);
            h.assertTrue(player.containerMenu instanceof RecyclerMenu, "the recycler did not open");
            // Stone passes the use on, so the client goes on to use the item: the server must refuse it.
            player.gameMode.useItem(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
            h.assertTrue(player.getMainHandItem().getCount() == 4, "a snowball was thrown while the screen was open");
            h.assertTrue(h.getLevel().getEntitiesOfClass(Snowball.class, player.getBoundingBox().inflate(8)).isEmpty(), "a snowball flew");

            player.closeContainer();
            player.gameMode.useItem(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
            h.assertTrue(player.getMainHandItem().getCount() == 3, "with the screen closed the item should be used as usual");
        } finally {
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Today's earnings survive a save and a load; another day reads 0. */
    @GameTest(template = EMPTY)
    public static void ledgerSurvivesSave(GameTestHelper h) {
        RecycleLedger ledger = new RecycleLedger();
        UUID id = UUID.randomUUID();
        ledger.add(id, 20_000, 7);
        ledger.add(id, 20_000, 5);
        CompoundTag saved = ledger.save(new CompoundTag(), h.getLevel().registryAccess());
        RecycleLedger loaded = RecycleLedger.load(saved, h.getLevel().registryAccess());
        h.assertTrue(loaded.earned(id, 20_000) == 12, "expected 12 earned, have " + loaded.earned(id, 20_000));
        h.assertTrue(loaded.earned(id, 20_001) == 0, "another day should read 0");
        h.succeed();
    }

    /** A sale another mod refuses (here a GameTest rule) neither pays nor takes. */
    @GameTest(template = EMPTY)
    public static void refusedSaleTakesNothing(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            TestRules.refuse(player.getUUID());
            SimpleContainer items = new SimpleContainer(new ItemStack(Items.IRON_INGOT, 2));
            Recycling.Result r = Recycling.sell(player, scrap(h), items);
            h.assertTrue(r.outcome() == Recycling.Outcome.REFUSED && r.reason().isPresent(), "the sale should be refused with the rule's reason: " + r);
            h.assertTrue(items.getItem(0).getCount() == 2, "a refused sale took items");
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 0, "a refused sale paid");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A sale whose money cannot be paid in (the account is full) takes nothing. */
    @GameTest(template = EMPTY)
    public static void unpaidSaleTakesNothing(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), Long.MAX_VALUE - 3, ApocTrade.id("gametest"));
            SimpleContainer items = new SimpleContainer(new ItemStack(Items.IRON_INGOT, 1));
            Recycling.Result r = Recycling.sell(player, scrap(h), items);
            h.assertTrue(r.outcome() == Recycling.Outcome.FAILED, "paying 5 into an account 3 short of full should fail: " + r);
            h.assertTrue(items.getItem(0).getCount() == 1, "an unpaid sale took the ingot");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Trade points survive a save and a load. */
    @GameTest(template = EMPTY)
    public static void pointsSurviveSave(GameTestHelper h) {
        TradePoints points = new TradePoints();
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), new BlockPos(-3, 70, 12));
        points.set(at, new TradePoints.Point(TradePoints.Kind.RECYCLER, SCRAP));
        CompoundTag saved = points.save(new CompoundTag(), h.getLevel().registryAccess());
        TradePoints loaded = TradePoints.load(saved, h.getLevel().registryAccess());
        h.assertTrue(loaded.all().equals(points.all()), "the points changed: " + loaded.all());
        h.succeed();
    }

    private static void useBlock(ServerPlayer player, GameTestHelper h, BlockPos pos) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
        player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }
}
