package dev.apoc.trade.gametest;

import dev.apoc.lib.service.GearQuery;
import dev.apoc.lib.service.ItemValues;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.point.PlayerSlots;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.recycler.RecycleLedger;
import dev.apoc.trade.recycler.RecyclerMenu;
import dev.apoc.trade.recycler.RecyclerProfile;
import dev.apoc.trade.recycler.RecyclerView;
import dev.apoc.trade.recycler.Recycling;
import io.netty.buffer.Unpooled;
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
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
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
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * The recycler: scrap prices from data and why an item is refused, the menu and its view, the daily cap, and that a
 * sale either pays and takes or does neither. The profile used is {@code data/apoc_trade/apoc_trade/recycler/gametest/scrap.json}.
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
        h.assertTrue(p.unitPrice(new ItemStack(Items.BRICK)) == 5, "a brick is listed at 5");
        h.assertTrue(p.unitPrice(new ItemStack(Items.STONE)) == 1, "stone is not listed and should fetch the default 1");
        h.assertTrue(p.unitPrice(new ItemStack(Items.DIRT)) == 0, "dirt is listed at 0, refused");

        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(sword.getMaxDamage() / 2);
        h.assertTrue(p.unitPrice(sword) == 5, "a half-worn sword listed at 10 should fetch 5, got " + p.unitPrice(sword));

        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        h.assertTrue(p.unitPrice(box) == 1, "an empty shulker box is scrap like any other");
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(NonNullList.of(ItemStack.EMPTY, new ItemStack(Items.DIAMOND))));
        h.assertTrue(p.unitPrice(box) == 0, "a shulker box holding a diamond should be refused");

        h.assertTrue(p.appraise(box).refusal() == RecyclerProfile.Refusal.HOLDS_ITEMS, "the filled box is refused for what it holds");
        h.assertTrue(p.appraise(new ItemStack(Items.DIRT)).refusal() == RecyclerProfile.Refusal.NOT_TAKEN, "dirt is not taken");
        ItemStack broken = new ItemStack(Items.IRON_SWORD);
        broken.setDamageValue(broken.getMaxDamage() - 1);
        h.assertTrue(p.appraise(broken).refusal() == RecyclerProfile.Refusal.WORN_OUT, "a sword one use from breaking is worth nothing");
        h.assertTrue(p.appraise(ItemStack.EMPTY).refusal() == RecyclerProfile.Refusal.EMPTY, "an empty slot is empty");
        h.assertTrue(p.appraise(new ItemStack(Items.BRICK)).unit() == 5 && p.appraise(new ItemStack(Items.BRICK)).taken(), "an ingot is taken at 5");

        RecyclerProfile shipped = RecyclerProfile.LOADER.get(RecyclerProfile.DEFAULT).orElse(null);
        h.assertTrue(shipped != null && Math.abs(shipped.unitPrice(new ItemStack(Items.BRICK)) - ItemValues.of(new ItemStack(Items.BRICK)) / 5) < 1e-9,
                "the profile that ships pays a fifth of what a thing is worth");
        h.assertTrue(shipped.appraise(new ItemStack(Items.BEDROCK)).refusal() == RecyclerProfile.Refusal.NOT_TAKEN, "what nobody knows the worth of is not taken");
        double[] units = {0.03, 2.5};
        int[] take = Recycling.allocate(units, new int[] {40, 3}, 6);
        h.assertTrue(take[0] == 40 && take[1] == 1 && Recycling.total(units, take) == 3, "under a cap of 6, 40 at 0.03 and one at 2.5 make 3, not " + Recycling.total(units, take));
        h.succeed();
    }

    /**
     * An operator places a recycler; using its block opens its menu with the view: what each inventory slot fetches, or
     * why not. Selling through the payload pays for the slots named and takes them; what is refused stays. Clicks on the
     * menu's slots move nothing.
     */
    @GameTest(template = EMPTY)
    public static void sellsThroughTheMenu(GameTestHelper h) {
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

            Inventory inv = player.getInventory();
            inv.setItem(9, new ItemStack(Items.BRICK, 3));
            inv.setItem(10, new ItemStack(Items.DIRT, 4));
            menu.refresh();
            RecyclerView view = menu.view();
            h.assertTrue(view.slot(9).unit() == 5 && view.slot(9).refusal() == RecyclerProfile.Refusal.NONE, "the ingots fetch 5 each: " + view.slot(9));
            h.assertTrue(view.slot(10).refusal() == RecyclerProfile.Refusal.NOT_TAKEN, "the dirt is refused: " + view.slot(10));
            h.assertTrue(view.slot(20).refusal() == RecyclerProfile.Refusal.EMPTY, "an empty slot is empty");

            for (ClickType type : List.of(ClickType.PICKUP, ClickType.QUICK_MOVE, ClickType.SWAP, ClickType.THROW, ClickType.PICKUP_ALL)) {
                menu.clicked(9, 0, type, player);
            }
            h.assertTrue(menu.getCarried().isEmpty() && inv.getItem(9).getCount() == 3, "a click on the menu moved the ingots");

            TradePayloads.handle(player, new TradePayloads.Recycle(menu.containerId, List.of(9, 10), 15));
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 15, "3 iron ingots at 5 should pay 15, have " + Wallet.get().balance(player.getUUID()));
            h.assertTrue(inv.getItem(9).isEmpty(), "the sold ingots should be gone");
            h.assertTrue(inv.getItem(10).getCount() == 4, "the refused dirt should stay");

            TradePayloads.handle(player, new TradePayloads.Recycle(menu.containerId + 1, List.of(10), 0));
            h.assertTrue(inv.getItem(10).getCount() == 4, "a sale for another menu went through");
        } finally {
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * The rig and the backpack the player wears (lib 1.39.0 {@code CarriedSlots}; apoc-gear is stood in for,
     * {@link TestGear}) are picked from as the inventory is: the menu has their slots after the inventory's, numbered
     * as {@link PlayerSlots}; the view prices them, those past what is worn are empty; a sale takes from them. What is
     * not taken stays.
     */
    @GameTest(template = EMPTY)
    public static void recyclesFromTheRigAndTheBackpack(GameTestHelper h) {
        BlockPos rel = new BlockPos(1, 1, 1);
        h.setBlock(rel, Blocks.BARREL);
        BlockPos pos = h.absolutePos(rel);
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), pos);
        ServerPlayer player = TestPlayers.join(h);
        try {
            TestPlayers.run(h, "apoc_trade recycler place " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + SCRAP);
            TestGear.carrying(player, 4, 9);
            ItemStackHandler rig = TestGear.inside(player, GearQuery.RIG), pack = TestGear.inside(player, GearQuery.BACKPACK);
            rig.setStackInSlot(1, new ItemStack(Items.BRICK, 3));
            pack.setStackInSlot(8, new ItemStack(Items.BRICK, 2));
            pack.setStackInSlot(0, new ItemStack(Items.DIRT, 4));
            useBlock(player, h, pos);
            h.assertTrue(player.containerMenu instanceof RecyclerMenu, "the recycler did not open");
            RecyclerMenu menu = (RecyclerMenu) player.containerMenu;
            h.assertTrue(menu.slots.size() == PlayerSlots.COUNT && menu.carried().rigCells == 4 && menu.carried().packCells == 9,
                    "the menu has " + menu.slots.size() + " slots, " + menu.carried().rigCells + " of the rig's and " + menu.carried().packCells + " of the backpack's");
            h.assertTrue(menu.getSlot(PlayerSlots.RIG + 1).getItem().is(Items.BRICK) && menu.getSlot(PlayerSlots.BACKPACK + 8).getItem().is(Items.BRICK),
                    "the menu's slots are not the rig's and the backpack's");

            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            RecyclerView.STREAM_CODEC.encode(buf, menu.view());
            RecyclerView view = RecyclerView.STREAM_CODEC.decode(buf);
            h.assertTrue(view.slots().size() == PlayerSlots.COUNT, "the view has " + view.slots().size() + " slots");
            h.assertTrue(view.slot(PlayerSlots.RIG + 1).unit() == 5 && view.slot(PlayerSlots.BACKPACK + 8).unit() == 5, "the bricks in the rig and the backpack fetch "
                    + view.slot(PlayerSlots.RIG + 1) + ", " + view.slot(PlayerSlots.BACKPACK + 8));
            h.assertTrue(view.slot(PlayerSlots.BACKPACK).refusal() == RecyclerProfile.Refusal.NOT_TAKEN, "the dirt in the backpack is taken");
            h.assertTrue(view.slot(PlayerSlots.RIG + 4).refusal() == RecyclerProfile.Refusal.EMPTY && view.slot(PlayerSlots.BACKPACK + 9).refusal() == RecyclerProfile.Refusal.EMPTY,
                    "a slot past the rig's or the backpack's is not empty");

            TradePayloads.handle(player, new TradePayloads.Recycle(menu.containerId, List.of(PlayerSlots.RIG + 1, PlayerSlots.BACKPACK + 8, PlayerSlots.BACKPACK), 25));
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 25, "5 bricks at 5 should pay 25, have " + Wallet.get().balance(player.getUUID()));
            h.assertTrue(rig.getStackInSlot(1).isEmpty() && pack.getStackInSlot(8).isEmpty(), "the sold bricks are still there");
            h.assertTrue(pack.getStackInSlot(0).getCount() == 4, "the refused dirt went");

            // The packet carries as many of the player's slots as there are, and no more.
            List<Integer> all = new java.util.ArrayList<>();
            for (int i = 0; i < PlayerSlots.COUNT; i++) all.add(i);
            FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer());
            TradePayloads.Recycle.STREAM_CODEC.encode(out, new TradePayloads.Recycle(1, all, 0));
            h.assertTrue(TradePayloads.Recycle.STREAM_CODEC.decode(out).slots().size() == PlayerSlots.COUNT, "a sale of every slot did not come through");
            h.assertTrue(Recycling.validSlots(List.of(0, PlayerSlots.COUNT - 1)) && !Recycling.validSlots(List.of(PlayerSlots.COUNT))
                    && !Recycling.validSlots(List.of(PlayerSlots.RIG, PlayerSlots.RIG)), "the slots a sale may name are wrong");
        } finally {
            TestGear.carrying(player, 0, 0);
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The menu closes when the operator removes the point. */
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
            h.assertTrue(player.containerMenu.stillValid(player), "the screen should stay open beside the point");
            TestPlayers.run(h, "apoc_trade points remove " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
            h.assertTrue(TradePoints.get(player.server).at(at).isEmpty(), "the command did not remove the point");
            h.assertFalse(player.containerMenu.stillValid(player), "the screen should close once the point is gone");
            TradePayloads.handle(player, new TradePayloads.Recycle(player.containerMenu.containerId, List.of(), 0));
        } catch (RuntimeException e) {
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
            throw e;
        }
        // The player's own tick closes the screen.
        h.runAfterDelay(2, () -> {
            try {
                h.assertTrue(player.containerMenu == player.inventoryMenu, "the screen is still open: " + player.containerMenu);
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
            Inventory inv = player.getInventory();
            inv.setItem(9, new ItemStack(Items.BRICK, 3));
            Recycling.Result first = Recycling.sell(player, scrap(h), List.of(9), 10);
            h.assertTrue(first.outcome() == Recycling.Outcome.SOLD && first.paid() == 10, "under a cap of 12 two ingots (10) should sell: " + first);
            h.assertTrue(inv.getItem(9).getCount() == 1, "one ingot should be left over the cap");

            now[0] += 20L * 60 * 1000; // 23:50, the same day
            Recycling.Result second = Recycling.sell(player, scrap(h), List.of(9), 0);
            h.assertTrue(second.outcome() == Recycling.Outcome.CAP_REACHED, "2 left under the cap cannot buy a 5 ingot: " + second);
            h.assertTrue(inv.getItem(9).getCount() == 1, "nothing should be taken over the cap");

            now[0] += 20L * 60 * 1000; // 00:10, past the server's midnight
            Recycling.Result nextDay = Recycling.sell(player, scrap(h), List.of(9), 5);
            h.assertTrue(nextDay.outcome() == Recycling.Outcome.SOLD && nextDay.paid() == 5, "the cap starts again after midnight: " + nextDay);
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 15, "expected 15 in all, have " + Wallet.get().balance(player.getUUID()));
        } finally {
            TradeConfig.override(null);
            TradeClock.override(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * A sale goes through only at the total the screen showed: if the cap (or the items, or the prices) changed
     * meanwhile, nothing is sold and the view is sent again.
     */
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
            player.getInventory().setItem(9, new ItemStack(Items.BRICK, 3));
            // The screen shows 15; then the cap drops to 10 before the button is pressed.
            TradeConfig.override(TradeConfig.Rules.DEFAULT.withRecyclerDailyCap(10));
            Recycling.Result stale = menu.recycle(List.of(9), 15);
            h.assertTrue(stale.outcome() == Recycling.Outcome.CHANGED, "a sale went through at a total the screen never showed: " + stale);
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 0 && player.getInventory().getItem(9).getCount() == 3, "nothing should change");

            menu.refresh();
            h.assertTrue(menu.view().capLeft() == 10, "the view should show the new cap");
            Recycling.Result r = menu.recycle(List.of(9), 10);
            h.assertTrue(r.outcome() == Recycling.Outcome.SOLD && Wallet.get().balance(player.getUUID()) == 10, "the new total (10) should sell: " + r);
            h.assertTrue(player.getInventory().getItem(9).getCount() == 1, "two ingots should be sold");
        } finally {
            TradeConfig.override(null);
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Slots out of range (past the inventory's, the rig's and the backpack's) or named twice sell nothing, whatever the
     * total says.
     */
    @GameTest(template = EMPTY)
    public static void badSlotsSellNothing(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            player.getInventory().setItem(9, new ItemStack(Items.BRICK, 3));
            Recycling.Result twice = Recycling.sell(player, scrap(h), List.of(9, 9), 30);
            h.assertTrue(twice.outcome() == Recycling.Outcome.BAD_SLOTS, "a slot named twice would be paid twice: " + twice);
            for (int bad : new int[] {-1, PlayerSlots.COUNT, PlayerSlots.COUNT + 4}) {
                Recycling.Result r = Recycling.sell(player, scrap(h), List.of(bad), 0);
                h.assertTrue(r.outcome() == Recycling.Outcome.BAD_SLOTS, "slot " + bad + " is not the player's: " + r);
            }
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 0 && player.getInventory().getItem(9).getCount() == 3, "something was sold");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The view carries every slot's quote across the wire unchanged. */
    @GameTest(template = EMPTY)
    public static void viewSurvivesTheWire(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            player.getInventory().setItem(0, new ItemStack(Items.BRICK, 2));
            player.getInventory().setItem(1, new ItemStack(Items.DIRT, 2));
            RecyclerView view = RecyclerView.build(player, SCRAP, scrap(h));
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            RecyclerView.STREAM_CODEC.encode(buf, view);
            RecyclerView back = RecyclerView.STREAM_CODEC.decode(buf);
            h.assertTrue(back.slots().equals(view.slots()) && back.cap() == view.cap() && back.capLeft() == view.capLeft(), "the view changed on the wire");
            h.assertTrue(back.slots().size() == PlayerSlots.COUNT, "a quote for each of the player's slots: " + back.slots().size());
            RecyclerView missing = RecyclerView.build(player, ApocTrade.id("gametest/no_such_profile"), null);
            h.assertTrue(missing.missing() && missing.slot(0).refusal() == RecyclerProfile.Refusal.NOT_TAKEN, "a missing profile takes nothing");
        } finally {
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
            player.getInventory().setItem(9, new ItemStack(Items.BRICK, 2));
            Recycling.Result r = Recycling.sell(player, scrap(h), List.of(9), 10);
            h.assertTrue(r.outcome() == Recycling.Outcome.REFUSED && r.reason().isPresent(), "the sale should be refused with the rule's reason: " + r);
            h.assertTrue(player.getInventory().getItem(9).getCount() == 2, "a refused sale took items");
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
            player.getInventory().setItem(9, new ItemStack(Items.BRICK, 1));
            Recycling.Result r = Recycling.sell(player, scrap(h), List.of(9), 5);
            h.assertTrue(r.outcome() == Recycling.Outcome.FAILED, "paying 5 into an account 3 short of full should fail: " + r);
            h.assertTrue(player.getInventory().getItem(9).getCount() == 1, "an unpaid sale took the ingot");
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
