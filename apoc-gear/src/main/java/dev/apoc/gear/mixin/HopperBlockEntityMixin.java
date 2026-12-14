package dev.apoc.gear.mixin;

import dev.apoc.gear.Carrier;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A hopper (or hopper minecart) does not take up a full carrier lying on it: that is worn, or lies there. */
@Mixin(HopperBlockEntity.class)
abstract class HopperBlockEntityMixin {
    @Inject(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z", at = @At("HEAD"), cancellable = true)
    private static void apoc_gear$full(Container container, ItemEntity item, CallbackInfoReturnable<Boolean> cir) {
        if (Carrier.full(item.getItem())) cir.setReturnValue(false);
    }
}
