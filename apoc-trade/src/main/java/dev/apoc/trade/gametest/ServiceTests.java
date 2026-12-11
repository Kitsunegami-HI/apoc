package dev.apoc.trade.gametest;

import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeMilestones;
import dev.apoc.trade.merchant.MerchantProfile;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.service.GunRepair;
import dev.apoc.trade.service.MerchantService;
import dev.apoc.trade.service.Service;
import dev.apoc.trade.service.ServiceView;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.wallet.Accounts;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What merchants do for money, at the default prices. */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class ServiceTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation GUILD = ApocTrade.id("gametest/guild");
    /** Where a helmet is worn. */
    private static final int HEAD = 39;

    private static void with(GameTestHelper h, Consumer<ServerPlayer> test) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 1000, ApocTrade.id("gametest"));
            test.accept(player);
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    private static long money(ServerPlayer player) {
        return Accounts.get(player.server).total(player.getUUID());
    }

    private static Holder<Enchantment> enchantment(GameTestHelper h, ResourceKey<Enchantment> key) {
        return h.getLevel().registryAccess().holderOrThrow(key);
    }

    /** Mended for a share of what it is worth, half as much again the second time. */
    @GameTest(template = EMPTY)
    public static void mendingGetsDearer(GameTestHelper h) {
        with(h, player -> {
            ItemStack plate = new ItemStack(Items.IRON_CHESTPLATE);
            h.assertFalse(Service.REPAIR.applies(plate), "a whole chestplate needs mending");
            player.getInventory().setItem(3, plate);
            // Eight ingots at 4 and the work make 33.6: half worn, two fifths of half of that.
            for (long price : new long[] {7, 11, 14}) {
                plate.setDamageValue(plate.getMaxDamage() / 2);
                h.assertTrue(Service.REPAIR.price(plate) == price, "half of it should cost " + price + ", not " + Service.REPAIR.price(plate));
                long before = money(player);
                h.assertTrue(Service.REPAIR.serve(player, 3, price - 1).isPresent() && plate.isDamaged(), "mended for less");
                h.assertTrue(Service.REPAIR.serve(player, 3, price).isEmpty() && !plate.isDamaged(), "not mended");
                h.assertTrue(money(player) == before - price, "it cost " + (before - money(player)));
            }
        });
    }

    /** What the player cannot pay, what is not there, what another mod refuses: nothing is done, and nothing paid. */
    @GameTest(template = EMPTY)
    public static void servicesAreRefused(GameTestHelper h) {
        with(h, player -> {
            ItemStack sword = new ItemStack(Items.IRON_SWORD);
            sword.setDamageValue(100);
            player.getInventory().setItem(3, sword);
            long price = Service.REPAIR.price(sword);
            Wallet.get().withdraw(player.getUUID(), 1001 - price, ApocTrade.id("gametest"));
            h.assertTrue(Service.REPAIR.serve(player, 3, price).isPresent(), "mended for " + (price - 1));
            for (int slot : new int[] {-1, 2, 41, 1000}) h.assertTrue(Service.REPAIR.serve(player, slot, 0).isPresent(), "mended what is in slot " + slot);
            TestRules.refuse(player.getUUID());
            Wallet.get().deposit(player.getUUID(), 1, ApocTrade.id("gametest"));
            h.assertTrue(Service.REPAIR.serve(player, 3, price).isPresent(), "refused, yet mended");
            h.assertTrue(money(player) == price && sword.getDamageValue() == 100, "something was done");
        });
    }

    /** The anvil starts over; enchantments come off into a book, all but the curses; those go last. */
    @GameTest(template = EMPTY)
    public static void enchantedThingsAreSeenTo(GameTestHelper h) {
        with(h, player -> {
            ItemStack sword = new ItemStack(Items.IRON_SWORD);
            Holder<Enchantment> sharpness = enchantment(h, Enchantments.SHARPNESS), unbreaking = enchantment(h, Enchantments.UNBREAKING),
                    vanishing = enchantment(h, Enchantments.VANISHING_CURSE);
            sword.enchant(sharpness, 3);
            sword.enchant(unbreaking, 1);
            sword.enchant(vanishing, 1);
            sword.set(DataComponents.REPAIR_COST, 7);
            player.getInventory().setItem(0, sword);

            h.assertTrue(Service.ANVIL.serve(player, 0, 21).isEmpty() && sword.getOrDefault(DataComponents.REPAIR_COST, 0) == 0, "the anvil still costs more");
            h.assertTrue(Service.DISENCHANT.serve(player, 0, 40).isEmpty(), "four levels should cost 40, not " + Service.DISENCHANT.price(sword));
            var left = sword.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
            h.assertTrue(left.size() == 1 && left.getLevel(vanishing) == 1, "left on it: " + left);
            ItemStack book = player.getInventory().getItem(1);
            var stored = book.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
            h.assertTrue(book.is(Items.ENCHANTED_BOOK) && stored.size() == 2 && stored.getLevel(sharpness) == 3 && stored.getLevel(unbreaking) == 1, "in the book: " + stored);
            h.assertFalse(Service.DISENCHANT.applies(sword) || Service.DISENCHANT.applies(book), "more comes off");
            h.assertTrue(Service.UNCURSE.serve(player, 0, 60).isEmpty() && !sword.isEnchanted(), "still cursed");
            h.assertTrue(money(player) == 1000 - 21 - 40 - 60, "it cost " + (1000 - money(player)));
        });
    }

    /** At the merchant's: the helmet stuck on the player's head is on the list, the packet frees it, and it counts as trade. */
    @GameTest(template = EMPTY)
    public static void servicesGoThroughTheMenu(GameTestHelper h) {
        with(h, player -> {
            ItemStack helmet = new ItemStack(Items.IRON_HELMET);
            helmet.enchant(enchantment(h, Enchantments.BINDING_CURSE), 1);
            helmet.setDamageValue(50);
            player.setItemSlot(EquipmentSlot.HEAD, helmet);
            ShelfMenu.open(player, ApocTrade.id("gametest/rations"), Optional.of(GUILD), Optional.empty(), List.of(Service.UNCURSE), p -> true);
            ShelfMenu menu = (ShelfMenu) player.containerMenu;
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            ShelfView.STREAM_CODEC.encode(buf, menu.view());
            List<ServiceView> shown = ShelfView.STREAM_CODEC.decode(buf).services().orElseThrow();
            h.assertTrue(shown.size() == 1 && shown.get(0).slot() == HEAD && shown.get(0).price() == 60 && shown.get(0).wanting().isEmpty(), "shown: " + shown);

            menu.serve(Service.REPAIR.id(), HEAD, Service.REPAIR.price(helmet));
            h.assertTrue(helmet.getDamageValue() == 50, "it did what it does not do");
            h.assertFalse(TestPlayers.has(player, TradeMilestones.TRADE), "that was no trade");
            TradePayloads.receive(player, new TradePayloads.Serve(menu.containerId, Service.UNCURSE.id(), HEAD, 60));
            h.assertFalse(helmet.isEnchanted(), "still cursed");
            h.assertTrue(money(player) == 940 && Trust.get(player.server).traded(player.getUUID(), GUILD) == 60, "paid " + (1000 - money(player)));
            h.assertTrue(TestPlayers.has(player, TradeMilestones.TRADE), "no advancement for the first trade");
        });
    }

    /** At the merchant's: a gun is repaired as far as it goes, for a share of what it is worth, and goes less far from then on. */
    @GameTest(template = EMPTY)
    public static void gunsAreRepaired(GameTestHelper h) {
        with(h, player -> {
            GunRepair repair = new GunRepair(0.25, 0.4);
            ItemStack gun = TestGuns.rifle(0.25, 1);
            player.getInventory().setItem(3, gun);
            player.getInventory().setItem(4, TestGuns.rifle(1, 1));
            player.getInventory().setItem(5, TestGuns.rifle(0.5, 0.5));
            ShelfMenu.open(player, ApocTrade.id("gametest/rations"), Optional.of(GUILD), Optional.empty(), List.of(repair), p -> true);
            ShelfMenu menu = (ShelfMenu) player.containerMenu;
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
            ShelfView.STREAM_CODEC.encode(buf, menu.view());
            List<ServiceView> shown = ShelfView.STREAM_CODEC.decode(buf).services().orElseThrow();
            // It gets 0.6 back, and loses a quarter of that off what it can have.
            h.assertTrue(shown.size() == 1 && shown.get(0).slot() == 3 && shown.get(0).price() == 72, "three fifths of two fifths of 300 is 72: " + shown);
            h.assertTrue(shown.get(0).outcome().equals(List.of(Component.translatable("apoc_trade.service.gun_repair.left", "25%", "85%"),
                    Component.translatable("apoc_trade.service.gun_repair.most", "100%", "85%"))), "shown: " + shown.get(0).outcome());

            menu.serve("gun_repair", 3, 71);
            h.assertTrue(money(player) == 1000 && GunWear.get().left(gun) == 0.25, "repaired for less");
            TradePayloads.receive(player, new TradePayloads.Serve(menu.containerId, "gun_repair", 3, 72));
            h.assertTrue(Math.abs(GunWear.get().left(gun) - 0.85) < 1e-9 && Math.abs(GunWear.get().most(gun) - 0.85) < 1e-9, "it has " + GunWear.get().left(gun));
            h.assertTrue(money(player) == 928 && Trust.get(player.server).traded(player.getUUID(), GUILD) == 72, "paid " + (1000 - money(player)));
            h.assertFalse(repair.applies(gun), "it goes further");

            GunWear.get().wearTo(gun, 0.35);
            h.assertTrue(repair.price(gun) == 48, "two fifths of two fifths of 300 is 48, not " + repair.price(gun));
            ItemStack unheardOf = TestGuns.worn(new ItemStack(Items.DEBUG_STICK), 0, 1);
            h.assertTrue(repair.price(unheardOf) == 1, "a gun nobody knows the worth of costs " + repair.price(unheardOf));
            h.assertFalse(repair.applies(new ItemStack(Items.IRON_SWORD)) || repair.applies(ItemStack.EMPTY), "it repairs what is no gun");
        });
    }

    /** The better a merchant repairs guns, the more it asks. */
    @GameTest(template = EMPTY)
    public static void merchantsRepairGuns(GameTestHelper h) {
        GunRepair before = null;
        for (String id : new String[] {"smith", "mechanic", "military"}) {
            List<MerchantService> services = MerchantProfile.LOADER.get(ApocTrade.id(id)).orElseThrow().services();
            GunRepair now = (GunRepair) services.stream().filter(s -> s instanceof GunRepair).findFirst().orElseThrow();
            h.assertTrue(before == null || now.loss() < before.loss() && now.rate() > before.rate(), id + " repairs like " + now);
            before = now;
        }
        h.succeed();
    }
}
