package dev.apoc.raid.gametest;

import dev.apoc.lib.service.GearQuery;
import dev.apoc.raid.Worn;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;

/** apoc-gear as raid's GameTests need it (none is on their server): four slots that take anything, and nine slots carried. */
final class StandInGear implements GearQuery {
    final Map<UUID, ItemStack[]> worn = new HashMap<>();
    final Map<UUID, ItemStackHandler> carried = new HashMap<>();

    /** Answers for apoc-gear (raid's {@link Worn}) until {@link #remove}. */
    static StandInGear install() {
        StandInGear stand = new StandInGear();
        Worn.standIn(stand);
        return stand;
    }

    static void remove() {
        Worn.standIn(null);
    }

    ItemStack[] slots(LivingEntity wearer) {
        return worn.computeIfAbsent(wearer.getUUID(), id -> {
            ItemStack[] slots = new ItemStack[SLOTS];
            Arrays.fill(slots, ItemStack.EMPTY);
            return slots;
        });
    }

    @Override
    public List<ItemStack> worn(LivingEntity wearer) {
        return List.of(slots(wearer));
    }

    @Override
    public IItemHandlerModifiable carried(LivingEntity wearer) {
        return carried.computeIfAbsent(wearer.getUUID(), id -> new ItemStackHandler(9));
    }

    @Override
    public List<ItemStack> takeOff(LivingEntity wearer) {
        ItemStack[] slots = slots(wearer);
        List<ItemStack> off = new ArrayList<>(List.of(slots));
        Arrays.fill(slots, ItemStack.EMPTY);
        return off;
    }

    @Override
    public ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack) {
        ItemStack[] slots = slots(wearer);
        if (!slots[slot].isEmpty()) return stack;
        slots[slot] = stack.split(1);
        return stack;
    }
}
