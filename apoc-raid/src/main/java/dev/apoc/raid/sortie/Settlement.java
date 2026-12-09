package dev.apoc.raid.sortie;

import dev.apoc.lib.data.Reward;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Settling a sortie the player extracted from (design doc: core loop). The intel in their inventory stamped with the
 * sortie is settled: each item with a {@link Intel.Definition} is used up and its reward granted once per item (through
 * the lib's {@link Reward}, so apoc-trade's unlocks and money work the same way); intel without one stays, its stamp
 * cleared. What they carry stays with them. The summary lists both, with the kills and the time it took.
 */
public final class Settlement {
    /** At most this many stacks of what was carried home go in the summary. */
    public static final int MAX_LISTED = 36;

    private Settlement() {}

    public static SortieSummary settle(ServerPlayer player, Sortie sortie, ResourceLocation method) {
        Inventory inventory = player.getInventory();
        List<ItemStack> intel = new ArrayList<>();
        List<Reward> rewards = new ArrayList<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!Intel.stampedWith(stack, sortie.id())) continue;
            ItemStack settled = stack.copy();
            settled.remove(Intel.STAMP.get());
            merge(intel, settled);
            Intel.Definition definition = Intel.definitionOf(stack).orElse(null);
            if (definition == null) {
                stack.remove(Intel.STAMP.get());
            } else {
                for (int n = 0; n < stack.getCount(); n++) rewards.add(definition.reward());
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        // Granted after the walk through the inventory, which a reward may add to.
        for (Reward reward : rewards) reward.grant(player);
        List<ItemStack> carried = new ArrayList<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) carried.add(inventory.getItem(i));
        return new SortieSummary(SortieSummary.Outcome.EXTRACTED, method, duration(player.server, sortie), sortie.kills(), listed(carried),
                intel, Optional.empty());
    }

    /** Game ticks from the sortie's start until now. */
    static long duration(MinecraftServer server, Sortie sortie) {
        return Math.max(0, server.overworld().getGameTime() - sortie.startedAt());
    }

    /**
     * {@code stacks} as a summary lists them: copies, those of the same item and components put together into stacks no
     * bigger than the item stacks to (a count over 99 would run into the slot beside it), at most {@link #MAX_LISTED}.
     */
    static List<ItemStack> listed(List<ItemStack> stacks) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack stack : stacks) if (!stack.isEmpty()) merge(out, stack.copy());
        return out.size() > MAX_LISTED ? new ArrayList<>(out.subList(0, MAX_LISTED)) : out;
    }

    /** Adds {@code stack} to {@code into}: onto stacks of the same item and components while they have room, the rest after. */
    private static void merge(List<ItemStack> into, ItemStack stack) {
        for (ItemStack s : into) {
            if (stack.isEmpty()) return;
            if (s.getCount() < s.getMaxStackSize() && ItemStack.isSameItemSameComponents(s, stack)) {
                int moved = Math.min(stack.getCount(), s.getMaxStackSize() - s.getCount());
                s.grow(moved);
                stack.shrink(moved);
            }
        }
        if (!stack.isEmpty()) into.add(stack);
    }
}
