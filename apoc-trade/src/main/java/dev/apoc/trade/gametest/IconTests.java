package dev.apoc.trade.gametest;

import dev.apoc.lib.data.Rewards;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.point.TradeIcon;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.recycler.RecyclerMenu;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.wallet.TradeRewards;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The scrip icons: registered as apoc-trade's own items and the ones the trade point screens are drawn with. */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class IconTests {
    private static final String EMPTY = "gametest/empty";

    @GameTest(template = EMPTY)
    public static void iconsAreOwnItems(GameTestHelper h) {
        for (TradeIcon icon : TradeIcon.values()) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(icon.asItem());
            h.assertTrue(id.equals(ApocTrade.id("icon_" + icon.iconName())), icon + " is registered as " + id);
            h.assertTrue(new ItemStack(icon).is(Tags.Items.HIDDEN_FROM_RECIPE_VIEWERS), icon + " should be hidden from recipe viewers");
            h.assertTrue(new ItemStack(icon).getMaxStackSize() == 1, icon + " should not stack");
        }
        h.succeed();
    }

    /** The recycler's bottom row: emblem, today's limit, the sell button (greyed with nothing to sell), the balance. */
    @GameTest(template = EMPTY)
    public static void recyclerDrawsIcons(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        GlobalPos at = place(h, TradePoints.Kind.RECYCLER, RecyclerTests.SCRAP);
        try {
            RecyclerMenu menu = (RecyclerMenu) open(h, player, at);
            assertIcon(h, menu, RecyclerMenu.POINT, TradeIcon.POINT);
            assertIcon(h, menu, RecyclerMenu.INFO, TradeIcon.INFO);
            assertIcon(h, menu, RecyclerMenu.BALANCE, TradeIcon.BALANCE);
            assertIcon(h, menu, RecyclerMenu.SELL, TradeIcon.UNAVAILABLE);
            for (int slot : new int[] {20, 21, 23, 24, 25}) assertFiller(h, menu, slot);
            menu.input().setItem(0, new ItemStack(Items.IRON_INGOT, 2));
            assertIcon(h, menu, RecyclerMenu.SELL, TradeIcon.SELL);
        } finally {
            TradePoints.get(player.server).remove(at);
            TestPlayers.leave(player);
        }

        ServerPlayer other = TestPlayers.join(h);
        GlobalPos lost = place(h, TradePoints.Kind.RECYCLER, ApocTrade.id("gametest/no_such_profile"));
        try {
            assertIcon(h, open(h, other, lost), RecyclerMenu.SELL, TradeIcon.MISSING);
        } finally {
            TradePoints.get(other.server).remove(lost);
            TestPlayers.leave(other);
        }
        h.succeed();
    }

    /** The shelf's bottom row: emblem, restock, balance; the page buttons only where there is a page to go to. */
    @GameTest(template = EMPTY)
    public static void shelfDrawsIcons(GameTestHelper h) {
        List<Shelf.Offer> many = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            many.add(new Shelf.Offer(Optional.of("stick" + i), Optional.empty(), List.of(),
                    new Rewards.Give(new ItemStack(Items.STICK)), Optional.of(1), Optional.empty()));
        }
        ResourceLocation big = ApocTrade.id("gametest/big");
        Shelf.LOADER.replace(big, new Shelf(Optional.empty(), 60, many));
        ServerPlayer player = TestPlayers.join(h);
        GlobalPos at = place(h, TradePoints.Kind.SHELF, ShelfTests.RATIONS);
        GlobalPos pages = place(h, TradePoints.Kind.SHELF, big, new BlockPos(3, 1, 1));
        GlobalPos lost = place(h, TradePoints.Kind.SHELF, ApocTrade.id("gametest/no_such_shelf"), new BlockPos(1, 1, 3));
        try {
            // Rations shows 4 offers: two rows, the second the bottom row.
            AbstractContainerMenu rations = open(h, player, at);
            assertIcon(h, rations, 9, TradeIcon.POINT);
            assertIcon(h, rations, 13, TradeIcon.RESTOCK);
            assertIcon(h, rations, 17, TradeIcon.BALANCE);
            for (int slot : new int[] {10, 11, 12, 14, 15, 16}) assertFiller(h, rations, slot);
            player.closeContainer();

            // 50 offers: six rows, 45 to a page.
            AbstractContainerMenu paged = open(h, player, pages);
            assertFiller(h, paged, 48);
            assertIcon(h, paged, 50, TradeIcon.NEXT);
            paged.clicked(50, 0, ClickType.PICKUP, player);
            assertIcon(h, paged, 48, TradeIcon.PREVIOUS);
            assertFiller(h, paged, 50);
            player.closeContainer();

            assertIcon(h, open(h, player, lost), 0, TradeIcon.MISSING);
        } finally {
            Shelf.LOADER.replace(big, null);
            for (GlobalPos p : List.of(at, pages, lost)) TradePoints.get(player.server).remove(p);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** An offer that pays money and names no icon shows the scrip, named for what it pays, not as the balance. */
    @GameTest(template = EMPTY)
    public static void moneyOfferShowsMoneyIcon(GameTestHelper h) {
        Shelf.Offer buyBack = new Shelf.Offer(Optional.empty(), Optional.empty(), List.of(),
                new Rewards.All(List.of(new TradeRewards.Money(4, ApocTrade.id("gametest")), new TradeRewards.Money(3, ApocTrade.id("gametest")))),
                Optional.of(1), Optional.empty());
        ItemStack icon = buyBack.iconStack();
        h.assertTrue(icon.is(TradeIcon.BALANCE.asItem()), "a money offer without an icon should show the scrip");
        Component name = icon.get(DataComponents.ITEM_NAME);
        h.assertTrue(name != null && name.getContents() instanceof TranslatableContents t && t.getKey().equals("apoc_trade.shelf.pays"),
                "the scrip should be named for what the offer pays, is " + name);
        h.assertTrue(name.getString().contains("7"), "the name should carry the 7 paid in all: " + name.getString());
        h.succeed();
    }

    private static GlobalPos place(GameTestHelper h, TradePoints.Kind kind, ResourceLocation id) {
        return place(h, kind, id, new BlockPos(1, 1, 1));
    }

    private static GlobalPos place(GameTestHelper h, TradePoints.Kind kind, ResourceLocation id, BlockPos rel) {
        h.setBlock(rel, Blocks.STONE);
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(rel));
        TradePoints.get(h.getLevel().getServer()).set(at, new TradePoints.Point(kind, id));
        return at;
    }

    private static AbstractContainerMenu open(GameTestHelper h, ServerPlayer player, GlobalPos at) {
        player.moveTo(Vec3.atCenterOf(at.pos()).add(0, 1, 0));
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at.pos()), Direction.UP, at.pos(), false);
        player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        h.assertTrue(player.containerMenu != player.inventoryMenu, "the point at " + at.pos() + " did not open");
        return player.containerMenu;
    }

    private static void assertIcon(GameTestHelper h, AbstractContainerMenu menu, int slot, TradeIcon icon) {
        ItemStack stack = menu.getSlot(slot).getItem();
        h.assertTrue(stack.is(icon.asItem()), "slot " + slot + " should show " + icon + ", shows " + stack);
    }

    private static void assertFiller(GameTestHelper h, AbstractContainerMenu menu, int slot) {
        assertIcon(h, menu, slot, TradeIcon.FILLER);
        h.assertTrue(menu.getSlot(slot).getItem().has(DataComponents.HIDE_TOOLTIP), "the filler in slot " + slot + " should have no tooltip");
    }
}
