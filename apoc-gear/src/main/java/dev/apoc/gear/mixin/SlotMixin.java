package dev.apoc.gear.mixin;

import dev.apoc.gear.Carrier;
import dev.apoc.gear.Locks;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A slot of a player's own inventory that is locked ({@link Locks}), in any menu: not drawn, not clicked, takes nothing.
 * And no ordinary slot takes a carrier with anything in it: that is worn, or dropped.
 */
@Mixin(Slot.class)
abstract class SlotMixin {
    @Shadow
    @Final
    public Container container;

    @Shadow
    public abstract int getContainerSlot();

    @Inject(method = "isActive", at = @At("HEAD"), cancellable = true)
    private void apoc_gear$locked(CallbackInfoReturnable<Boolean> cir) {
        if (container instanceof Inventory inventory && Locks.locked(inventory.player, getContainerSlot())) cir.setReturnValue(false);
    }

    @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
    private void apoc_gear$takes(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (Carrier.full(stack) || container instanceof Inventory inventory && Locks.locked(inventory.player, getContainerSlot())) cir.setReturnValue(false);
    }
}
