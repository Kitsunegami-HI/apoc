package dev.apoc.trade.service;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.shelf.ShelfTrade;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** What a merchant does to a thing for money: a {@link Service}, or {@link GunRepair}. */
public interface MerchantService {
    /** The action posted as a {@link PlayerActionEvent} before a service. */
    ResourceLocation ACTION = ApocTrade.id("service");

    /** What it goes by: a merchant does no two of the same. */
    String id();

    /** Whether it is done at all, with the mods there are. */
    default boolean available() {
        return true;
    }

    /** Whether there is anything to do to {@code stack}. */
    boolean applies(ItemStack stack);

    /** The money it costs to do it to {@code stack}. */
    long price(ItemStack stack);

    /** What will come of it, in lines. */
    default List<Component> outcome(ItemStack stack) {
        return List.of();
    }

    void apply(ServerPlayer player, ItemStack stack);

    static Component title(String id) {
        return Component.translatable("apoc_trade.service." + id);
    }

    /** Does it to what {@code player}'s inventory slot {@code slot} holds, for {@code expected} (what the screen showed); why not, if not. */
    default Optional<Component> serve(ServerPlayer player, int slot, long expected) {
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        if (check.isCanceled()) return Optional.of(Optional.ofNullable(check.reason()).orElse(Component.translatable("apoc_trade.refused")));
        Inventory inv = player.getInventory();
        ItemStack stack = slot < 0 || slot >= inv.getContainerSize() ? ItemStack.EMPTY : inv.getItem(slot);
        if (!applies(stack) || price(stack) != expected) return Optional.of(Component.translatable("apoc_trade.recycler.changed"));
        Optional<Component> unpaid = ShelfTrade.pay(player, Service.costs(expected), "service " + id());
        if (unpaid.isPresent()) return unpaid;
        apply(player, stack);
        inv.setChanged();
        return Optional.empty();
    }
}
