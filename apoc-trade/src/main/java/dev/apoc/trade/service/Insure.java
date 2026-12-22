package dev.apoc.trade.service;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.trade.compat.GunMods;
import dev.apoc.trade.insurance.Insurance;
import dev.apoc.trade.shelf.Seller;
import dev.apoc.trade.shelf.ShelfTrade;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.value.Values;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Insurance, {@code "insure"} among a merchant's services ({@link Insurance}): any one thing that does not stack and is
 * worth something, for a share of what it is worth as worn as it is (a rig or a backpack without what is in it). How many
 * at once, and how likely each comes back, goes by how far the merchant's faction trusts the player. What he wears in
 * apoc-gear's slots is insured as he wears it. Only where players leave corpses (apoc-raid).
 */
public final class Insure implements MerchantService {
    public static final String ID = "insure";
    public static final Insure INSTANCE = new Insure();
    public static final Codec<Insure> CODEC = Codec.STRING.comapFlatMap(
            s -> ID.equals(s) ? DataResult.success(INSTANCE) : DataResult.error(() -> "No such service: " + s), t -> ID);

    /** A row's slot, for what is worn in apoc-gear's: from here on, in {@link GearQuery}'s order. */
    private static final int WORN = 1000;

    private Insure() {}

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return ApocServices.present(CorpseQuery.KEY);
    }

    /** What insuring {@code stack} costs; 0 for what is not insured. */
    public static long price(ItemStack stack) {
        if (stack.isEmpty() || stack.getMaxStackSize() > 1) return 0;
        double worth = Values.each(stack) * Values.left(stack);
        return worth <= 0 ? 0 : Math.max(1, (long) Math.ceil(worth * Insurance.terms().premium() - 1e-6));
    }

    private static int level(ServerPlayer player, Seller seller) {
        return seller.faction().map(f -> Trust.level(player, f)).orElse(1);
    }

    /** Why no more is insured, if it is not: as many as the policy covers are. */
    private static Optional<Component> full(ServerPlayer player, Seller seller) {
        int most = Insurance.terms().most(level(player, seller));
        return Insurance.get(player.server).insured(player.getUUID()) < most ? Optional.empty()
                : Optional.of(Component.translatable("apoc_trade.service.insure.full", most));
    }

    /** A row for each thing in {@code player}'s inventory that can be insured and is not. */
    @Override
    public List<ServiceView> offers(ServerPlayer player, Seller seller) {
        Insurance insurance = Insurance.get(player.server);
        Insurance.Terms terms = Insurance.terms();
        int level = level(player, seller);
        List<Component> outcome = List.of(
                Component.translatable("apoc_trade.service.insure.chance", Math.round(terms.chance(level) * 100) + "%"),
                Component.translatable("apoc_trade.service.insure.count", insurance.insured(player.getUUID()), terms.most(level)));
        Optional<Component> full = full(player, seller);
        List<ServiceView> out = new ArrayList<>();
        Inventory inv = player.getInventory();
        for (int slot : IntStream.concat(IntStream.range(0, inv.getContainerSize()), IntStream.range(WORN, WORN + GearQuery.SLOTS)).toArray()) {
            ItemStack stack = at(player, slot);
            long price = price(stack);
            if (price == 0 || insurance.covers(player.getUUID(), stack)) continue;
            ShelfView.Price paying = ShelfView.price(player, Service.costs(price));
            out.add(new ServiceView(ID, slot, outcome, price, paying.lines(), full.or(paying::reason), Optional.empty(), slot < WORN ? ItemStack.EMPTY : stack.copy()));
        }
        return out;
    }

    @Override
    public Optional<Component> serve(ServerPlayer player, Seller seller, int slot, long expected) {
        Optional<Component> refused = MerchantService.refused(player).or(() -> full(player, seller));
        if (refused.isPresent()) return refused;
        ItemStack stack = at(player, slot);
        Insurance insurance = Insurance.get(player.server);
        if (price(stack) == 0 || price(stack) != expected || insurance.covers(player.getUUID(), stack)) {
            return Optional.of(Component.translatable("apoc_trade.recycler.changed"));
        }
        double chance = Insurance.terms().chance(level(player, seller));
        Optional<Component> unpaid = ShelfTrade.pay(player, Service.costs(expected), "service " + ID);
        if (unpaid.isPresent()) return unpaid;
        insurance.insure(player, stack, chance);
        if (slot >= WORN) GearQuery.get().changed(player);
        else player.getInventory().setChanged();
        return Optional.empty();
    }

    private static ItemStack at(ServerPlayer player, int slot) {
        if (slot >= WORN && slot < WORN + GearQuery.SLOTS) return GearQuery.get().worn(player).get(slot - WORN);
        Inventory inv = player.getInventory();
        return slot < 0 || slot >= inv.getContainerSize() ? ItemStack.EMPTY : inv.getItem(slot);
    }

    @Override
    public Component doneTo(ServerPlayer player, int slot) {
        return GunMods.name(at(player, slot));
    }
}
