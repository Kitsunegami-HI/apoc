package dev.apoc.trade.gametest;

import dev.apoc.lib.data.Rewards;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.point.TradeIcon;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.wallet.TradeRewards;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

    /** The views draw money with the scrip: a price in money, and a reward that pays money. */
    @GameTest(template = EMPTY)
    public static void viewsShowMoneyAsScrip(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            ShelfView view = ShelfView.build(player, ShelfTests.RATIONS, Shelf.LOADER.get(ShelfTests.RATIONS).orElseThrow(), 1);
            ShelfView.OfferView bread = view.offers().stream().filter(o -> o.key().equals("bread")).findFirst().orElseThrow();
            h.assertTrue(bread.costs().size() == 1 && bread.costs().get(0).kind() == ShelfView.CostKind.MONEY
                    && bread.costs().get(0).icon().is(TradeIcon.BALANCE.asItem()), "the bread's price is money, drawn as scrip: " + bread.costs());
            ShelfView.OfferView buyback = view.offers().stream().filter(o -> o.key().equals("buyback")).findFirst().orElseThrow();
            h.assertTrue(buyback.rewards().size() == 1 && buyback.rewards().get(0).icon().is(TradeIcon.BALANCE.asItem()),
                    "the buy-back pays money, drawn as scrip: " + buyback.rewards());
        } finally {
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
}
