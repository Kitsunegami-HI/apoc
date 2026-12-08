package dev.apoc.medical.mixin;

import dev.apoc.medical.damage.HealthTrace;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Reports every health write to {@link HealthTrace}, which in development keeps the call stack of unexpected ones. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "setHealth", at = @At("HEAD"))
    private void apoc_medical$traceHealthWrite(float health, CallbackInfo ci) {
        HealthTrace.onSetHealth((LivingEntity) (Object) this, health);
    }
}
