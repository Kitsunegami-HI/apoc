package dev.apoc.companion;

import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/** A reservation on real backpack slots, never a second source of items. Gear screens and death drops use the real bag. */
public final class Cargo {
    private final Map<Integer, ItemStack> reserved = new HashMap<>();

    public static CarrierInventory bag(CompanionEntity her) {
        return Gear.of(her).carrier(Carrier.Kind.BACKPACK);
    }

    public int free(CompanionEntity her) {
        var bag = bag(her);
        int free = 0;
        if (bag != null) for (int i = 0; i < bag.getSlots(); i++) if (bag.getStackInSlot(i).isEmpty()) free++;
        return free;
    }

    private boolean cargo(int index, ItemStack actual) {
        var old = reserved.get(index);
        if (old == null) return false;
        if (!actual.isEmpty() && ItemStack.matches(old, actual)) return true;
        reserved.remove(index);
        return false;
    }

    /** How many from this stack can be added to one reservation, or one empty slot. */
    public record Fit(int index, int count, boolean merge) {}

    public Fit fit(CompanionEntity her, ItemStack stack, boolean merge) {
        var bag = bag(her);
        if (bag == null || stack.isEmpty()) return null;
        Fit best = null;
        for (int i = 0; i < bag.getSlots(); i++) {
            ItemStack there = bag.getStackInSlot(i);
            if (merge ? !cargo(i, there) || !ItemStack.isSameItemSameComponents(there, stack) : !there.isEmpty()) continue;
            if (!bag.isItemValid(i, stack)) continue;
            int n = stack.getCount() - bag.insertItem(i, stack.copy(), true).getCount();
            if (n > 0 && (best == null || n > best.count())) best = new Fit(i, n, merge);
            if (n == stack.getCount()) break;
        }
        return best;
    }

    public int slot(CompanionEntity her, ItemStack stack, boolean merge) {
        Fit fit = fit(her, stack, merge);
        return fit != null && fit.count() == stack.getCount() ? fit.index() : -1;
    }

    /** Present only the selected destination to the raid transaction, protecting pre-existing supplies. */
    public net.neoforged.neoforge.items.IItemHandler destination(CompanionEntity her, int index) {
        var bag = bag(her);
        return new net.neoforged.neoforge.items.wrapper.RangedWrapper(bag, index, index + 1) {
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                if (bag != bag(her)) return stack;
                var current = bag.getStackInSlot(index);
                if (!current.isEmpty() && !cargo(index, current)) return stack;
                var rest = super.insertItem(slot, stack, simulate);
                if (!simulate && rest.getCount() < stack.getCount())
                    reserved.put(index, bag.getStackInSlot(index).copy());
                return rest;
            }
        };
    }

    IItemHandlerModifiable supplies(CarrierInventory bag) {
        if (reserved.isEmpty()) return bag;
        return new net.neoforged.neoforge.items.wrapper.RangedWrapper(bag, 0, bag.getSlots()) {
            private boolean hidden(int i) { return cargo(i, bag.getStackInSlot(i)); }
            @Override public ItemStack getStackInSlot(int i) { return hidden(i) ? ItemStack.EMPTY : super.getStackInSlot(i); }
            @Override public ItemStack extractItem(int i, int n, boolean simulate) {
                return hidden(i) ? ItemStack.EMPTY : super.extractItem(i, n, simulate);
            }
            @Override public boolean isItemValid(int i, ItemStack s) { return !hidden(i) && super.isItemValid(i, s); }
            @Override public ItemStack insertItem(int i, ItemStack s, boolean simulate) {
                return hidden(i) ? s : super.insertItem(i, s, simulate);
            }
            @Override public void setStackInSlot(int i, ItemStack s) { if (!hidden(i)) super.setStackInSlot(i, s); }
        };
    }

    public void reconcile(CompanionEntity her) {
        if (reserved.isEmpty()) return;
        var bag = bag(her);
        reserved.entrySet().removeIf(e -> bag == null || e.getKey() >= bag.getSlots()
                || !ItemStack.matches(e.getValue(), bag.getStackInSlot(e.getKey())));
    }

    void save(CompanionEntity her, CompoundTag tag) {
        reconcile(her);
        var list = new ListTag();
        reserved.forEach((i,s) -> {
            var mark = new CompoundTag();
            mark.putInt("slot", i);
            mark.put("sample", s.save(her.registryAccess()));
            list.add(mark);
        });
        if (!list.isEmpty()) tag.put("field_cargo", list);
    }

    void load(CompanionEntity her, CompoundTag tag) {
        reserved.clear();
        var marks = tag.getList("field_cargo", Tag.TAG_COMPOUND);
        for (int i = 0; i < marks.size(); i++) {
            var mark = marks.getCompound(i);
            int index = mark.getInt("slot");
            if (index >= 0) ItemStack.parse(her.registryAccess(), mark.getCompound("sample")).ifPresent(s -> reserved.put(index,s));
        }
    }
}
