package dev.apoc.guns.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.inventory.AmmoStorageInventory;
import dev.apoc.guns.calibre.Calibres;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/**
 * The ammo storage block tells what it stores, and which of what it has a stack is of, by one round of it
 * ({@link Calibres#single}). Ammunition of which there are more than a stack makes a stack of as many as there are, and so
 * does what is split off it; as that, it would be stored apart from the rest of its kind, and not be had out again.
 */
@Mixin(value = AmmoStorageInventory.class, remap = false)
abstract class AmmoStorageInventoryMixin {
    @WrapMethod(method = "findMatchingSlot")
    private int apoc_guns$matching(ItemStack sample, Operation<Integer> original) {
        return original.call(Tacz.known() ? Calibres.single(sample) : sample);
    }

    @WrapMethod(method = "insertIntoSlot")
    private long apoc_guns$stored(int slot, ItemStack sample, long amount, boolean simulate, Operation<Long> original) {
        return original.call(slot, Tacz.known() ? Calibres.single(sample) : sample, amount, simulate);
    }
}
