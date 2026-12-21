package dev.apoc.meme.mixin;

import dev.apoc.meme.BathSeat;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class BathOrientation {
    @Inject(method = "getBedOrientation", at = @At("HEAD"), cancellable = true)
    private void apoc_meme$tubDirection(CallbackInfoReturnable<Direction> result) {
        if (((LivingEntity) (Object) this).getVehicle() instanceof BathSeat seat) result.setReturnValue(seat.facing());
    }
}
