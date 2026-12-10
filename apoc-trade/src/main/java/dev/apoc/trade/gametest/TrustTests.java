package dev.apoc.trade.gametest;

import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Costs;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.data.Rewards;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfTrade;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.trust.TrustCondition;
import dev.apoc.trade.wallet.TradeRewards;
import java.util.List;
import java.util.Optional;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The factions' trust: what earns it, what it opens, and that it is kept. */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class TrustTests {
    private static final String EMPTY = "gametest/empty";
    /** 500, 2000 and 6000 for levels 2, 3 and 4, like {@link #CLINIC}. */
    private static final ResourceLocation FARM = ApocTrade.id("gametest/farm");
    private static final ResourceLocation CLINIC = ApocTrade.id("gametest/clinic");
    private static final ResourceLocation SHELF = ApocTrade.id("gametest/trust");

    private static Shelf.Offer offer(String id, long price, Reward reward, int trust, String lockedText) {
        Optional<Condition> condition = trust > 1 ? Optional.of(new TrustCondition(FARM, trust)) : Optional.empty();
        return new Shelf.Offer(Optional.of(id), Optional.empty(), List.of(new Costs.Money(price)), reward, Optional.empty(), condition,
                Optional.empty(), Optional.ofNullable(lockedText).map(Component::literal));
    }

    private static final Reward BREAD = new Rewards.Give(new ItemStack(Items.BREAD));

    private static ShelfMenu open(ServerPlayer player, Optional<ResourceLocation> faction) {
        ShelfMenu.open(player, SHELF, faction, Optional.empty(), List.of(), p -> true);
        return (ShelfMenu) player.containerMenu;
    }

    /** Money traded at a faction's merchant, paid or earned, raises its trust and no other's; at a plain shelf, none. */
    @GameTest(template = EMPTY)
    public static void tradingEarnsTrust(GameTestHelper h) {
        Shelf.Offer sell = new Shelf.Offer(Optional.of("sell"), Optional.empty(), List.of(new Costs.Items(Ingredient.of(Items.ROTTEN_FLESH), 1)),
                new TradeRewards.Money(7, ApocTrade.id("gametest")), Optional.of(64), Optional.empty());
        Shelf.LOADER.replace(SHELF, new Shelf(Optional.empty(), 60, List.of(offer("buy", 10, BREAD, 1, null), sell)));
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 1000, ApocTrade.id("gametest"));
            player.getInventory().add(new ItemStack(Items.ROTTEN_FLESH, 3));
            Trust trust = Trust.get(player.server);

            ShelfMenu plain = open(player, Optional.empty());
            h.assertTrue(plain.buy(plain.generation(), "buy", 1).outcome() == ShelfTrade.Outcome.BOUGHT, "the plain shelf did not sell");
            h.assertTrue(trust.traded(player.getUUID(), FARM) == 0, "a plain shelf earned trust");

            ShelfMenu menu = open(player, Optional.of(FARM));
            menu.buy(menu.generation(), "buy", 3);
            menu.buy(menu.generation(), "sell", 2);
            h.assertTrue(trust.traded(player.getUUID(), FARM) == 44, "3 x 10 paid and 2 x 7 earned is 44, not " + trust.traded(player.getUUID(), FARM));
            menu.buy(menu.generation(), "buy", 64);
            menu.buy(menu.generation(), "buy", 64);
            h.assertTrue(trust.traded(player.getUUID(), FARM) == 684, "a purchase that failed earned trust: " + trust.traded(player.getUUID(), FARM));
            h.assertTrue(Trust.level(player, FARM) == 2, "684 of the farm's 500 is level 2, not " + Trust.level(player, FARM));
            h.assertTrue(trust.traded(player.getUUID(), CLINIC) == 0 && Trust.level(player, CLINIC) == 1, "the clinic heard of it");
        } finally {
            Shelf.LOADER.replace(SHELF, null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** An offer that takes more trust is greyed with what it takes (or its locked text), and sells once trusted. */
    @GameTest(template = EMPTY)
    public static void trustOpensOffers(GameTestHelper h) {
        Shelf.LOADER.replace(SHELF, new Shelf(Optional.empty(), 60, List.of(offer("second", 10, BREAD, 2, null), offer("third", 10, BREAD, 3, "Not yet"))));
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 100, ApocTrade.id("gametest"));
            ShelfMenu menu = open(player, Optional.of(FARM));
            ShelfView.OfferView second = menu.view().offers().get(0);
            h.assertTrue(second.status() == ShelfView.Status.LOCKED && second.reason().equals(Optional.of(new TrustCondition(FARM, 2).wanting())),
                    "untrusted, it should say what it takes: " + second);
            h.assertTrue(menu.view().offers().get(1).reason().equals(Optional.of(Component.literal("Not yet"))), "the locked text comes first");
            h.assertTrue(menu.buy(menu.generation(), "second", 1).outcome() == ShelfTrade.Outcome.LOCKED, "it sold to a stranger");
            h.assertTrue(menu.view().trust().isPresent(), "the view does not show the trust");

            Trust.get(player.server).add(player.getUUID(), FARM, 500);
            menu.refresh();
            h.assertTrue(menu.view().offers().get(0).status() == ShelfView.Status.OK, "trusted, it should sell: " + menu.view());
            h.assertTrue(menu.view().offers().get(1).status() == ShelfView.Status.LOCKED, "level 2 is not level 3");
            h.assertTrue(menu.buy(menu.generation(), "second", 1).outcome() == ShelfTrade.Outcome.BOUGHT, "it did not sell");
        } finally {
            Shelf.LOADER.replace(SHELF, null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Levels start at 1 and rise at each step of the faction's data; the condition reads as data. */
    @GameTest(template = EMPTY)
    public static void levelsFollowTheData(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            h.assertTrue(Trust.level(player, FARM) == 1 && Trust.level(player, ApocTrade.id("gametest/nobody")) == 1, "everyone starts at 1");
            int[] levels = {1, 2, 2, 3, 4, 4};
            long[] more = {499, 1, 1499, 1, 4000, 9999};
            for (int i = 0; i < levels.length; i++) {
                Trust.get(player.server).add(player.getUUID(), FARM, more[i]);
                h.assertTrue(Trust.level(player, FARM) == levels[i],
                        Trust.get(player.server).traded(player.getUUID(), FARM) + " should be level " + levels[i] + ", not " + Trust.level(player, FARM));
            }
        } finally {
            TestPlayers.leave(player);
        }
        Condition condition = TestPlayers.parse(h, Condition.CODEC, "{\"type\": \"apoc_trade:trust\", \"faction\": \"" + FARM + "\", \"level\": 2}");
        h.assertTrue(condition.equals(new TrustCondition(FARM, 2)), "the condition read as " + condition);
        h.succeed();
    }

    /** Trust is kept with the world, through the player's death. */
    @GameTest(template = EMPTY)
    public static void trustIsKept(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        Trust trust = Trust.get(player.server);
        trust.add(player.getUUID(), FARM, 600);
        player.kill();
        h.assertTrue(Trust.level(player, FARM) == 2, "dying lost it");
        Trust again = Trust.load(trust.save(new CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess());
        h.assertTrue(again.traded(player.getUUID(), FARM) == 600, "saving lost it");
        TestPlayers.leave(player);
        h.succeed();
    }
}
