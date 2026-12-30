package dev.apoc.mobs.mixin;

import dev.apoc.mobs.entity.Gunner;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep looking for the next hit this tick, even for a bolt loaded back mid-flight. */
@Mixin(AbstractArrow.class)
public abstract class GunnerBolt {
    @Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
    private void apoc_mobs$passInfected(Entity target, CallbackInfoReturnable<Boolean> hit) {
        if ((Object) this instanceof Arrow bolt && bolt.getOwner() instanceof Gunner && Gunner.friendly(target)) {
            hit.setReturnValue(false);
        }
    }
}
