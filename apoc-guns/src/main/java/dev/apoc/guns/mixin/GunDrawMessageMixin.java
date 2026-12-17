package dev.apoc.guns.mixin;

import com.tacz.guns.network.message.event.ServerMessageGunDraw;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * What TaCZ tells those who see a gun drawn is the guns as they were then, as {@link GunMessageMixin} has it for the rest:
 * a bandit draws its gun, and the special rounds it is loaded with go on it straight after.
 */
@Mixin(value = ServerMessageGunDraw.class, remap = false)
abstract class GunDrawMessageMixin {
    @Shadow
    @Final
    @Mutable
    private ItemStack previousGunItem;
    @Shadow
    @Final
    @Mutable
    private ItemStack currentGunItem;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void apoc_guns$copy(int entity, ItemStack previous, ItemStack current, CallbackInfo ci) {
        previousGunItem = previous.copy();
        currentGunItem = current.copy();
    }
}
