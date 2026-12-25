package dev.apoc.trade.commission;

import dev.apoc.lib.service.GearQuery;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/** What a player has on them that can be handed in: the inventory, the off hand, the rig and the backpack; not what they wear. */
final class Carried {
    private Carried() {}

    static int count(ServerPlayer player, Predicate<ItemStack> which) {
        int n = 0;
        for (NonNullList<ItemStack> list : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack s : list) if (!s.isEmpty() && which.test(s)) n += s.getCount();
        }
        IItemHandlerModifiable worn = GearQuery.get().carried(player);
        for (int i = 0; i < worn.getSlots(); i++) {
            ItemStack s = worn.getStackInSlot(i);
            if (!s.isEmpty() && which.test(s)) n += s.getCount();
        }
        return n;
    }

    /** Takes up to {@code most} of them; returns how many. */
    static int take(ServerPlayer player, Predicate<ItemStack> which, int most) {
        int left = most;
        for (NonNullList<ItemStack> list : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack s : list) {
                if (left <= 0) break;
                if (s.isEmpty() || !which.test(s)) continue;
                int some = Math.min(left, s.getCount());
                s.shrink(some);
                left -= some;
            }
        }
        IItemHandlerModifiable worn = GearQuery.get().carried(player);
        for (int i = 0; i < worn.getSlots() && left > 0; i++) {
            ItemStack s = worn.getStackInSlot(i);
            if (!s.isEmpty() && which.test(s)) left -= worn.extractItem(i, left, false).getCount();
        }
        player.getInventory().setChanged();
        return most - left;
    }
}
