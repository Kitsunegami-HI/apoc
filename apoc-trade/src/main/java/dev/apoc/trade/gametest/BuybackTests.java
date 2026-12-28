package dev.apoc.trade.gametest;

import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.buyback.Arbitrage;
import dev.apoc.trade.buyback.Buyback;
import dev.apoc.trade.buyback.BuybackList;
import dev.apoc.trade.buyback.BuybackView;
import dev.apoc.trade.buyback.Market;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.point.PlayerSlots;
import dev.apoc.trade.recycler.RecyclerProfile;
import dev.apoc.trade.recycler.Recycling;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.wallet.Accounts;
import io.netty.buffer.Unpooled;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * What merchants buy. The list used is {@code data/apoc_trade/apoc_trade/buyback/gametest/market.json}: iron and copper
 * at 10 in a group full at 100, and swords at 20. It is everyone's, so each test starts with the groups empty.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class BuybackTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation MARKET = ApocTrade.id("gametest/market");
    private static final ResourceLocation GUILD = ApocTrade.id("gametest/farm");
    private static final long HOUR = 3_600_000;

    /** Runs {@code test} with the clock stopped. */
    private static void at(GameTestHelper h, int year, java.util.function.Consumer<ServerPlayer> test) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            clock(year, 0);
            Market.get(player.server).clear();
            test.accept(player);
        } finally {
            TradeClock.override(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    private static void clock(int year, int hour) {
        long now = (100L + year) * 365 * 24 * HOUR + hour * HOUR;
        TradeClock.override(() -> now);
    }

    private static BuybackView view(ServerPlayer player) {
        return Buyback.view(player, MARKET).orElseThrow();
    }

    /** Sells slot {@code slot} for what it fetches now. */
    private static Recycling.Result sell(ServerPlayer player, int slot) {
        return Buyback.sell(player, MARKET, List.of(slot), quote(player, slot));
    }

    private static long quote(ServerPlayer player, int slot) {
        return view(player).sale(List.of(slot), s -> player.getInventory().getItem(s).getCount()).money();
    }

    /** The more is sold the less it fetches, for the whole group, until it is full; it empties over the day. */
    @GameTest(template = EMPTY)
    public static void pricesFallAndRecover(GameTestHelper h) {
        at(h, 1, player -> {
            var inv = player.getInventory();
            inv.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
            inv.setItem(1, new ItemStack(Items.COPPER_INGOT, 1));
            h.assertTrue(quote(player, 1) == 10, "a copper ingot should fetch 10, not " + quote(player, 1));
            // 10, 9.4, 8.8 ... 4.6: ten of them fill it.
            Recycling.Result r = sell(player, 0);
            h.assertTrue(r.outcome() == Recycling.Outcome.SOLD && r.taken() == 10 && r.paid() == 73, "ten ingots for 73, not " + r);
            h.assertTrue(inv.getItem(0).getCount() == 54 && Accounts.get(player.server).total(player.getUUID()) == 73, "the sale went wrong");
            h.assertTrue(view(player).isFull(0) && quote(player, 0) == 0 && quote(player, 1) == 0, "the group should be full, copper too");
            h.assertTrue(sell(player, 1).outcome() == Recycling.Outcome.NOTHING && inv.getItem(1).getCount() == 1, "a full group took copper");
            clock(1, 12);
            h.assertTrue(quote(player, 1) == 7, "half empty after half a day, it should fetch 7, not " + quote(player, 1));
            clock(1, 24);
            h.assertTrue(quote(player, 1) == 10, "a day later it should be empty, at 10, not " + quote(player, 1));
        });
    }

    /** Without a price, half of what it is worth; a group whose conditions are not met is not there. */
    @GameTest(template = EMPTY)
    public static void pricesComeFromTheValues(GameTestHelper h) {
        at(h, 6, player -> {
            BuybackView view = view(player);
            h.assertTrue(view.groups().size() == 4, "a group for a mod that is not there: " + view.groups());
            BuybackView.Line coal = view.lines().stream().filter(l -> l.icon().is(Items.COAL)).findFirst().orElseThrow();
            h.assertTrue(coal.price() == 0.5, "coal at 1 fetches " + coal.price());
            player.getInventory().setItem(0, new ItemStack(Items.COAL, 10));
            Recycling.Result r = sell(player, 0);
            h.assertTrue(r.paid() == 4 && r.taken() == 10, "ten coal, falling a little, should fetch 4: " + r);
            // Guns: each for what it is worth, worn as it is; the list says no price.
            BuybackView.Line guns = view.lines().stream().filter(l -> l.icon().is(Items.STRUCTURE_VOID)).findFirst().orElseThrow();
            h.assertTrue(guns.price() == 0, "guns at " + guns.price());
            player.getInventory().setItem(1, TestGuns.rifle(0.5, 0.8));
            h.assertTrue(quote(player, 1) == 75 || guns.urgent(), "half of half of 300 is 75, not " + quote(player, 1));
        });
    }

    /** A worn thing fetches its share; what the screen did not show is not sold; another mod can refuse. */
    @GameTest(template = EMPTY)
    public static void salesAreAsShown(GameTestHelper h) {
        at(h, 2, player -> {
            ItemStack sword = new ItemStack(Items.IRON_SWORD);
            sword.setDamageValue(sword.getMaxDamage() / 2);
            player.getInventory().setItem(0, sword);
            player.getInventory().setItem(1, new ItemStack(Items.DIRT));
            h.assertTrue(quote(player, 0) == 10, "half a sword at 20 is 10, not " + quote(player, 0));
            h.assertTrue(Buyback.sell(player, MARKET, List.of(0), 11).outcome() == Recycling.Outcome.CHANGED, "it sold for more than it fetches");
            h.assertTrue(Buyback.sell(player, MARKET, List.of(0, 0), 20).outcome() == Recycling.Outcome.BAD_SLOTS, "one slot sold twice");
            h.assertTrue(sell(player, 1).outcome() == Recycling.Outcome.NOTHING, "dirt is not on the list");
            TestRules.refuse(player.getUUID());
            h.assertTrue(sell(player, 0).outcome() == Recycling.Outcome.REFUSED && !player.getInventory().getItem(0).isEmpty(), "refused, yet it sold");
        });
    }

    /** It goes through the merchant's menu and packet, and earns the faction's trust. */
    @GameTest(template = EMPTY)
    public static void sellsThroughTheMerchantsMenu(GameTestHelper h) {
        at(h, 3, player -> {
            player.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT, 2));
            ShelfMenu.open(player, ApocTrade.id("gametest/rations"), Optional.of(GUILD), Optional.of(MARKET), List.of(), p -> true);
            ShelfMenu menu = (ShelfMenu) player.containerMenu;
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            ShelfView.STREAM_CODEC.encode(buf, menu.view());
            BuybackView shown = ShelfView.STREAM_CODEC.decode(buf).buyback().orElseThrow();
            long money = shown.sale(List.of(0), s -> player.getInventory().getItem(s).getCount()).money();
            h.assertTrue(money == 19, "10 and 9.4 is 19, not " + money);
            TradePayloads.receive(player, new TradePayloads.Recycle(menu.containerId, List.of(0), money));
            h.assertTrue(player.getInventory().getItem(0).isEmpty(), "the ingots did not sell");
            h.assertTrue(Trust.get(player.server).traded(player.getUUID(), GUILD) == 19, "no trust for it");
        });
    }

    /**
     * The rig and the backpack the player wears (lib 1.39.0 {@code CarriedSlots}; apoc-gear is stood in for,
     * {@link TestGear}) are sold from as the inventory is: the merchant's menu has their slots after the inventory's,
     * the view prices them as the same thing in the inventory, and the sale takes from them and pays.
     */
    @GameTest(template = EMPTY)
    public static void sellsFromTheRigAndTheBackpack(GameTestHelper h) {
        at(h, 9, player -> {
            TestGear.carrying(player, 8, 18);
            try {
                ItemStackHandler rig = TestGear.inside(player, GearQuery.RIG), pack = TestGear.inside(player, GearQuery.BACKPACK);
                rig.setStackInSlot(2, new ItemStack(Items.IRON_INGOT, 3));
                pack.setStackInSlot(5, new ItemStack(Items.COPPER_INGOT, 2));
                player.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT, 1));
                player.getInventory().setItem(1, new ItemStack(Items.COPPER_INGOT, 1));
                ShelfMenu.open(player, ApocTrade.id("gametest/rations"), Optional.of(GUILD), Optional.of(MARKET), List.of(), p -> true);
                ShelfMenu menu = (ShelfMenu) player.containerMenu;
                h.assertTrue(menu.slots.size() == PlayerSlots.COUNT && menu.carried().rig == PlayerSlots.RIG && menu.carried().pack == PlayerSlots.BACKPACK
                        && menu.carried().rigCells == 8 && menu.carried().packCells == 18, "the merchant's menu has " + menu.slots.size() + " slots");
                RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
                ShelfView.STREAM_CODEC.encode(buf, menu.view());
                BuybackView shown = ShelfView.STREAM_CODEC.decode(buf).buyback().orElseThrow();
                h.assertTrue(shown.slots().size() == PlayerSlots.COUNT, "the view prices " + shown.slots().size() + " slots");
                h.assertTrue(shown.slots().get(PlayerSlots.RIG + 2).equals(shown.slots().get(0)) && shown.slots().get(PlayerSlots.BACKPACK + 5).equals(shown.slots().get(1)),
                        "iron and copper in the rig and the backpack fetch other than in the pockets");
                h.assertTrue(!shown.slots().get(PlayerSlots.RIG + 8).bought() && !shown.slots().get(PlayerSlots.BACKPACK).bought(), "an empty slot is bought");
                List<Integer> picked = List.of(PlayerSlots.RIG + 2, PlayerSlots.BACKPACK + 5);
                long money = shown.sale(picked, s -> PlayerSlots.get(player, s).getCount()).money();
                h.assertTrue(money > 0, "three iron and two copper ingots fetch nothing");
                TradePayloads.receive(player, new TradePayloads.Recycle(menu.containerId, picked, money));
                h.assertTrue(rig.getStackInSlot(2).isEmpty() && pack.getStackInSlot(5).isEmpty(), "the ingots did not sell: "
                        + rig.getStackInSlot(2) + ", " + pack.getStackInSlot(5));
                h.assertTrue(Accounts.get(player.server).total(player.getUUID()) == money, "the sale paid "
                        + Accounts.get(player.server).total(player.getUUID()) + ", not " + money);
                h.assertTrue(player.getInventory().getItem(0).getCount() == 1 && player.getInventory().getItem(1).getCount() == 1, "what was not picked sold");
                h.assertTrue(Buyback.sell(player, MARKET, List.of(PlayerSlots.RIG + 8), 0).outcome() == Recycling.Outcome.NOTHING
                        && Buyback.sell(player, MARKET, List.of(PlayerSlots.COUNT), 0).outcome() == Recycling.Outcome.BAD_SLOTS, "a slot past them sold");
            } finally {
                TestGear.carrying(player, 0, 0);
            }
        });
    }

    /** A recycler leaves what merchants buy to them. */
    @GameTest(template = EMPTY)
    public static void recyclersLeaveItToMerchants(GameTestHelper h) {
        RecyclerProfile scrap = RecyclerProfile.LOADER.get(RecyclerProfile.DEFAULT).orElseThrow();
        h.assertTrue(scrap.appraise(new ItemStack(Items.IRON_INGOT)).refusal() == RecyclerProfile.Refusal.LISTED, "it took iron");
        h.assertTrue(scrap.appraise(new ItemStack(Items.BRICK)).taken(), "it refused a brick");
        h.succeed();
    }

    /**
     * A few things a day are wanted urgently, for more: the same for everyone, others another day, never what is sold.
     */
    @GameTest(template = EMPTY)
    public static void urgentThingsChangeDaily(GameTestHelper h) {
        at(h, 4, player -> {
            Set<String> seen = new HashSet<>();
            for (int day = 0; day < 10; day++) {
                clock(4, 24 * day);
                StringBuilder today = new StringBuilder();
                int n = 0;
                for (ResourceLocation id : BuybackList.LOADER.entries().keySet().stream().sorted().toList()) {
                    for (BuybackView.Line line : Buyback.view(player, id).orElseThrow().lines()) {
                        if (!line.urgent()) continue;
                        n++;
                        today.append(id).append(line.icon()).append(line.price());
                        for (Shelf shelf : Shelf.LOADER.entries().values()) {
                            h.assertFalse(shelf.offers().stream().anyMatch(o -> o.goods().stream().anyMatch(s -> s.is(line.icon().getItem()))),
                                    line.icon() + " is on a shelf");
                        }
                    }
                }
                h.assertTrue(n == TradeConfig.rules().market().urgent(), n + " things are urgent");
                seen.add(today.toString());
            }
            h.assertTrue(seen.size() > 1, "the same things are urgent every day: " + seen);
        });
    }

    /** How full the groups are is kept with the world. */
    @GameTest(template = EMPTY)
    public static void marketIsKept(GameTestHelper h) {
        at(h, 5, player -> {
            Market market = Market.get(player.server);
            market.add(MARKET, "metal", 100, 30);
            Market again = Market.load(market.save(new CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess());
            h.assertTrue(again.fill(MARKET, "metal", 100) == 30, "kept as " + again.fill(MARKET, "metal", 100));
        });
    }

    /**
     * While a disaster is on, merchants pay as much more for what it makes wanted as the shelves ask, and nothing more for the
     * rest; a sale at the price shown before it came does not go through. (The GameTest data doubles iron for a storm.)
     */
    @GameTest(template = EMPTY, batch = "trade_disaster_prices")
    public static void disastersRaiseWhatIsPaid(GameTestHelper h) {
        at(h, 9, player -> {
            ResourceLocation storm = ApocTrade.id("gametest/storm");
            player.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT));
            player.getInventory().setItem(1, new ItemStack(Items.COPPER_INGOT));
            long calm = quote(player, 0);
            try {
                NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(player.server, storm, DisasterEvent.Phase.CALM, DisasterEvent.Phase.WARNING, 1));
                BuybackView.Line iron = view(player).lines().stream().filter(l -> l.icon().is(Items.IRON_INGOT)).findFirst().orElseThrow();
                h.assertTrue(calm == 10 && quote(player, 0) == 20 && iron.price() == 20, "iron fetches " + quote(player, 0) + " in the storm, " + calm + " before, shown at " + iron.price());
                h.assertTrue(quote(player, 1) == 10, "copper fetches " + quote(player, 1) + " in the storm");
                h.assertTrue(Buyback.sell(player, MARKET, List.of(0), calm).outcome() == Recycling.Outcome.CHANGED, "sold at the price before the storm");
            } finally {
                NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(player.server, storm, DisasterEvent.Phase.EASING, DisasterEvent.Phase.CALM, 1));
            }
            h.assertTrue(quote(player, 0) == 10, "iron still fetches " + quote(player, 0) + " once calm");
        });
    }

    /** Nothing that ships can be bought, or made from what is bought, and sold for more: not even in a disaster, bought before it. */
    @GameTest(template = EMPTY)
    public static void thereIsNoFreeMoney(GameTestHelper h) {
        List<String> loops = Arbitrage.find(h.getLevel().getServer(), id -> !id.getPath().startsWith("gametest/"));
        h.assertTrue(loops.isEmpty(), loops.size() + " loops:\n" + String.join("\n", loops));
        h.succeed();
    }

    /** And if there were, it would be found: logs at 1 make eight sticks at 1. */
    @GameTest(template = EMPTY)
    public static void freeMoneyIsFound(GameTestHelper h) {
        List<String> loops = Arbitrage.find(h.getLevel().getServer(), id -> id.getPath().equals("gametest/loop"));
        h.assertTrue(loops.stream().anyMatch(l -> l.startsWith("minecraft:stick ")), "not found: " + loops);
        h.succeed();
    }
}
