package dev.apoc.gear.loadout;

import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Atomically unloads a chest rig or backpack — both the emptied carrier itself and every stack inside it — into any
 * open external storage container (personal warehouse, chests, barrels, delivery machines, ground backpacks) that has
 * enough free space. If even one item does not fit, nothing is moved and the carrier stays untouched.
 */
public final class CarrierDump {
    public static final ResourceLocation ACTION = ApocGear.id("dump_carrier");
    /** Smallest carrier has 4 slots; external storage containers (hoppers, chests, warehouses, ground packs) have >= 4. */
    private static final int MIN_STORAGE_SLOTS = 4;

    private CarrierDump() {}

    /**
     * Writable external storage slots of {@code menu}, excluding player inventory slots, worn {@link CarrierSlot}s,
     * crafting grids, and output slots. Empty unless at least {@link #MIN_STORAGE_SLOTS} active slots accept an empty
     * carrier (filtering out workstations and read-only search/corpse menus without cross-mod imports).
     */
    public static List<Slot> storageSlots(AbstractContainerMenu menu, Player player) {
        if (menu == player.inventoryMenu || menu instanceof InventoryMenu || menu instanceof LoadoutMenu) return List.of();
        if (menu.getClass().getName().startsWith("dev.apoc.companion.")) return List.of();
        ItemStack probe = ApocGear.DAYPACK.toStack();
        List<Slot> slots = new ArrayList<>();
        for (Slot slot : menu.slots) {
            if (!slot.isActive()) continue;
            if (slot.container == player.getInventory()) continue;
            if (slot instanceof CarrierSlot || slot instanceof ResultSlot) continue;
            if (slot.container instanceof CraftingContainer) continue;
            if (slot.mayPlace(probe)) slots.add(slot);
        }
        return slots.size() >= MIN_STORAGE_SLOTS ? slots : List.of();
    }

    /** Whether {@code menu} is an open external storage container that can receive dumped rigs or backpacks. */
    public static boolean isExternalStorageMenu(AbstractContainerMenu menu, Player player) {
        return !storageSlots(menu, player).isEmpty();
    }

    /** Whether {@code carrierStack} (emptied) and every item inside it fit into {@code targetSlots}. */
    public static boolean canDump(List<Slot> targetSlots, ItemStack carrierStack) {
        return !targetSlots.isEmpty() && Carrier.of(carrierStack) != null && simulate(targetSlots, carrierStack) != null;
    }

    /**
     * Atomically deposits {@code carrierStack} (emptied) and all of its inner stacks into {@code targetSlots}. Returns
     * whether the transfer succeeded; if {@code false}, no slot in {@code targetSlots} is modified.
     */
    public static boolean tryDump(List<Slot> targetSlots, ItemStack carrierStack) {
        if (targetSlots.isEmpty() || Carrier.of(carrierStack) == null) return false;
        ItemStack[] next = simulate(targetSlots, carrierStack);
        if (next == null) return false;
        for (int i = 0; i < targetSlots.size(); i++) {
            Slot slot = targetSlots.get(i);
            if (!ItemStack.matches(slot.getItem(), next[i])) {
                slot.set(next[i]);
                slot.setChanged();
            }
        }
        return true;
    }

    /**
     * Unloads {@code player}'s worn rig or backpack of {@code kind} and dumps its emptied shell plus all contents into
     * their currently open external storage container. Not into one no longer valid (a chest broken, a ground backpack
     * gone, before the menu is closed at the player's tick), as a click into it is refused.
     */
    public static boolean dumpWorn(ServerPlayer player, Carrier.Kind kind) {
        if (!player.isAlive() || player.isSpectator() || !player.containerMenu.stillValid(player)) return false;
        if (!PlayerActionEvent.allowed(player, ACTION)) return false;
        Gear gear = Gear.of(player);
        gear.flush();
        GearSlot gearSlot = GearSlot.of(kind);
        ItemStack worn = gear.get(gearSlot);
        if (worn.isEmpty() || Carrier.of(worn) == null) return false;
        List<Slot> targets = storageSlots(player.containerMenu, player);
        if (!tryDump(targets, worn)) return false;
        gear.set(gearSlot, ItemStack.EMPTY);
        player.containerMenu.broadcastChanges();
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BUNDLE_DROP_CONTENTS, SoundSource.PLAYERS, 1.0F, 1.0F);
        return true;
    }

    /**
     * Simulates inserting {@code [emptiedCarrier, ...contents]} into a snapshot of {@code targetSlots}, merging into
     * compatible partial stacks before occupying empty slots. Returns the resulting slot array, or {@code null} if
     * space runs out.
     */
    private static @Nullable ItemStack[] simulate(List<Slot> targetSlots, ItemStack carrierStack) {
        List<ItemStack> deposit = new ArrayList<>();
        ItemStack emptied = carrierStack.copyWithCount(1);
        emptied.remove(DataComponents.CONTAINER);
        deposit.add(emptied);
        for (ItemStack inside : CarrierInventory.contents(carrierStack).nonEmptyItems()) {
            deposit.add(inside.copy());
        }

        ItemStack[] sim = new ItemStack[targetSlots.size()];
        for (int i = 0; i < targetSlots.size(); i++) {
            sim[i] = targetSlots.get(i).getItem().copy();
        }

        for (ItemStack item : deposit) {
            ItemStack rem = item.copy();
            if (rem.isStackable()) {
                for (int i = 0; i < targetSlots.size() && !rem.isEmpty(); i++) {
                    Slot slot = targetSlots.get(i);
                    if (sim[i].isEmpty() || !slot.isActive() || !slot.mayPlace(rem)) continue;
                    if (!ItemStack.isSameItemSameComponents(sim[i], rem)) continue;
                    int cap = Math.min(slot.getMaxStackSize(), rem.getMaxStackSize());
                    int room = cap - sim[i].getCount();
                    if (room <= 0) continue;
                    int move = Math.min(rem.getCount(), room);
                    sim[i].grow(move);
                    rem.shrink(move);
                }
            }
            for (int i = 0; i < targetSlots.size() && !rem.isEmpty(); i++) {
                Slot slot = targetSlots.get(i);
                if (!sim[i].isEmpty() || !slot.isActive() || !slot.mayPlace(rem)) continue;
                int cap = Math.min(slot.getMaxStackSize(), rem.getMaxStackSize());
                if (cap <= 0) continue;
                sim[i] = rem.split(Math.min(rem.getCount(), cap));
            }
            if (!rem.isEmpty()) return null;
        }
        return sim;
    }
}
