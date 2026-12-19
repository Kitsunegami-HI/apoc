package dev.apoc.trade.service;

import dev.apoc.trade.compat.GunMods;
import dev.apoc.trade.shelf.Seller;
import dev.apoc.trade.shelf.ShelfTrade;
import dev.apoc.trade.shelf.ShelfView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** A service done to a thing the player has: in the inventory, worn, or in the off hand; a row's slot is where it is. */
public interface ItemService extends MerchantService {
    /** Whether there is anything to do to {@code stack}. */
    boolean applies(ItemStack stack);

    /** The money it costs to do it to {@code stack}. */
    long price(ItemStack stack);

    /** What will come of it, in lines. */
    default List<Component> outcome(ItemStack stack) {
        return List.of();
    }

    void apply(ServerPlayer player, ItemStack stack);

    /** A row for each thing in {@code player}'s inventory it applies to. */
    @Override
    default List<ServiceView> offers(ServerPlayer player, Seller seller) {
        List<ServiceView> out = new ArrayList<>();
        Inventory inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            if (!applies(stack)) continue;
            long price = price(stack);
            ShelfView.Price paying = ShelfView.price(player, Service.costs(price));
            out.add(new ServiceView(id(), slot, outcome(stack), price, paying.lines(), paying.reason(), Optional.empty()));
        }
        return out;
    }

    @Override
    default Optional<Component> serve(ServerPlayer player, Seller seller, int slot, long expected) {
        return serve(player, slot, expected);
    }

    /** Does it to what {@code player}'s inventory slot {@code slot} holds, for {@code expected} (what the screen showed); why not, if not. */
    default Optional<Component> serve(ServerPlayer player, int slot, long expected) {
        Optional<Component> refused = MerchantService.refused(player);
        if (refused.isPresent()) return refused;
        Inventory inv = player.getInventory();
        ItemStack stack = slot < 0 || slot >= inv.getContainerSize() ? ItemStack.EMPTY : inv.getItem(slot);
        if (!applies(stack) || price(stack) != expected) return Optional.of(Component.translatable("apoc_trade.recycler.changed"));
        Optional<Component> unpaid = ShelfTrade.pay(player, Service.costs(expected), "service " + id());
        if (unpaid.isPresent()) return unpaid;
        apply(player, stack);
        inv.setChanged();
        return Optional.empty();
    }

    @Override
    default Component doneTo(ServerPlayer player, int slot) {
        Inventory inv = player.getInventory();
        return GunMods.name(slot < 0 || slot >= inv.getContainerSize() ? ItemStack.EMPTY : inv.getItem(slot));
    }
}
