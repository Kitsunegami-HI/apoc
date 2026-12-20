package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.junit.jupiter.api.Test;

/** Lib 1.39.0: the rig's and the backpack's slots in another mod's menu, where they go and in what order things go in. */
class CarriedSlotsTest {
    /** apoc-gear as far as menus see it: a rig and a backpack of so many slots (0: none worn). */
    private static final class Wearing implements GearQuery {
        final ItemStackHandler rig, pack;

        Wearing(int rig, int pack) {
            this.rig = new ItemStackHandler(rig);
            this.pack = new ItemStackHandler(pack);
        }

        @Override
        public Slot carrierSlot(LivingEntity wearer, int carrier, int cell, int x, int y) {
            ItemStackHandler inside = carrier == RIG ? rig : pack;
            return cell < inside.getSlots() ? new SlotItemHandler(inside, cell, x, y) : ABSENT.carrierSlot(wearer, carrier, cell, x, y);
        }

        @Override
        public List<ItemStack> worn(LivingEntity wearer) {
            return ABSENT.worn(wearer);
        }

        @Override
        public IItemHandlerModifiable carried(LivingEntity wearer) {
            return ABSENT.carried(wearer);
        }

        @Override
        public List<ItemStack> takeOff(LivingEntity wearer) {
            return ABSENT.takeOff(wearer);
        }

