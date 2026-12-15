package dev.apoc.gear.mixin;

import dev.apoc.gear.Locks;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What is picked up or given goes past the locked slots ({@link Locks}), as vanilla's search would but for them. */
@Mixin(Inventory.class)
abstract class InventoryMixin {
    @Shadow
    @Final
    public NonNullList<ItemStack> items;
    @Shadow
    @Final
    public Player player;
    @Shadow
    public int selected;

    @Shadow
    private boolean hasRemainingSpaceForItem(ItemStack in, ItemStack adding) {
        throw new AssertionError();
    }

    @Shadow
    public abstract ItemStack getItem(int slot);

    @Inject(method = "getFreeSlot", at = @At("HEAD"), cancellable = true)
    private void apoc_gear$free(CallbackInfoReturnable<Integer> cir) {
        if (!Locks.any(player)) return;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).isEmpty() && !Locks.locked(player, i)) {
                cir.setReturnValue(i);
                return;
            }
        }
        cir.setReturnValue(-1);
    }

    @Inject(method = "getSlotWithRemainingSpace", at = @At("HEAD"), cancellable = true)
    private void apoc_gear$space(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
        if (!Locks.any(player)) return;
        if (hasRemainingSpaceForItem(getItem(selected), stack)) {
            cir.setReturnValue(selected);
            return;
        }
        if (hasRemainingSpaceForItem(getItem(Inventory.SLOT_OFFHAND), stack)) {
            cir.setReturnValue(Inventory.SLOT_OFFHAND);
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            if (!Locks.locked(player, i) && hasRemainingSpaceForItem(items.get(i), stack)) {
                cir.setReturnValue(i);
                return;
            }
        }
        cir.setReturnValue(-1);
    }
}
