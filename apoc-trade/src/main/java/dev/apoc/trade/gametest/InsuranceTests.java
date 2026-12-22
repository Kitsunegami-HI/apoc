package dev.apoc.trade.gametest;

import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.insurance.Insurance;
import dev.apoc.trade.insurance.Insured;
import dev.apoc.trade.service.Insure;
import dev.apoc.trade.service.ServiceView;
import dev.apoc.trade.shelf.Seller;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.wallet.Accounts;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Insurance (design doc: trade, 保险). apoc-raid is not here: the tests tell of the corpses and sorties themselves. In
 * batches of their own: they put the ark ({@link TestArk#aboardIn}) and the terms where they want them.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class InsuranceTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation FARM = ApocTrade.id("gametest/farm");
    private static final Seller SELLER = Seller.of(Optional.of(FARM), Optional.empty(), List.of(Insure.INSTANCE));

    private InsuranceTests() {}

    private static Optional<?> insure(ServerPlayer player, int slot) {
        return Insure.INSTANCE.serve(player, SELLER, slot, Insure.price(player.getInventory().getItem(slot)));
    }

    /** {@code player} died for good, and left a corpse. */
    private static UUID dies(ServerPlayer player) {
        UUID corpse = UUID.randomUUID();
        NeoForge.EVENT_BUS.post(new CorpseEvent.Created(player.serverLevel(), BlockPos.ZERO, corpse, player.getUUID()));
        return corpse;
    }

    /** That corpse is gone, with {@code left} on it. */
    private static void gone(ServerPlayer player, UUID corpse, ItemStack... left) {
        NeoForge.EVENT_BUS.post(new CorpseEvent.Expired(player.serverLevel(), BlockPos.ZERO, corpse, player.getUUID(), List.of(left)));
    }

    private static ItemStack box(ItemStack... in) {
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(in)));
        return box;
    }

    private static int count(ServerPlayer player, Item item) {
        return player.getInventory().countItem(item);
    }

    /** What the terms are by default, and that they go by trust. */
    @GameTest(template = EMPTY)
    public static void theTermsGoByTrust(GameTestHelper h) {
        Insurance.Terms t = TradeConfig.insurance();
        h.assertTrue(t.equals(new Insurance.Terms(0.1, List.of(3, 5, 8, 12), List.of(0.5, 0.6, 0.7, 0.8))), "the terms are " + t);
        h.assertTrue(t.most(1) == 3 && t.most(4) == 12 && t.most(9) == 12 && t.chance(2) == 0.6 && t.chance(9) == 0.8, "the levels are read wrong");
        Insurance.Terms none = new Insurance.Terms(0.1, List.of(), List.of());
        h.assertTrue(none.most(1) == 0 && none.chance(1) == 0, "empty lists give something");
        h.succeed();
    }

    /**
     * Insured for a tenth of its worth, as many as the trust allows; what is worth nothing or stacks is not. With the
     * corpse gone it comes back aboard the ark and not before: what is insured, also from inside a box; a box empty; what
     * is not insured stays gone.
     */
    @GameTest(template = EMPTY, batch = "trade_insurance", timeoutTicks = 200)
    public static void insuredThingsComeBackAboard(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        Consumer<Void> done = v -> {
            Insurance.override(null);
            TestArk.aboardIn(null);
            TestPlayers.leave(player);
        };
        try {
            Insurance.override(new Insurance.Terms(0.1, List.of(1, 3), List.of(0.0, 1.0)));
            Wallet.get().deposit(player.getUUID(), 1000, ApocTrade.id("gametest"));
            Inventory inv = player.getInventory();
            inv.setItem(0, new ItemStack(Items.IRON_CHESTPLATE));
            inv.setItem(1, new ItemStack(Items.IRON_SWORD));
            inv.setItem(2, box(new ItemStack(Items.DIAMOND)));
            inv.setItem(3, new ItemStack(Items.DIAMOND, 5));
            inv.setItem(4, new ItemStack(Items.IRON_AXE));
            // Eight ingots at 4 and the work make 33.6.
            h.assertTrue(Insure.price(inv.getItem(0)) == 4 && Insure.price(inv.getItem(3)) == 0, "a chestplate costs " + Insure.price(inv.getItem(0)) + ", diamonds " + Insure.price(inv.getItem(3)));
            h.assertTrue(insure(player, 0).isEmpty(), "the first was not insured");
            h.assertTrue(insure(player, 1).isPresent(), "a second was, at the first level");
            Trust.get(player.server).add(player.getUUID(), FARM, 500);
            Insurance.get(player.server).insure(player, inv.getItem(1), 1);
            List<ServiceView> rows = Insure.INSTANCE.offers(player, SELLER);
            h.assertTrue(rows.stream().map(ServiceView::slot).toList().equals(List.of(2, 4)) && rows.get(0).wanting().isEmpty(), "still to insure: " + rows);
            h.assertTrue(insure(player, 2).isEmpty() && insure(player, 4).isPresent() && insure(player, 0).isPresent(), "a third is, a fourth and one insured already are not");
            h.assertTrue(Accounts.get(player.server).total(player.getUUID()) == 1000 - 4 - Insure.price(inv.getItem(2)), "it cost " + (1000 - Accounts.get(player.server).total(player.getUUID())));
            // What is worn in apoc-gear's slots is on the list by itself.
            ItemStack worn = new ItemStack(Items.GOLDEN_HELMET);
            TestGear.glasses(player, worn);
            ServiceView row = Insure.INSTANCE.offers(player, SELLER).stream().filter(r -> !r.worn().isEmpty()).findFirst().orElseThrow();
            h.assertTrue(ItemStack.matches(row.worn(), worn) && row.wanting().isPresent(), "worn: " + row);
            Trust.get(player.server).add(player.getUUID(), FARM, -500);
            Insurance.override(new Insurance.Terms(0.1, List.of(4), List.of(1.0)));
            h.assertTrue(Insure.INSTANCE.serve(player, SELLER, row.slot(), row.price()).isEmpty() && worn.has(Insured.TYPE), "what is worn was not insured");
            Wallet.get().deposit(player.getUUID(), row.price(), ApocTrade.id("gametest"));
            // The chestplate was insured at the first level, with no chance.
            inv.getItem(0).set(Insured.TYPE, new Insured(player.getUUID(), Insurance.get(player.server).period(player.getUUID()), 1));
            NeoForge.EVENT_BUS.post(new SortieEvent.Start(player, UUID.randomUUID(), BlockPos.ZERO));
            ItemStack plate = inv.getItem(0).copy(), sword = inv.getItem(1).copy(), box = box(new ItemStack(Items.DIAMOND), sword);
            box.set(Insured.TYPE, inv.getItem(2).get(Insured.TYPE));
            ItemStack axe = inv.getItem(4).copy();
            inv.clearContent();
            UUID corpse = dies(player);
            h.assertTrue(Insurance.get(player.server).insured(player.getUUID()) == 0 && !Insurance.get(player.server).covers(player.getUUID(), plate), "the policy goes on after his death");
            gone(player, corpse, plate, box, axe);
            gone(player, corpse, plate);
        } catch (Throwable t) {
            done.accept(null);
            throw t;
        }
        h.runAfterDelay(45, () -> {
            boolean early = !player.getInventory().isEmpty();
            TestArk.aboardIn(h.getLevel().dimension());
            if (early) done.accept(null);
            h.assertFalse(early, "handed over away from the ark");
        });
        h.runAfterDelay(90, () -> {
            try {
                Inventory inv = player.getInventory();
                h.assertTrue(count(player, Items.IRON_CHESTPLATE) == 1 && count(player, Items.IRON_SWORD) == 1 && count(player, Items.SHULKER_BOX) == 1, "back: " + inv.items);
                h.assertTrue(count(player, Items.DIAMOND) == 0 && count(player, Items.IRON_AXE) == 0, "what was not insured is back: " + inv.items);
                for (ItemStack s : inv.items) {
                    h.assertFalse(s.has(Insured.TYPE), s + " is insured still");
                    if (s.is(Items.SHULKER_BOX)) h.assertFalse(dev.apoc.lib.data.Contents.any(s), "the box is not empty");
                }
            } finally {
                done.accept(null);
            }
            h.succeed();
        });
    }

    /**
     * Extracting ends it: a corpse he leaves later covers nothing of it. Someone else's insured thing on his corpse is
     * not his to get back. With no chance, nothing comes back, and he is told once. What waits is kept with the world.
     */
    @GameTest(template = EMPTY, batch = "trade_insurance_ends", timeoutTicks = 100)
    public static void itEndsWithTheSortie(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            Insurance data = Insurance.get(player.server);
            UUID id = player.getUUID();
            ItemStack plate = new ItemStack(Items.IRON_CHESTPLATE);
            data.insure(player, plate, 1);
            h.assertTrue(data.covers(id, plate) && data.insured(id) == 1, "not insured");
            NeoForge.EVENT_BUS.post(new SortieEvent.Start(player, UUID.randomUUID(), BlockPos.ZERO));
            NeoForge.EVENT_BUS.post(new SortieEvent.Extract(player, UUID.randomUUID(), ApocTrade.id("gametest")));
            h.assertTrue(!data.covers(id, plate) && data.insured(id) == 0, "it goes on after the extraction");
            ItemStack sword = new ItemStack(Items.IRON_SWORD), helmet = new ItemStack(Items.IRON_HELMET), theirs = new ItemStack(Items.IRON_BOOTS);
            data.insure(player, sword, 1);
            data.insure(player, helmet, 0);
            theirs.set(Insured.TYPE, new Insured(UUID.randomUUID(), data.period(id), 1));
            UUID corpse = dies(player);
            gone(player, corpse, plate, sword, helmet, theirs);
            Insurance read = Insurance.load(data.save(new CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess());
            h.assertTrue(read.period(id) == data.period(id), "the policy's number was lost with a restart");
            player.server.overworld().getDataStorage().set("apoc_trade_insurance", read);
            TestArk.aboardIn(h.getLevel().dimension());
        } catch (Throwable t) {
            TestArk.aboardIn(null);
            TestPlayers.leave(player);
            throw t;
        }
        h.runAfterDelay(45, () -> {
            boolean right = count(player, Items.IRON_SWORD) == 1 && player.getInventory().items.stream().filter(s -> !s.isEmpty()).count() == 1;
            String has = player.getInventory().items.toString();
            TestArk.aboardIn(null);
            TestPlayers.leave(player);
            h.assertTrue(right, "back: " + has);
            h.succeed();
        });
    }
}