        @Override
        public ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack) {
            return stack;
        }
    }

    /** A menu of {@code own} slots of its own, then the carriers'. */
    private static CarriedSlots menu(GearQuery gear, int own, List<Slot> slots) {
        SimpleContainer pockets = new SimpleContainer(own);
        for (int i = 0; i < own; i++) slots.add(new Slot(pockets, i, 0, 0));
        return CarriedSlots.add(gear, null, own, 162, slot -> {
            slots.add(slot);
            return slot;
        });
    }

    private static int active(List<Slot> slots, int from, int to) {
        return (int) slots.subList(from, to).stream().filter(Slot::isActive).count();
    }

    @Test
    void aRigAndABackpackMakeAColumnRightOfTheMenu() {
        List<Slot> slots = new ArrayList<>();
        CarriedSlots carried = menu(new Wearing(8, 18), 45, slots);
        assertEquals(45, carried.rig);
        assertEquals(45 + 12, carried.pack);
        assertEquals(45 + 12 + 36, carried.end);
        assertEquals(carried.end, slots.size());
        assertEquals(8, carried.rigCells);
        assertEquals(18, carried.packCells);
        assertEquals(8, active(slots, carried.rig, carried.pack));
        assertEquals(18, active(slots, carried.pack, carried.end));
        // Right of the menu's 162 pixels by 8; the rig four to a row under its name, the backpack nine to a row under its.
        assertEquals(170, carried.x);
        assertEquals(0, carried.rigLabelY);
        assertEquals(11 + 2 * 18 + 4, carried.packLabelY);
        assertEquals(carried.packLabelY + 11 + 2 * 18, carried.height);
        assertEquals(9 * 18, carried.width);
        assertEquals(170 + 9 * 18, carried.menuWidth(162));
        Slot rig0 = slots.get(carried.rig), rig5 = slots.get(carried.rig + 5), pack10 = slots.get(carried.pack + 10);
        assertTrue(rig0.x == 171 && rig0.y == 12, "rig slot 0 at " + rig0.x + ", " + rig0.y);
        assertTrue(rig5.x == 171 + 18 && rig5.y == 12 + 18, "rig slot 5 at " + rig5.x + ", " + rig5.y);
        assertTrue(pack10.x == 171 + 18 && pack10.y == carried.packLabelY + 11 + 1 + 18, "backpack slot 10 at " + pack10.x + ", " + pack10.y);
        assertTrue(carried.has(carried.rig) && carried.has(carried.end - 1) && !carried.has(carried.rig - 1) && !carried.has(carried.end));
    }

    @Test
    void onlyWhatIsWornTakesRoom() {
        CarriedSlots rigOnly = menu(new Wearing(4, 0), 36, new ArrayList<>());
        assertEquals(0, rigOnly.rigLabelY);
        assertEquals(-1, rigOnly.packLabelY);
        assertEquals(4 * 18, rigOnly.width);
        assertEquals(11 + 18, rigOnly.height);
        CarriedSlots packOnly = menu(new Wearing(0, 27), 36, new ArrayList<>());
        assertEquals(-1, packOnly.rigLabelY);
        assertEquals(0, packOnly.packLabelY);
        assertEquals(11 + 3 * 18, packOnly.height);
        for (GearQuery none : List.of(new Wearing(0, 0), GearQuery.ABSENT)) {
            List<Slot> slots = new ArrayList<>();
            CarriedSlots bare = menu(none, 36, slots);
            assertEquals(36 + 12 + 36, slots.size());
            assertEquals(0, active(slots, bare.rig, bare.end));
            assertTrue(bare.width == 0 && bare.height == 0 && bare.rigLabelY == -1 && bare.packLabelY == -1);
            assertEquals(162, bare.menuWidth(162));
        }
    }

    /** Stacks of it topped up first, the inventory's, the rig's, the backpack's; then the first empty slot in that order. */
    @Test
    void thingsGoInAsAPickupWould() {
        Wearing gear = new Wearing(2, 3);
        List<Slot> slots = new ArrayList<>();
        CarriedSlots carried = menu(gear, 2, slots);
        slots.get(0).set(new ItemStack(Items.STONE, 64));
        slots.get(1).set(new ItemStack(Items.ARROW, 60));
        gear.rig.setStackInSlot(1, new ItemStack(Items.ARROW, 50));
        gear.pack.setStackInSlot(2, new ItemStack(Items.ARROW, 10));
        ItemStack arrows = new ItemStack(Items.ARROW, 100);
        assertTrue(carried.moveIn(arrows, slots, IntStream.range(0, 2), into(slots, arrows)));
        assertEquals(64, slots.get(1).getItem().getCount());
        assertEquals(64, gear.rig.getStackInSlot(1).getCount());
        assertEquals(64, gear.pack.getStackInSlot(2).getCount());
        // 100 - 4 - 14 - 54 = 28 left for the first empty slot: the rig's first.
        assertTrue(gear.rig.getStackInSlot(0).is(Items.ARROW) && gear.rig.getStackInSlot(0).getCount() == 28);
        assertTrue(arrows.isEmpty() && gear.pack.getStackInSlot(0).isEmpty());
        assertFalse(carried.moveIn(new ItemStack(Items.APPLE), List.copyOf(slots), IntStream.empty(), i -> false));

        // Not enough for all of them: the inventory's stack is topped up before the rig's.
        slots.get(1).set(new ItemStack(Items.ARROW, 60));
        gear.rig.setStackInSlot(1, new ItemStack(Items.ARROW, 50));
        ItemStack few = new ItemStack(Items.ARROW, 4);
        assertTrue(carried.moveIn(few, slots, IntStream.range(0, 2), into(slots, few)));
        assertEquals(64, slots.get(1).getItem().getCount());
        assertEquals(50, gear.rig.getStackInSlot(1).getCount());
        // An empty slot of the inventory comes before the rig's.
        slots.get(0).set(ItemStack.EMPTY);
        ItemStack flint = new ItemStack(Items.FLINT, 5);
        assertTrue(carried.moveIn(flint, slots, IntStream.range(0, 2), into(slots, flint)));
        assertTrue(slots.get(0).getItem().is(Items.FLINT) && gear.pack.getStackInSlot(0).isEmpty());
    }

    /** Moves {@code stack} into the one slot given, as a menu's moveItemStackTo over it does, up to the slot's limit. */
    private static IntPredicate into(List<Slot> slots, ItemStack stack) {
        return i -> {
            Slot slot = slots.get(i);
            if (!slot.mayPlace(stack)) return false;
            ItemStack there = slot.getItem();
            if (!there.isEmpty() && !ItemStack.isSameItemSameComponents(there, stack)) return false;
            int n = Math.min(stack.getMaxStackSize() - there.getCount(), stack.getCount());
            if (n <= 0) return false;
            slot.set(stack.copyWithCount(there.getCount() + n));
            stack.shrink(n);
            return true;
        };
    }
}
