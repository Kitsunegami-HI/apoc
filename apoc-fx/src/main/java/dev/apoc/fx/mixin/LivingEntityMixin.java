package dev.apoc.fx.mixin;

import dev.apoc.fx.client.dissolve.Dissolves;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    /** Client only: no puff of smoke when a mob that is dissolving is removed after dying; the dissolve goes on. */
    @Inject(method = "handleEntityEvent", at = @At("HEAD"), cancellable = true)
    private void apoc_fx$noPoofWhileDissolving(byte id, CallbackInfo ci) {
        if (id == 60 && Dissolves.dissolving((LivingEntity) (Object) this)) ci.cancel();
    }
}
