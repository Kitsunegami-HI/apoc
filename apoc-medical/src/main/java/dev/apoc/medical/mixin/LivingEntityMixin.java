package dev.apoc.medical.mixin;

import dev.apoc.medical.damage.HealthWrites;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Shows every health write to {@link HealthWrites} before it lands; it refuses the ones that would kill a player whose
 * body is alive, or that are not a number, and in development keeps the call stack of unexpected ones.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "setHealth", at = @At("HEAD"), cancellable = true)
    private void apoc_medical$guardHealthWrite(float health, CallbackInfo ci) {
        if (HealthWrites.refuse((LivingEntity) (Object) this, health)) ci.cancel();
    }
}
